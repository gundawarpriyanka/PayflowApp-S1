package com.galaxyhub.order;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.galaxyhub.cart.CartItem;
import com.galaxyhub.cart.CartItemRepository;
import com.galaxyhub.catalog.CatalogRepository;
import com.galaxyhub.catalog.Variant;
import com.galaxyhub.common.ApiException;
import com.galaxyhub.config.GalaxyHubProperties;
import com.galaxyhub.customer.Customer;
import com.galaxyhub.customer.CustomerDtos;
import com.galaxyhub.customer.CustomerRepository;
import com.galaxyhub.order.OrderDtos.CheckoutRequest;
import com.galaxyhub.order.OrderDtos.CheckoutResponse;
import com.galaxyhub.order.OrderDtos.OrderView;
import com.galaxyhub.payflow.PayFlowClient;
import com.galaxyhub.payflow.PayFlowException;
import com.galaxyhub.payflow.PayFlowPayment;

/**
 * Checkout, PayFlow payment orchestration and order/payment synchronisation.
 * PayFlow is always called OUTSIDE database transactions; every state change re-locks the order row.
 */
@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    public static final Set<OrderStatus> RETRYABLE = EnumSet.of(OrderStatus.PAYMENT_FAILED, OrderStatus.CANCELLED, OrderStatus.EXPIRED);
    public static final String NOT_CONFIGURED_MESSAGE = "Payments are not configured yet – run payflow\\scripts\\seed-demo.ps1";

    private final OrderRepository orders;
    private final OrderItemRepository orderItems;
    private final StockReservationRepository reservations;
    private final CartItemRepository cart;
    private final CatalogRepository catalog;
    private final CustomerRepository customers;
    private final PayFlowClient payflow;
    private final GalaxyHubProperties props;
    private final TransactionTemplate tx;

    public OrderService(OrderRepository orders, OrderItemRepository orderItems, StockReservationRepository reservations,
                        CartItemRepository cart, CatalogRepository catalog, CustomerRepository customers,
                        PayFlowClient payflow, GalaxyHubProperties props, PlatformTransactionManager tm) {
        this.orders = orders;
        this.orderItems = orderItems;
        this.reservations = reservations;
        this.cart = cart;
        this.catalog = catalog;
        this.customers = customers;
        this.payflow = payflow;
        this.props = props;
        this.tx = new TransactionTemplate(tm);
    }

    private record Prepared(String orderId, long total, int itemCount, String customerRef) {}

    // ------------------------------------------------------------------ checkout

    public CheckoutResponse checkout(UUID customerId, CheckoutRequest r) {
        requireConfigured();
        Prepared p = tx.execute(s -> prepareOrder(customerId, r));
        PayFlowPayment payment = startPayment(p, 1);
        tx.executeWithoutResult(s -> {
            attachPayment(p.orderId(), payment);
            cart.clear(customerId);
        });
        return new CheckoutResponse(p.orderId(), payment.checkoutUrl(), p.total(), "INR");
    }

    private Prepared prepareOrder(UUID customerId, CheckoutRequest r) {
        Customer customer = customers.findById(customerId).orElseThrow(() -> ApiException.unauthorized("Please sign in to continue"));
        List<CartItem> items = cart.findByCustomerIdOrderByAddedAtAsc(customerId);
        if (items.isEmpty()) throw ApiException.badRequest("cart_empty", "Your cart is empty");
        Map<String, Variant> variants = catalog.variants(items.stream().map(CartItem::getSku).toList()).stream()
                .collect(Collectors.toMap(Variant::sku, Function.identity()));
        int max = props.maxQtyPerSku() > 0 ? props.maxQtyPerSku() : 5;

        // Re-price every line from the database - never from the client.
        List<Pricing.Line> lines = new ArrayList<>();
        for (CartItem ci : items) {
            Variant v = variants.get(ci.getSku());
            if (v == null || !v.active()) {
                throw ApiException.conflict("item_unavailable", "An item in your cart is no longer available. Please review your cart.");
            }
            if (ci.getQuantity() > max) {
                throw ApiException.badRequest("quantity_limit", "You can buy at most " + max + " units of " + v.productName());
            }
            lines.add(new Pricing.Line(v.price(), ci.getQuantity()));
        }
        long total = Pricing.total(lines);
        String orderId = "GH-ORD-" + orders.nextOrderNumber();
        String mobile = CustomerDtos.normalizeMobile(r.mobile());
        ShopOrder order = new ShopOrder(orderId, customerId, total, r.shippingName().trim(), mobile, r.addressLine1().trim(),
                CustomerDtos.blankToNull(r.addressLine2()), r.city().trim(), r.state().trim(), r.pincode().trim());
        orders.saveAndFlush(order);

        Instant expires = Instant.now().plus(Duration.ofMinutes(reservationMinutes()));
        for (CartItem ci : items) {
            Variant v = variants.get(ci.getSku());
            orderItems.save(new OrderItem(orderId, v.sku(), v.productName(), v.colour(), v.storage(), v.image(), v.price(), ci.getQuantity()));
            reserve(orderId, v, ci.getQuantity(), expires);
        }
        if (customer.getAddressLine1() == null) { // first checkout: remember the address in the profile
            customer.setAddressLine1(order.getShippingAddressLine1());
            customer.setAddressLine2(order.getShippingAddressLine2());
            customer.setCity(order.getShippingCity());
            customer.setState(order.getShippingState());
            customer.setPincode(order.getShippingPincode());
            if (customer.getMobile() == null) customer.setMobile(mobile);
        }
        return new Prepared(orderId, total, items.stream().mapToInt(CartItem::getQuantity).sum(), customer.getCustomerRef());
    }

    /** Takes stock now (atomic, never below zero); the surrounding transaction rolls everything back on failure. */
    private void reserve(String orderId, Variant v, int qty, Instant expires) {
        if (!catalog.decrementStock(v.sku(), qty)) {
            int left = catalog.variant(v.sku()).map(Variant::stock).orElse(0);
            String what = v.productName() + " (" + v.colour() + ", " + v.storage() + ")";
            throw ApiException.conflict("out_of_stock", left == 0 ? what + " is out of stock"
                    : "Only " + left + " left of " + what + ". Please reduce the quantity.");
        }
        reservations.save(new StockReservation(orderId, v.sku(), qty, expires));
    }

    // ------------------------------------------------------------------ retry

    public CheckoutResponse retryPayment(UUID customerId, String orderId) {
        requireConfigured();
        ShopOrder current = orders.findByOrderIdAndCustomerId(orderId, customerId)
                .orElseThrow(() -> ApiException.notFound("Order not found"));
        if (current.getStatus() == OrderStatus.PENDING_PAYMENT && current.getPayflowPaymentId() != null) {
            trySync(orderId); // the previous attempt may have resolved meanwhile
        }
        Prepared p = tx.execute(s -> {
            ShopOrder o = orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Order not found"));
            if (!RETRYABLE.contains(o.getStatus())) {
                throw ApiException.conflict("invalid_order_state", switch (o.getStatus()) {
                    case PAID -> "This order is already paid";
                    case PENDING_PAYMENT -> "A payment for this order is still in progress";
                    default -> "This order cannot be paid again";
                });
            }
            Instant expires = Instant.now().plus(Duration.ofMinutes(reservationMinutes()));
            List<OrderItem> items = orderItems.findByOrderIdOrderByIdAsc(orderId);
            for (OrderItem i : items) {
                Variant v = catalog.variant(i.getSku()).filter(Variant::active)
                        .orElseThrow(() -> ApiException.conflict("item_unavailable", i.getProductName() + " is no longer available"));
                reserve(orderId, v, i.getQuantity(), expires);
            }
            o.setStatus(OrderStatus.PENDING_PAYMENT);
            o.setPaymentAttempts(o.getPaymentAttempts() + 1);
            o.setPayflowPaymentId(null);
            o.setPaymentStatus(null);
            o.setPaymentFailureMessage(null);
            o.setCheckoutUrl(null);
            o.touch();
            String ref = customers.findById(customerId).map(Customer::getCustomerRef).orElseThrow();
            return new Prepared(orderId, o.getTotal(), items.stream().mapToInt(OrderItem::getQuantity).sum(), ref);
        });
        int attempt = orders.findById(orderId).map(ShopOrder::getPaymentAttempts).orElse(1);
        PayFlowPayment payment = startPayment(p, attempt);
        tx.executeWithoutResult(s -> attachPayment(orderId, payment));
        return new CheckoutResponse(orderId, payment.checkoutUrl(), p.total(), "INR");
    }

    // ------------------------------------------------------------------ PayFlow call

    private PayFlowPayment startPayment(Prepared p, int attempt) {
        String base = props.publicUrlNoSlash();
        var req = new PayFlowClient.CreatePayment(p.orderId(), p.total(), p.customerRef(),
                "GalaxyHub order " + p.orderId() + " – " + p.itemCount() + " item(s)",
                base + "/orders/" + p.orderId() + "/result",
                base + "/orders/" + p.orderId() + "/result?cancelled=1");
        try {
            return payflow.createPayment(req, p.orderId() + "-" + attempt);
        } catch (PayFlowException e) {
            ApiException friendly = friendly(e);
            tx.executeWithoutResult(s -> {
                ShopOrder o = orders.lockById(p.orderId()).orElseThrow();
                if (o.getStatus() == OrderStatus.PENDING_PAYMENT && o.getPayflowPaymentId() == null) {
                    release(o.getOrderId());
                    o.setStatus(OrderStatus.PAYMENT_FAILED);
                    o.setPaymentStatus("NOT_STARTED");
                    o.setPaymentFailureMessage(friendly.getMessage());
                    o.touch();
                }
            });
            throw friendly;
        }
    }

    static ApiException friendly(PayFlowException e) {
        if ("not_configured".equals(e.code())) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "payments_not_configured", NOT_CONFIGURED_MESSAGE);
        }
        if (e.unreachable()) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "payment_provider_unavailable",
                    "We couldn't reach our payment partner PayFlow. Nothing was charged and your items are back in stock – please try again in a moment.");
        }
        if (e.httpStatus() == 401 || e.httpStatus() == 403) {
            return new ApiException(HttpStatus.BAD_GATEWAY, "payment_provider_error",
                    "Payments are temporarily unavailable: PayFlow rejected the store's credentials (" + e.code() + ").");
        }
        if ("order_already_paid".equals(e.code())) {
            return ApiException.conflict("order_already_paid", "PayFlow reports this order is already paid.");
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, "payment_provider_error", "PayFlow could not start the payment: " + e.getMessage());
    }

    private void attachPayment(String orderId, PayFlowPayment payment) {
        ShopOrder o = orders.lockById(orderId).orElseThrow();
        o.setPayflowPaymentId(payment.paymentId());
        o.setPaymentStatus(payment.status());
        o.setCheckoutUrl(payment.checkoutUrl());
        o.touch();
    }

    private void requireConfigured() {
        if (!payflow.configured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "payments_not_configured", NOT_CONFIGURED_MESSAGE);
        }
    }

    private int reservationMinutes() {
        return props.reservationMinutes() > 0 ? props.reservationMinutes() : 20;
    }

    // ------------------------------------------------------------------ queries

    public List<OrderView> list(UUID customerId) {
        List<ShopOrder> list = orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
        Map<String, List<OrderItem>> items = orderItems.findByOrderIdInOrderByIdAsc(list.stream().map(ShopOrder::getOrderId).toList())
                .stream().collect(Collectors.groupingBy(OrderItem::getOrderId));
        return list.stream().map(o -> OrderView.of(o, items.getOrDefault(o.getOrderId(), List.of()))).toList();
    }

    /** Returns the order; a PENDING_PAYMENT order is first synced with PayFlow (the authoritative source). */
    public OrderView get(UUID customerId, String orderId) {
        ShopOrder o = orders.findByOrderIdAndCustomerId(orderId, customerId).orElseThrow(() -> ApiException.notFound("Order not found"));
        if (o.getStatus() == OrderStatus.PENDING_PAYMENT && o.getPayflowPaymentId() != null) {
            trySync(orderId);
            o = orders.findById(orderId).orElseThrow();
        }
        return OrderView.of(o, orderItems.findByOrderIdOrderByIdAsc(orderId));
    }

    // ------------------------------------------------------------------ sync

    /** Fetches the order's current PayFlow payment and applies it. Never throws for PayFlow outages. */
    public void trySync(String orderId) {
        try {
            sync(orderId);
        } catch (PayFlowException e) {
            log.warn("Order {} not synced: {}", orderId, e.getMessage());
        }
    }

    public void sync(String orderId) {
        ShopOrder o = orders.findById(orderId).orElse(null);
        if (o == null || o.getPayflowPaymentId() == null) return;
        PayFlowPayment payment = payflow.getPayment(o.getPayflowPaymentId());
        applyPayment(payment);
    }

    /** Applies an authoritative PayFlow payment object to the order that owns it. */
    public void applyPayment(PayFlowPayment p) {
        tx.executeWithoutResult(s -> {
            ShopOrder found = orders.findByPayflowPaymentId(p.paymentId()).orElse(null);
            if (found == null) {
                log.info("PayFlow payment {} does not belong to a current order attempt - ignored", p.paymentId());
                return;
            }
            ShopOrder o = orders.lockById(found.getOrderId()).orElseThrow();
            if (!p.paymentId().equals(o.getPayflowPaymentId())) return;
            String before = o.getStatus() + "/" + o.getPaymentStatus();
            o.setPaymentStatus(p.status());
            String status = p.status() == null ? "" : p.status();
            switch (status) {
                case "SUCCEEDED" -> markPaid(o, p);
                case "FAILED" -> {
                    if (o.getStatus() == OrderStatus.PENDING_PAYMENT) {
                        release(o.getOrderId());
                        o.setStatus(OrderStatus.PAYMENT_FAILED);
                    }
                    o.setPaymentFailureMessage(p.failureMessage() != null ? p.failureMessage()
                            : p.failureCode() != null ? "Payment failed (" + p.failureCode() + ")" : "Payment failed");
                }
                case "CANCELLED" -> {
                    if (o.getStatus() == OrderStatus.PENDING_PAYMENT) {
                        release(o.getOrderId());
                        o.setStatus(OrderStatus.CANCELLED);
                    }
                    o.setPaymentFailureMessage("EXPIRED".equals(p.cancellationReason())
                            ? "The payment session expired" : "Payment was cancelled");
                }
                default -> { /* REQUIRES_PAYMENT_METHOD / PROCESSING / PENDING: stay PENDING_PAYMENT */ }
            }
            String after = o.getStatus() + "/" + o.getPaymentStatus();
            if (!before.equals(after)) {
                o.touch();
                log.info("Order {} {} -> {} (PayFlow {})", o.getOrderId(), before, after, p.paymentId());
            }
        });
    }

    private void markPaid(ShopOrder o, PayFlowPayment p) {
        if (o.getStatus() == OrderStatus.PAID) return;
        if (p.amount() != o.getTotal() || !"INR".equals(p.currency())) {
            log.error("Order {}: PayFlow payment {} amount {} {} does not match order total {} INR - NOT marking paid",
                    o.getOrderId(), p.paymentId(), p.amount(), p.currency(), o.getTotal());
            o.setPaymentStatus("AMOUNT_MISMATCH");
            return;
        }
        if (o.getStatus() == OrderStatus.PENDING_PAYMENT) {
            for (StockReservation r : reservations.findByOrderIdAndStatus(o.getOrderId(), StockReservation.ACTIVE)) {
                r.setStatus(StockReservation.CONSUMED); // stock was already taken at reservation time
            }
        } else {
            // Paid after the reservation had been released (late success): take the stock again, never below 0.
            log.warn("Order {} paid after it was {} - re-taking stock", o.getOrderId(), o.getStatus());
            for (OrderItem i : orderItems.findByOrderIdOrderByIdAsc(o.getOrderId())) {
                catalog.forceDecrementStock(i.getSku(), i.getQuantity());
            }
        }
        o.setStatus(OrderStatus.PAID);
        o.setPaidAt(Instant.now());
        o.setPaymentFailureMessage(null);
    }

    /** Returns ACTIVE reservations of the order to stock. Must run inside a transaction. */
    private void release(String orderId) {
        for (StockReservation r : reservations.findByOrderIdAndStatus(orderId, StockReservation.ACTIVE)) {
            catalog.incrementStock(r.getSku(), r.getQuantity());
            r.setStatus(StockReservation.RELEASED);
        }
    }

    // ------------------------------------------------------------------ jobs

    /** Reconciler: PENDING_PAYMENT orders with a PayFlow payment, untouched for a while, are synced. */
    public int reconcilePending(Duration olderThan) {
        int n = 0;
        for (String id : orders.pendingToSync(Instant.now().minus(olderThan))) {
            trySync(id);
            n++;
        }
        return n;
    }

    /** Reservations past expiry: order -> EXPIRED and stock released (after a last sync with PayFlow). */
    public int expireReservations() {
        int expired = 0;
        for (String orderId : reservations.expiredActiveOrderIds(Instant.now())) {
            try {
                if (expireOne(orderId)) expired++;
            } catch (RuntimeException e) {
                log.warn("Could not expire order {}: {}", orderId, e.toString());
            }
        }
        return expired;
    }

    private boolean expireOne(String orderId) {
        ShopOrder o = orders.findById(orderId).orElse(null);
        if (o == null) return false;
        boolean cancelledAtPayFlow = false;
        if (o.getStatus() == OrderStatus.PENDING_PAYMENT && o.getPayflowPaymentId() != null) {
            trySync(orderId);
            o = orders.findById(orderId).orElseThrow();
            if (o.getStatus() == OrderStatus.PENDING_PAYMENT) {
                if ("PENDING".equals(o.getPaymentStatus()) || "PROCESSING".equals(o.getPaymentStatus())) {
                    return false; // customer is mid-payment; PayFlow will resolve it, keep the reservation
                }
                try {
                    PayFlowPayment cancelled = payflow.cancelPayment(o.getPayflowPaymentId());
                    if (!"CANCELLED".equals(cancelled.status())) {
                        applyPayment(cancelled);
                    } else {
                        cancelledAtPayFlow = true;
                    }
                } catch (PayFlowException e) {
                    log.info("Order {}: PayFlow cancel not possible ({}), expiring locally", orderId, e.getMessage());
                    if (e.httpStatus() == 409) {
                        trySync(orderId);
                    }
                }
            }
        }
        final boolean finalCancelled = cancelledAtPayFlow;
        Boolean done = tx.execute(s -> {
            ShopOrder locked = orders.lockById(orderId).orElseThrow();
            if (locked.getStatus() == OrderStatus.PENDING_PAYMENT) {
                if ("PENDING".equals(locked.getPaymentStatus()) || "PROCESSING".equals(locked.getPaymentStatus())) return false;
                release(orderId);
                locked.setStatus(OrderStatus.EXPIRED);
                if (finalCancelled) locked.setPaymentStatus("CANCELLED");
                locked.setPaymentFailureMessage("Your items were held for " + reservationMinutes() + " minutes and the reservation expired");
                locked.touch();
                log.info("Order {} expired, stock released", orderId);
                return true;
            }
            release(orderId); // order already resolved; make sure nothing stays reserved
            return false;
        });
        return Boolean.TRUE.equals(done);
    }
}

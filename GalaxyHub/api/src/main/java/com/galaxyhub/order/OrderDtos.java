package com.galaxyhub.order;

import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.galaxyhub.customer.CustomerDtos;

public final class OrderDtos {
    private OrderDtos() {}

    /** Only shipping details are accepted; items and prices always come from the server-side cart + catalogue. */
    public record CheckoutRequest(
            @NotBlank(message = "Name is required") @Size(min = 2, max = 100, message = "Name must be 2-100 characters") String shippingName,
            @NotBlank(message = "Mobile number is required") @Pattern(regexp = CustomerDtos.MOBILE_REGEX, message = "Enter a valid 10-digit Indian mobile number") String mobile,
            @NotBlank(message = "Address line 1 is required") @Size(max = 200, message = "Address line 1 is too long") String addressLine1,
            @Size(max = 200, message = "Address line 2 is too long") String addressLine2,
            @NotBlank(message = "City is required") @Size(max = 100, message = "City is too long") String city,
            @NotBlank(message = "State is required") @Size(max = 100, message = "State is too long") String state,
            @NotBlank(message = "PIN code is required") @Pattern(regexp = CustomerDtos.PINCODE_REGEX, message = "Enter a valid 6-digit PIN code") String pincode) {}

    public record CheckoutResponse(String orderId, String checkoutUrl, long total, String currency) {}

    public record ItemView(String sku, String productName, String colour, String storage, String image,
                           long unitPrice, int quantity, long lineTotal) {}

    public record ShippingView(String name, String mobile, String addressLine1, String addressLine2, String city,
                               String state, String pincode) {}

    public record OrderView(String orderId, String status, String paymentStatus, String paymentFailureMessage,
                            long total, String currency, int itemCount, List<ItemView> items, ShippingView shipping,
                            String payflowPaymentId, int paymentAttempts, String checkoutUrl, boolean canRetry,
                            Instant createdAt, Instant paidAt, Instant updatedAt) {

        public static OrderView of(ShopOrder o, List<OrderItem> items) {
            List<ItemView> iv = items.stream().map(i -> new ItemView(i.getSku(), i.getProductName(), i.getColour(),
                    i.getStorage(), i.getImage(), i.getUnitPrice(), i.getQuantity(), i.getLineTotal())).toList();
            boolean pending = o.getStatus() == OrderStatus.PENDING_PAYMENT;
            return new OrderView(o.getOrderId(), o.getStatus().name(), o.getPaymentStatus(), o.getPaymentFailureMessage(),
                    o.getTotal(), o.getCurrency(), iv.stream().mapToInt(ItemView::quantity).sum(), iv,
                    new ShippingView(o.getShippingName(), o.getShippingMobile(), o.getShippingAddressLine1(),
                            o.getShippingAddressLine2(), o.getShippingCity(), o.getShippingState(), o.getShippingPincode()),
                    o.getPayflowPaymentId(), o.getPaymentAttempts(), pending ? o.getCheckoutUrl() : null,
                    OrderService.RETRYABLE.contains(o.getStatus()), o.getCreatedAt(), o.getPaidAt(), o.getUpdatedAt());
        }
    }
}

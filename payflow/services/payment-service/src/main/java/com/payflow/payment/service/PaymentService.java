package com.payflow.payment.service;

import com.payflow.common.util.Ids;
import com.payflow.common.web.ApiException;
import com.payflow.payment.client.MerchantDirectory;
import com.payflow.payment.config.PaymentSettings;
import com.payflow.payment.domain.IdempotencyRecord;
import com.payflow.payment.domain.IdempotencyRecordRepository;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentRepository;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.PaymentTransitions;
import com.payflow.payment.outbox.OutboxWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Payment commands used by the merchant API (create, cancel) and the internal fraud-status callback. */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    public static final long MIN_AMOUNT = 100;            // ₹1
    public static final long MAX_AMOUNT = 100_000_000;    // ₹10,00,000

    public record CreatePaymentRequest(String orderId, Long amount, String currency, String customerId, String description,
                                       String returnUrl, String cancelUrl, Map<String, Object> metadata) {}

    public record CreateResult(int status, Map<String, Object> body, boolean replayed) {}

    private final PaymentRepository payments;
    private final IdempotencyRecordRepository idempotency;
    private final PaymentTransitions transitions;
    private final OutboxWriter outbox;
    private final MerchantDirectory merchants;
    private final PaymentSettings settings;
    private final PaymentViews views;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments, IdempotencyRecordRepository idempotency, PaymentTransitions transitions,
                          OutboxWriter outbox, MerchantDirectory merchants, PaymentSettings settings, PaymentViews views,
                          JsonMapper json, PlatformTransactionManager txManager) {
        this.payments = payments;
        this.idempotency = idempotency;
        this.transitions = transitions;
        this.outbox = outbox;
        this.merchants = merchants;
        this.settings = settings;
        this.views = views;
        this.json = json;
        this.tx = new TransactionTemplate(txManager);
    }

    // ------------------------------------------------------------------ create (idempotent)

    public CreateResult create(String merchantId, String idempotencyKey, String rawBody) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw ApiException.badRequest("Idempotency-Key header is required");
        if (idempotencyKey.length() > 255) throw ApiException.badRequest("Idempotency-Key must be at most 255 characters");
        Object parsed;
        try {
            parsed = rawBody == null || rawBody.isBlank() ? null : json.readValue(rawBody, Object.class);
        } catch (Exception e) {
            throw ApiException.badRequest("Malformed JSON request body");
        }
        if (!(parsed instanceof Map<?, ?>)) throw ApiException.badRequest("Request body must be a JSON object");
        String requestHash = Hashing.sha256Hex(json.writeValueAsString(canonical(parsed)));

        Optional<IdempotencyRecord> existing = idempotency.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey);
        if (existing.isPresent()) return replay(existing.get(), requestHash);

        CreatePaymentRequest req;
        try {
            req = json.convertValue(parsed, CreatePaymentRequest.class);
        } catch (Exception e) {
            throw ApiException.badRequest("Invalid request body: check field types");
        }
        validate(req);

        MerchantDirectory.MerchantInfo merchant = merchants.find(merchantId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "merchant_not_active", "Merchant not found or not active"));
        if (!merchant.active()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "merchant_not_active", "Merchant account is not active");
        }
        List<String> allowed = merchant.allowedRedirectOrigins().stream().map(PaymentService::originOrNull).filter(o -> o != null).toList();
        requireAllowedOrigin("return_url", req.returnUrl(), allowed);
        requireAllowedOrigin("cancel_url", req.cancelUrl(), allowed);
        if (payments.existsByMerchantIdAndOrderIdAndStatus(merchantId, req.orderId().trim(), PaymentStatus.SUCCEEDED.name())) {
            throw ApiException.conflict("order_already_paid", "Order " + req.orderId() + " already has a successful payment");
        }

        try {
            return tx.execute(s -> insertPayment(merchantId, idempotencyKey, requestHash, req));
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same Idempotency-Key won the race: replay its stored response.
            Optional<IdempotencyRecord> winner = idempotency.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey);
            if (winner.isPresent()) return replay(winner.get(), requestHash);
            throw e;
        }
    }

    private CreateResult insertPayment(String merchantId, String key, String requestHash, CreatePaymentRequest req) {
        Instant now = Instant.now();
        String token = newCheckoutToken();
        Payment p = new Payment();
        p.setPaymentId(Ids.prefixed("PAY-", 12));
        p.setMerchantId(merchantId);
        p.setOrderId(req.orderId().trim());
        p.setCustomerRef(req.customerId().trim());
        p.setAmount(req.amount());
        p.setCurrency("INR");
        p.setDescription(req.description());
        p.setReturnUrl(req.returnUrl().trim());
        p.setCancelUrl(req.cancelUrl().trim());
        p.setMetadata(req.metadata() == null ? null : json.writeValueAsString(req.metadata()));
        p.setCheckoutTokenHash(Hashing.sha256Hex(token));
        p.setExpiresAt(now.plus(settings.paymentExpiry()));
        p.setFraudStatus("NONE");
        transitions.initialize(p, "Payment created via API", "MERCHANT", now);
        transitions.transition(p, PaymentStatus.REQUIRES_PAYMENT_METHOD, "Awaiting payment method", "SYSTEM", now);
        outbox.paymentEvent(p, "payment.created", now);

        Map<String, Object> body = createResponse(p, null);
        // The stored response never contains the checkout token (only its hash is persisted).
        idempotency.saveAndFlush(new IdempotencyRecord(merchantId, key, requestHash, p.getPaymentId(), 201,
                json.writeValueAsString(body), now));
        body.put("checkout_url", checkoutUrl(token));
        log.info("Payment created payment={} merchant={} order={} amount={}", p.getPaymentId(), merchantId, p.getOrderId(), p.getAmount());
        return new CreateResult(201, body, false);
    }

    @SuppressWarnings("unchecked")
    private CreateResult replay(IdempotencyRecord rec, String requestHash) {
        if (!rec.getRequestHash().equals(requestHash)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "idempotency_key_reuse",
                    "Idempotency-Key was already used with a different request body");
        }
        Map<String, Object> body = new LinkedHashMap<>(json.readValue(rec.getResponseBody(), Map.class));
        if (rec.getPaymentId() != null) {
            // The original checkout token was never stored, so a replay issues a fresh token for the SAME payment
            // (the previous checkout link stops working) – only while the payment can still be paid.
            String url = tx.execute(s -> payments.findById(rec.getPaymentId())
                    .filter(p -> p.statusEnum() == PaymentStatus.REQUIRES_PAYMENT_METHOD && p.getExpiresAt().isAfter(Instant.now()))
                    .map(p -> {
                        String token = newCheckoutToken();
                        p.setCheckoutTokenHash(Hashing.sha256Hex(token));
                        return checkoutUrl(token);
                    }).orElse(null));
            body.put("checkout_url", url);
        }
        log.info("Idempotent replay merchant={} payment={}", rec.getMerchantId(), rec.getPaymentId());
        return new CreateResult(rec.getResponseStatus(), body, true);
    }

    private Map<String, Object> createResponse(Payment p, String checkoutUrl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("payment_id", p.getPaymentId());
        m.put("object", "payment");
        m.put("merchant_id", p.getMerchantId());
        m.put("order_id", p.getOrderId());
        m.put("customer_id", p.getCustomerRef());
        m.put("amount", p.getAmount());
        m.put("currency", p.getCurrency());
        m.put("description", p.getDescription());
        m.put("status", p.getStatus());
        m.put("checkout_url", checkoutUrl);
        m.put("expires_at", PaymentViews.ts(p.getExpiresAt()));
        m.put("created_at", PaymentViews.ts(p.getCreatedAt()));
        return m;
    }

    private String newCheckoutToken() {
        return "cs_test_" + Ids.base62(32);
    }

    private String checkoutUrl(String token) {
        return settings.checkoutBaseUrl() + "/checkout/" + token;
    }

    // ------------------------------------------------------------------ cancel / fraud status

    @Transactional
    public Map<String, Object> cancelByMerchant(String merchantId, String paymentId) {
        Payment p = payments.findByPaymentIdAndMerchantId(paymentId, merchantId)
                .orElseThrow(() -> ApiException.notFound("Payment not found"));
        if (p.statusEnum() != PaymentStatus.REQUIRES_PAYMENT_METHOD) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_state_transition",
                    "Only payments in REQUIRES_PAYMENT_METHOD can be cancelled (current: " + p.getStatus() + ")");
        }
        p.setCancellationReason("MERCHANT_CANCELLED");
        transitions.transition(p, PaymentStatus.CANCELLED, "Cancelled by merchant", "MERCHANT");
        return views.payment(p);
    }

    /** Result of an admin fraud review (called by fraud-service): APPROVED or REJECTED. */
    @Transactional
    public Map<String, Object> updateFraudStatus(String paymentId, String fraudStatus) {
        String target = fraudStatus == null ? "" : fraudStatus.trim().toUpperCase(Locale.ROOT);
        if (!target.equals("APPROVED") && !target.equals("REJECTED")) {
            throw ApiException.badRequest("fraud_status must be APPROVED or REJECTED");
        }
        Payment p = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment not found"));
        if (target.equals(p.getFraudStatus())) return views.payment(p); // idempotent
        if (!"REVIEW".equals(p.getFraudDecision())) {
            throw ApiException.conflict("conflict", "Payment was not flagged for fraud review");
        }
        if ("APPROVED".equals(p.getFraudStatus()) || "REJECTED".equals(p.getFraudStatus())) {
            throw ApiException.conflict("conflict", "Fraud review already completed with " + p.getFraudStatus());
        }
        p.setFraudStatus(target);
        p.setUpdatedAt(Instant.now());
        log.info("Fraud review result payment={} fraud_status={}", paymentId, target);
        return views.payment(p);
    }

    // ------------------------------------------------------------------ validation helpers

    private static void validate(CreatePaymentRequest r) {
        List<String> errors = new ArrayList<>();
        if (r.orderId() == null || r.orderId().isBlank()) errors.add("order_id is required");
        else if (r.orderId().trim().length() > 64) errors.add("order_id must be at most 64 characters");
        if (r.amount() == null) errors.add("amount is required");
        else if (r.amount() < MIN_AMOUNT || r.amount() > MAX_AMOUNT) errors.add("amount must be between 100 and 100000000 paise");
        if (r.currency() == null || !r.currency().equals("INR")) errors.add("currency must be INR");
        if (r.customerId() == null || r.customerId().isBlank()) errors.add("customer_id is required");
        else if (r.customerId().trim().length() > 64) errors.add("customer_id must be at most 64 characters");
        if (r.description() != null && r.description().length() > 500) errors.add("description must be at most 500 characters");
        if (r.returnUrl() == null || originOrNull(r.returnUrl()) == null) errors.add("return_url must be an absolute http(s) URL");
        else if (r.returnUrl().length() > 2048) errors.add("return_url is too long");
        if (r.cancelUrl() == null || originOrNull(r.cancelUrl()) == null) errors.add("cancel_url must be an absolute http(s) URL");
        else if (r.cancelUrl().length() > 2048) errors.add("cancel_url is too long");
        if (r.metadata() != null && r.metadata().size() > 20) errors.add("metadata may have at most 20 keys");
        if (!errors.isEmpty()) throw ApiException.badRequest(String.join("; ", errors));
    }

    private static void requireAllowedOrigin(String field, String url, List<String> allowed) {
        String origin = originOrNull(url);
        if (origin == null || !allowed.contains(origin)) {
            throw ApiException.badRequest(field + " origin " + origin + " is not in the merchant's allowed redirect origins");
        }
    }

    /** scheme://host[:port] in lower case, default ports dropped; null if not an absolute http(s) URL. */
    public static String originOrNull(String url) {
        if (url == null) return null;
        try {
            URI u = new URI(url.trim());
            String scheme = u.getScheme() == null ? null : u.getScheme().toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return null;
            String host = u.getHost();
            if (host == null || host.isBlank()) return null;
            int port = u.getPort();
            boolean defaultPort = port == -1 || ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
            return scheme + "://" + host.toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (Exception e) {
            return null;
        }
    }

    /** Recursively sorts object keys so that semantically equal JSON bodies hash identically. */
    @SuppressWarnings("unchecked")
    static Object canonical(Object o) {
        if (o instanceof Map<?, ?> m) {
            TreeMap<String, Object> t = new TreeMap<>();
            m.forEach((k, v) -> t.put(String.valueOf(k), canonical(v)));
            return t;
        }
        if (o instanceof List<?> l) return l.stream().map(PaymentService::canonical).toList();
        return o;
    }
}

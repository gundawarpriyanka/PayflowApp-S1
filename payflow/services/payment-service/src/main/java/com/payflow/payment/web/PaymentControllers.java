package com.payflow.payment.web;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;
import com.payflow.payment.outbox.OutboxRelay;
import com.payflow.payment.service.CheckoutService;
import com.payflow.payment.service.PaymentQueries;
import com.payflow.payment.service.PaymentService;
import com.payflow.payment.service.TestPaymentMethods;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** HTTP surface of payment-service: merchant API, public checkout, admin, internal. */
@RestController
public class PaymentControllers {

    private final PaymentService payments;
    private final PaymentQueries queries;
    private final CheckoutService checkout;
    private final OutboxRelay outbox;

    public PaymentControllers(PaymentService payments, PaymentQueries queries, CheckoutService checkout, OutboxRelay outbox) {
        this.payments = payments;
        this.queries = queries;
        this.checkout = checkout;
        this.outbox = outbox;
    }

    public record FraudStatusRequest(String fraudStatus) {}

    // ------------------------------------------------------------------ merchant API

    /** Secret API key only; Idempotency-Key header required. */
    @PostMapping("/api/v1/payments")
    public ResponseEntity<Map<String, Object>> create(HttpServletRequest http,
                                                      @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                                                      @RequestBody(required = false) String body) {
        Caller caller = Caller.from(http);
        caller.requireApiKey();
        var result = payments.create(caller.merchantId(), idempotencyKey, body);
        var resp = ResponseEntity.status(result.status());
        if (result.replayed()) resp.header("Idempotent-Replayed", "true");
        return resp.body(result.body());
    }

    @GetMapping("/api/v1/payments")
    public Map<String, Object> list(HttpServletRequest http,
                                    @RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                    @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        String merchantId = Caller.from(http).requireMerchant();
        return queries.listPayments(new PaymentQueries.Filter(merchantId, status, q, from, to, null, page, size));
    }

    @GetMapping("/api/v1/payments/{paymentId}")
    public Map<String, Object> get(HttpServletRequest http, @PathVariable String paymentId) {
        return queries.payment(paymentId, Caller.from(http).requireMerchant());
    }

    @GetMapping("/api/v1/payments/{paymentId}/history")
    public Map<String, Object> history(HttpServletRequest http, @PathVariable String paymentId) {
        return queries.history(paymentId, Caller.from(http).requireMerchant());
    }

    @GetMapping("/api/v1/payments/{paymentId}/attempts")
    public Map<String, Object> attempts(HttpServletRequest http, @PathVariable String paymentId) {
        return queries.attempts(paymentId, Caller.from(http).requireMerchant());
    }

    @PostMapping("/api/v1/payments/{paymentId}/cancel")
    public Map<String, Object> cancel(HttpServletRequest http, @PathVariable String paymentId) {
        return payments.cancelByMerchant(Caller.from(http).requireMerchant(), paymentId);
    }

    @GetMapping("/api/v1/transactions")
    public Map<String, Object> transactions(HttpServletRequest http,
                                            @RequestParam(required = false) String status, @RequestParam(required = false) String method,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        String merchantId = Caller.from(http).requireMerchant();
        return queries.listTransactions(new PaymentQueries.Filter(merchantId, status, q, from, to, method, page, size));
    }

    @GetMapping("/api/v1/transactions/{txnId}")
    public Map<String, Object> transaction(HttpServletRequest http, @PathVariable String txnId) {
        return queries.transaction(txnId, Caller.from(http).requireMerchant());
    }

    // ------------------------------------------------------------------ hosted checkout (public; token in path)

    @GetMapping("/api/v1/checkout/sessions/{token}")
    public Map<String, Object> session(@PathVariable String token) {
        return checkout.session(token);
    }

    @PostMapping("/api/v1/checkout/sessions/{token}/confirm")
    public Map<String, Object> confirm(@PathVariable String token, @RequestBody(required = false) TestPaymentMethods.ConfirmRequest req) {
        if (req == null) throw ApiException.badRequest("Request body is required");
        return checkout.confirm(token, req);
    }

    @PostMapping("/api/v1/checkout/sessions/{token}/cancel")
    public Map<String, Object> checkoutCancel(@PathVariable String token) {
        return checkout.cancel(token);
    }

    // ------------------------------------------------------------------ admin

    @GetMapping("/api/v1/admin/payments")
    public Map<String, Object> adminList(HttpServletRequest http,
                                         @RequestParam(name = "merchant_id", required = false) String merchantId,
                                         @RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                         @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Caller.from(http).requireAdmin();
        return queries.listPayments(new PaymentQueries.Filter(blankToNull(merchantId), status, q, from, to, null, page, size));
    }

    @GetMapping("/api/v1/admin/payments/outbox")
    public Map<String, Object> adminOutbox(HttpServletRequest http,
                                           @RequestParam(required = false) String status,
                                           @RequestParam(required = false) String destination,
                                           @RequestParam(name = "payment_id", required = false) String paymentId,
                                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Caller.from(http).requireAdmin();
        return outbox.list(status, destination, paymentId, page, size);
    }

    @PostMapping("/api/v1/admin/payments/outbox/{id}/retry")
    public Map<String, Object> adminOutboxRetry(HttpServletRequest http, @PathVariable String id) {
        Caller.from(http).requireAdmin();
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("Outbox event not found");
        }
        return outbox.retry(uuid);
    }

    @GetMapping("/api/v1/admin/payments/{paymentId}")
    public Map<String, Object> adminGet(HttpServletRequest http, @PathVariable String paymentId) {
        Caller.from(http).requireAdmin();
        return queries.adminDetail(paymentId);
    }

    @GetMapping("/api/v1/admin/payments/{paymentId}/history")
    public Map<String, Object> adminHistory(HttpServletRequest http, @PathVariable String paymentId) {
        Caller.from(http).requireAdmin();
        return queries.history(paymentId, null);
    }

    @GetMapping("/api/v1/admin/payments/{paymentId}/attempts")
    public Map<String, Object> adminAttempts(HttpServletRequest http, @PathVariable String paymentId) {
        Caller.from(http).requireAdmin();
        return queries.attempts(paymentId, null);
    }

    @GetMapping("/api/v1/admin/transactions")
    public Map<String, Object> adminTransactions(HttpServletRequest http,
                                                 @RequestParam(name = "merchant_id", required = false) String merchantId,
                                                 @RequestParam(required = false) String status, @RequestParam(required = false) String method,
                                                 @RequestParam(required = false) String q,
                                                 @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                                 @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Caller.from(http).requireAdmin();
        return queries.listTransactions(new PaymentQueries.Filter(blankToNull(merchantId), status, q, from, to, method, page, size));
    }

    @GetMapping("/api/v1/admin/transactions/{txnId}")
    public Map<String, Object> adminTransaction(HttpServletRequest http, @PathVariable String txnId) {
        Caller.from(http).requireAdmin();
        return queries.transaction(txnId, null);
    }

    // ------------------------------------------------------------------ internal (fraud-service callback)

    @PostMapping("/internal/v1/payments/{paymentId}/fraud-status")
    public Map<String, Object> fraudStatus(@PathVariable String paymentId, @RequestBody(required = false) FraudStatusRequest req) {
        if (req == null) throw ApiException.badRequest("fraud_status is required");
        return payments.updateFraudStatus(paymentId, req.fraudStatus());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

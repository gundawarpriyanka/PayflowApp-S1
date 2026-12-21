package com.payflow.payment.service;

import com.payflow.common.util.Ids;
import com.payflow.common.web.ApiException;
import com.payflow.payment.client.FraudClient;
import com.payflow.payment.client.MerchantDirectory;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentAttempt;
import com.payflow.payment.domain.PaymentAttemptRepository;
import com.payflow.payment.domain.PaymentRepository;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.PaymentTransitions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hosted checkout (public, addressed by the opaque checkout token). Confirm flow:
 * REQUIRES_PAYMENT_METHOD → PROCESSING (tx 1) → fraud call outside any transaction (FRAUD_TIMEOUT_SECONDS, fail-safe) →
 * final status + attempt + outbox (tx 2).
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    private final PaymentRepository payments;
    private final PaymentAttemptRepository attempts;
    private final PaymentTransitions transitions;
    private final FraudClient fraud;
    private final FraudFeatures features;
    private final MerchantDirectory merchants;
    private final TransactionTemplate tx;

    public CheckoutService(PaymentRepository payments, PaymentAttemptRepository attempts, PaymentTransitions transitions,
                           FraudClient fraud, FraudFeatures features, MerchantDirectory merchants,
                           PlatformTransactionManager txManager) {
        this.payments = payments;
        this.attempts = attempts;
        this.transitions = transitions;
        this.fraud = fraud;
        this.features = features;
        this.merchants = merchants;
        this.tx = new TransactionTemplate(txManager);
    }

    public Map<String, Object> session(String token) {
        Payment p = byToken(token);
        String merchantName = p.getMerchantId();
        try {
            merchantName = merchants.find(p.getMerchantId()).map(m -> m.businessName() == null ? p.getMerchantId() : m.businessName())
                    .orElse(p.getMerchantId());
        } catch (Exception e) {
            log.warn("Merchant name unavailable for checkout session of {}", p.getPaymentId());
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("payment_id", p.getPaymentId());
        m.put("merchant_name", merchantName);
        m.put("order_id", p.getOrderId());
        m.put("description", p.getDescription());
        m.put("amount", p.getAmount());
        m.put("currency", p.getCurrency());
        m.put("status", p.getStatus());
        m.put("expires_at", PaymentViews.ts(p.getExpiresAt()));
        m.put("expired", p.statusEnum() == PaymentStatus.REQUIRES_PAYMENT_METHOD && !p.getExpiresAt().isAfter(Instant.now()));
        m.put("return_url", p.getReturnUrl());
        m.put("cancel_url", p.getCancelUrl());
        m.put("test_mode", true);
        m.put("failure_message", p.getFailureMessage());
        m.put("redirect_url", p.statusEnum().isTerminal() || p.statusEnum() == PaymentStatus.PENDING ? redirectUrl(p) : null);
        return m;
    }

    public Map<String, Object> confirm(String token, TestPaymentMethods.ConfirmRequest req) {
        // 0. Validate the (test) payment details before touching any state.
        TestPaymentMethods.Resolved method = TestPaymentMethods.resolve(req);
        String tokenHash = hashToken(token);

        // 1. REQUIRES_PAYMENT_METHOD → PROCESSING
        record Snapshot(String paymentId, FraudClient.FraudRequest fraudRequest, boolean expired) {}
        Snapshot snap = tx.execute(s -> {
            Payment p = payments.findByCheckoutTokenHash(tokenHash).orElseThrow(() -> ApiException.notFound("Checkout session not found"));
            if (p.statusEnum() != PaymentStatus.REQUIRES_PAYMENT_METHOD) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state_transition",
                        "This checkout session is no longer payable (status " + p.getStatus() + ")");
            }
            Instant now = Instant.now();
            if (!p.getExpiresAt().isAfter(now)) {
                p.setCancellationReason("EXPIRED");
                transitions.transition(p, PaymentStatus.CANCELLED, "Checkout session expired", "SYSTEM", now);
                return new Snapshot(p.getPaymentId(), null, true);
            }
            p.setPaymentMethod(method.method());
            transitions.transition(p, PaymentStatus.PROCESSING, "Customer confirmed with " + method.method(), "CUSTOMER", now);
            var fr = new FraudClient.FraudRequest(p.getPaymentId(), p.getMerchantId(), p.getCustomerRef(), p.getAmount(),
                    p.getCurrency(), method.method(), features.compute(p, now));
            return new Snapshot(p.getPaymentId(), fr, false);
        });
        if (snap.expired()) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_state_transition", "This checkout session has expired");
        }

        // 2. Fraud assessment (outside any DB transaction; never throws – fail-safe REVIEW).
        FraudClient.FraudResult risk = fraud.assess(snap.fraudRequest());

        // 3. Final status + attempt + outbox in ONE transaction.
        return tx.execute(s -> {
            Payment p = payments.findById(snap.paymentId()).orElseThrow();
            if (p.statusEnum() != PaymentStatus.PROCESSING) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state_transition", "Payment is no longer processing");
            }
            Instant now = Instant.now();
            p.setFraudAssessmentId(risk.assessmentId());
            p.setFraudDecision(risk.decision());
            p.setRiskScore(risk.riskScore());
            p.setRiskLevel(risk.riskLevel());
            p.setFraudReason(String.join(",", risk.reasonCodes()));

            PaymentAttempt a = new PaymentAttempt();
            a.setTxnId(Ids.prefixed("TXN-", 12));
            a.setPaymentId(p.getPaymentId());
            a.setMerchantId(p.getMerchantId());
            a.setCustomerRef(p.getCustomerRef());
            a.setAmount(p.getAmount());
            a.setCurrency(p.getCurrency());
            a.setPaymentMethod(method.method());
            a.setMethodDetail(method.detail());
            a.setSimulatedOutcome(method.outcome());
            a.setCreatedAt(now);

            String fraudNote = "fraud " + risk.decision() + (risk.reasonCodes().isEmpty() ? "" : " (" + String.join(",", risk.reasonCodes()) + ")");
            if ("BLOCK".equals(risk.decision())) {
                p.setFailureCode("FRAUD_BLOCKED");
                p.setFailureMessage("The payment was declined by risk checks.");
                a.setStatus("FAILED");
                a.setFailureCode("FRAUD_BLOCKED");
                a.setCompletedAt(now);
                transitions.transition(p, PaymentStatus.FAILED, "Blocked: " + fraudNote, "SYSTEM", now);
            } else {
                switch (method.outcome()) {
                    case "SUCCESS" -> {
                        p.setFraudStatus("REVIEW".equals(risk.decision()) ? "HELD" : "NONE");
                        a.setStatus("SUCCEEDED");
                        a.setCompletedAt(now);
                        transitions.transition(p, PaymentStatus.SUCCEEDED, "Payment authorised; " + fraudNote, "SYSTEM", now);
                    }
                    case "FAILURE" -> {
                        String code = "CARD".equals(method.method()) ? "CARD_DECLINED" : "PAYMENT_DECLINED";
                        p.setFailureCode(code);
                        p.setFailureMessage("CARD".equals(method.method()) ? "Your card was declined." : "The payment was declined by the bank.");
                        a.setStatus("FAILED");
                        a.setFailureCode(code);
                        a.setCompletedAt(now);
                        transitions.transition(p, PaymentStatus.FAILED, "Declined (" + code + "); " + fraudNote, "SYSTEM", now);
                    }
                    case "PENDING", "TIMEOUT" -> {
                        a.setStatus("PENDING");
                        transitions.transition(p, PaymentStatus.PENDING, "Awaiting processor confirmation; " + fraudNote, "SYSTEM", now);
                    }
                    case "CANCELLED" -> {
                        p.setCancellationReason("CUSTOMER_CANCELLED");
                        a.setStatus("CANCELLED");
                        a.setCompletedAt(now);
                        transitions.transition(p, PaymentStatus.CANCELLED, "Cancelled by customer at processor", "CUSTOMER", now);
                    }
                    default -> throw new IllegalStateException("Unknown outcome " + method.outcome());
                }
            }
            attempts.save(a);
            log.info("Checkout confirmed payment={} method={} outcome={} decision={} -> {}",
                    p.getPaymentId(), method.method(), method.outcome(), risk.decision(), p.getStatus());
            return confirmResponse(p);
        });
    }

    public Map<String, Object> cancel(String token) {
        String tokenHash = hashToken(token);
        return tx.execute(s -> {
            Payment p = payments.findByCheckoutTokenHash(tokenHash).orElseThrow(() -> ApiException.notFound("Checkout session not found"));
            if (p.statusEnum() == PaymentStatus.CANCELLED) return confirmResponse(p); // idempotent
            if (p.statusEnum() != PaymentStatus.REQUIRES_PAYMENT_METHOD) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state_transition",
                        "This checkout session can no longer be cancelled (status " + p.getStatus() + ")");
            }
            p.setCancellationReason("CUSTOMER_CANCELLED");
            transitions.transition(p, PaymentStatus.CANCELLED, "Cancelled by customer on checkout page", "CUSTOMER");
            return confirmResponse(p);
        });
    }

    private Map<String, Object> confirmResponse(Payment p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("payment_id", p.getPaymentId());
        m.put("status", p.getStatus());
        m.put("failure_code", p.getFailureCode());
        m.put("failure_message", p.getFailureMessage());
        m.put("redirect_url", redirectUrl(p));
        return m;
    }

    static String redirectUrl(Payment p) {
        String base = p.statusEnum() == PaymentStatus.CANCELLED ? p.getCancelUrl() : p.getReturnUrl();
        String sep = base.contains("?") ? "&" : "?";
        return base + sep + "payment_id=" + URLEncoder.encode(p.getPaymentId(), StandardCharsets.UTF_8)
                + "&status=" + URLEncoder.encode(p.getStatus(), StandardCharsets.UTF_8);
    }

    private Payment byToken(String token) {
        return payments.findByCheckoutTokenHash(hashToken(token)).orElseThrow(() -> ApiException.notFound("Checkout session not found"));
    }

    private static String hashToken(String token) {
        if (token == null || !token.startsWith("cs_test_") || token.length() > 100) {
            throw ApiException.notFound("Checkout session not found");
        }
        return Hashing.sha256Hex(token);
    }
}

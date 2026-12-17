package com.payflow.payment.service;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentAttempt;
import com.payflow.payment.domain.PaymentStatusHistory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Maps entities to the public snake_case API shapes (explicit maps = exact contract field names). */
@Component
public class PaymentViews {

    private final JsonMapper json;

    public PaymentViews(JsonMapper json) {
        this.json = json;
    }

    public Map<String, Object> payment(Payment p) {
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
        m.put("payment_method", p.getPaymentMethod());
        m.put("failure_code", p.getFailureCode());
        m.put("failure_message", p.getFailureMessage());
        m.put("cancellation_reason", p.getCancellationReason());
        Map<String, Object> fraud = new LinkedHashMap<>();
        fraud.put("decision", p.getFraudDecision());
        fraud.put("risk_score", p.getRiskScore());
        fraud.put("risk_level", p.getRiskLevel());
        fraud.put("fraud_status", p.getFraudStatus());
        fraud.put("assessment_id", p.getFraudAssessmentId());
        fraud.put("reason_codes", p.getFraudReason() == null || p.getFraudReason().isBlank()
                ? List.of() : Arrays.asList(p.getFraudReason().split(",")));
        m.put("fraud", fraud);
        m.put("metadata", metadata(p.getMetadata()));
        m.put("created_at", ts(p.getCreatedAt()));
        m.put("updated_at", ts(p.getUpdatedAt()));
        m.put("succeeded_at", ts(p.getSucceededAt()));
        m.put("expires_at", ts(p.getExpiresAt()));
        return m;
    }

    public Map<String, Object> history(PaymentStatusHistory h) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from_status", h.getFromStatus());
        m.put("to_status", h.getToStatus());
        m.put("reason", h.getReason());
        m.put("actor", h.getActor());
        m.put("created_at", ts(h.getCreatedAt()));
        return m;
    }

    public Map<String, Object> attempt(PaymentAttempt a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("txn_id", a.getTxnId());
        m.put("payment_id", a.getPaymentId());
        m.put("merchant_id", a.getMerchantId());
        m.put("customer_id", a.getCustomerRef());
        m.put("amount", a.getAmount());
        m.put("currency", a.getCurrency());
        m.put("payment_method", a.getPaymentMethod());
        m.put("method_detail", a.getMethodDetail());
        m.put("simulated_outcome", a.getSimulatedOutcome());
        m.put("status", a.getStatus());
        m.put("failure_code", a.getFailureCode());
        m.put("created_at", ts(a.getCreatedAt()));
        m.put("completed_at", ts(a.getCompletedAt()));
        return m;
    }

    private Object metadata(String raw) {
        if (raw == null) return null;
        try {
            return json.readValue(raw, Map.class);
        } catch (Exception e) {
            return null;
        }
    }

    public static String ts(Instant i) {
        return i == null ? null : i.truncatedTo(ChronoUnit.MILLIS).toString();
    }

    public static Map<String, Object> page(List<?> data, int page, int size, long total) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("data", data);
        m.put("page", page);
        m.put("size", size);
        m.put("total", total);
        return m;
    }
}

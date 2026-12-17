package com.payflow.payment.service;

import com.payflow.payment.domain.Payment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/** Fraud features computed from payment-service's OWN tables (same merchant + customer_ref). */
@Component
public class FraudFeatures {

    private final JdbcTemplate jdbc;

    public FraudFeatures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> compute(Payment p, Instant now) {
        OffsetDateTime hourAgo = OffsetDateTime.ofInstant(now.minus(Duration.ofHours(1)), ZoneOffset.UTC);
        OffsetDateTime dayAgo = OffsetDateTime.ofInstant(now.minus(Duration.ofHours(24)), ZoneOffset.UTC);
        Long attempts = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT h.payment_id) FROM payment_status_history h
                JOIN payments p ON p.payment_id = h.payment_id
                WHERE p.merchant_id = ? AND p.customer_ref = ? AND h.to_status = 'PROCESSING'
                  AND h.created_at > ? AND h.payment_id <> ?""",
                Long.class, p.getMerchantId(), p.getCustomerRef(), hourAgo, p.getPaymentId());
        Long failed = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payments
                WHERE merchant_id = ? AND customer_ref = ? AND status = 'FAILED' AND updated_at > ? AND payment_id <> ?""",
                Long.class, p.getMerchantId(), p.getCustomerRef(), dayAgo, p.getPaymentId());
        Map<String, Object> succ = jdbc.queryForMap("""
                SELECT COUNT(*) AS cnt, AVG(amount) AS avg_amount FROM payments
                WHERE merchant_id = ? AND customer_ref = ? AND status = 'SUCCEEDED' AND payment_id <> ?""",
                p.getMerchantId(), p.getCustomerRef(), p.getPaymentId());
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("customer_attempts_last_hour", attempts == null ? 0 : attempts);
        f.put("customer_failed_last_24h", failed == null ? 0 : failed);
        f.put("customer_successful_count", ((Number) succ.get("cnt")).longValue());
        f.put("customer_avg_amount", succ.get("avg_amount") == null ? null : Math.round(((Number) succ.get("avg_amount")).doubleValue()));
        f.put("minutes_since_payment_created", Math.max(0, Duration.between(p.getCreatedAt(), now).toMinutes()));
        return f;
    }
}

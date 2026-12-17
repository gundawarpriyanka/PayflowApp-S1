package com.payflow.payment.outbox;

import com.payflow.common.web.ApiException;
import com.payflow.payment.client.MerchantDirectory;
import com.payflow.payment.config.HttpClients;
import com.payflow.payment.config.PaymentSettings;
import com.payflow.payment.service.PaymentViews;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Delivers outbox rows: {@code SELECT … FOR UPDATE SKIP LOCKED LIMIT 20} (safe with several instances), exponential
 * backoff 2^attempts seconds, DEAD after max attempts (10). Destinations: ANALYTICS, LEDGER (internal token) and
 * merchant WEBHOOKs (HMAC-SHA256 {@code PayFlow-Signature: t=<unix>,v1=<hex>}, no internal token ever sent).
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    record Row(UUID id, UUID eventId, String eventType, String destination, String targetEndpointId,
               String merchantId, String paymentId, String payload, int attempts) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final PaymentSettings settings;
    private final MerchantDirectory merchants;
    private final RestClient http;

    public OutboxRelay(JdbcTemplate jdbc, PlatformTransactionManager txManager, PaymentSettings settings, MerchantDirectory merchants) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.settings = settings;
        this.merchants = merchants;
        this.http = HttpClients.restClient(Duration.ofSeconds(2), settings.deliveryTimeout());
    }

    @Scheduled(fixedDelayString = "${payflow.outbox.relay-interval-ms:1000}", initialDelay = 2000)
    public void scheduled() {
        try {
            relayOnce();
        } catch (Exception e) {
            log.error("Outbox relay iteration failed: {}", e.toString());
        }
    }

    /** Processes one batch; returns the number of rows handled. */
    public int relayOnce() {
        Integer n = tx.execute(s -> {
            List<Row> rows = jdbc.query("""
                    SELECT id, event_id, event_type, destination, target_endpoint_id, merchant_id, payment_id, payload::text AS payload, attempts
                    FROM outbox_events
                    WHERE status IN ('PENDING','FAILED') AND next_attempt_at <= now()
                    ORDER BY created_at, id
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED""", (rs, i) -> row(rs), settings.outboxBatchSize());
            for (Row r : rows) process(r);
            return rows.size();
        });
        return n == null ? 0 : n;
    }

    private void process(Row r) {
        try {
            String note = deliver(r);
            jdbc.update("UPDATE outbox_events SET status='DELIVERED', attempts = attempts + 1, delivered_at = now(), last_error = ? WHERE id = ?",
                    note, r.id());
        } catch (PermanentFailure e) {
            jdbc.update("UPDATE outbox_events SET status='DEAD', attempts = attempts + 1, last_error = ? WHERE id = ?", trim(e.getMessage()), r.id());
            log.warn("Outbox {} {} -> {} DEAD: {}", r.eventType(), r.paymentId(), r.destination(), e.getMessage());
        } catch (Exception e) {
            int attempts = r.attempts() + 1;
            String err = trim(e.getClass().getSimpleName() + ": " + e.getMessage());
            if (attempts >= settings.outboxMaxAttempts()) {
                jdbc.update("UPDATE outbox_events SET status='DEAD', attempts = ?, last_error = ? WHERE id = ?", attempts, err, r.id());
                log.warn("Outbox {} {} -> {} DEAD after {} attempts: {}", r.eventType(), r.paymentId(), r.destination(), attempts, err);
            } else {
                long backoff = 1L << Math.min(attempts, 20);
                jdbc.update("UPDATE outbox_events SET status='FAILED', attempts = ?, last_error = ?, next_attempt_at = ? WHERE id = ?",
                        attempts, err, OffsetDateTime.ofInstant(Instant.now().plusSeconds(backoff), ZoneOffset.UTC), r.id());
                log.info("Outbox {} {} -> {} failed (attempt {}), retry in {}s: {}", r.eventType(), r.paymentId(), r.destination(), attempts, backoff, err);
            }
        }
    }

    /** @return optional note stored in last_error for a delivered row */
    private String deliver(Row r) {
        switch (r.destination()) {
            case OutboxWriter.ANALYTICS -> {
                postInternal(settings.analyticsServiceUrl() + "/internal/v1/events", r.payload());
                return null;
            }
            case OutboxWriter.LEDGER -> {
                postInternal(settings.ledgerServiceUrl() + "/internal/v1/ledger/payment-credits", r.payload());
                return null;
            }
            case OutboxWriter.WEBHOOK -> {
                return r.targetEndpointId() == null ? fanOut(r) : deliverWebhook(r);
            }
            default -> throw new PermanentFailure("Unknown destination " + r.destination());
        }
    }

    private void postInternal(String url, String body) {
        http.post().uri(url)
                .header("X-Internal-Token", settings.internalToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    /** Expands a WEBHOOK fan-out row into one row per ACTIVE merchant endpoint (same event_id). */
    private String fanOut(Row r) {
        MerchantDirectory.MerchantInfo merchant;
        try {
            merchant = merchants.find(r.merchantId()).orElseThrow(() -> new PermanentFailure("Merchant " + r.merchantId() + " not found"));
        } catch (ApiException e) {
            throw new IllegalStateException("merchant-service unavailable");
        }
        List<MerchantDirectory.WebhookEndpoint> endpoints = new ArrayList<>(merchant.webhookEndpoints().stream()
                .filter(MerchantDirectory.WebhookEndpoint::active).toList());
        for (MerchantDirectory.WebhookEndpoint ep : endpoints) {
            jdbc.update("""
                    INSERT INTO outbox_events (id, event_id, event_type, destination, target_endpoint_id, merchant_id, payment_id,
                                               payload, status, attempts, next_attempt_at, created_at)
                    VALUES (?,?,?,?,?,?,?, CAST(? AS jsonb), 'PENDING', 0, now(), now())""",
                    UUID.randomUUID(), r.eventId(), r.eventType(), OutboxWriter.WEBHOOK, ep.id(), r.merchantId(), r.paymentId(), r.payload());
        }
        return "fan-out to " + endpoints.size() + " endpoint(s)";
    }

    private String deliverWebhook(Row r) {
        MerchantDirectory.MerchantInfo merchant;
        try {
            merchant = merchants.find(r.merchantId()).orElseThrow(() -> new PermanentFailure("Merchant " + r.merchantId() + " not found"));
        } catch (ApiException e) {
            throw new IllegalStateException("merchant-service unavailable");
        }
        MerchantDirectory.WebhookEndpoint ep = merchant.endpoint(r.targetEndpointId())
                .filter(MerchantDirectory.WebhookEndpoint::active)
                .orElseThrow(() -> new PermanentFailure("Webhook endpoint " + r.targetEndpointId() + " is no longer active"));
        if (ep.signingSecret() == null || ep.signingSecret().isBlank()) throw new PermanentFailure("Webhook endpoint has no signing secret");
        long t = Instant.now().getEpochSecond();
        String signature = "t=" + t + ",v1=" + hmacSha256Hex(ep.signingSecret(), t + "." + r.payload());
        http.post().uri(ep.url())
                .header("PayFlow-Signature", signature)
                .header("PayFlow-Event-Id", r.eventId().toString())
                .header("User-Agent", "PayFlow-Webhooks/1.0")
                .contentType(MediaType.APPLICATION_JSON)
                .body(r.payload())
                .retrieve()
                .toBodilessEntity();
        return null;
    }

    public static String hmacSha256Hex(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ admin view / retry

    public Map<String, Object> list(String status, String destination, String paymentId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw ApiException.badRequest("invalid paging");
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) { where.append(" AND status = ?"); args.add(status.trim().toUpperCase()); }
        if (destination != null && !destination.isBlank()) { where.append(" AND destination = ?"); args.add(destination.trim().toUpperCase()); }
        if (paymentId != null && !paymentId.isBlank()) { where.append(" AND payment_id = ?"); args.add(paymentId.trim()); }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<Map<String, Object>> data = jdbc.query(
                "SELECT * FROM outbox_events" + where + " ORDER BY created_at DESC, id LIMIT ? OFFSET ?", (rs, i) -> view(rs), pageArgs.toArray());
        Map<String, Object> counts = new LinkedHashMap<>();
        for (String s : List.of("PENDING", "DELIVERED", "FAILED", "DEAD")) counts.put(s, 0L);
        jdbc.query("SELECT status, COUNT(*) FROM outbox_events GROUP BY status", rs -> { counts.put(rs.getString(1), rs.getLong(2)); });
        Map<String, Object> m = PaymentViews.page(data, page, size, total == null ? 0 : total);
        m.put("counts", counts);
        return m;
    }

    public Map<String, Object> retry(UUID id) {
        int n = jdbc.update("""
                UPDATE outbox_events SET status = 'PENDING', next_attempt_at = now(),
                       attempts = CASE WHEN status = 'DEAD' THEN 0 ELSE attempts END
                WHERE id = ? AND status <> 'DELIVERED'""", id);
        if (n == 0) {
            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE id = ?", Integer.class, id);
            if (exists == null || exists == 0) throw ApiException.notFound("Outbox event not found");
            throw ApiException.conflict("conflict", "Outbox event was already delivered");
        }
        log.info("Outbox event {} re-queued by admin", id);
        return jdbc.queryForObject("SELECT * FROM outbox_events WHERE id = ?", (rs, i) -> view(rs), id);
    }

    private static Map<String, Object> view(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getString("id"));
        m.put("event_id", rs.getString("event_id"));
        m.put("event_type", rs.getString("event_type"));
        m.put("destination", rs.getString("destination"));
        m.put("target_endpoint_id", rs.getString("target_endpoint_id"));
        m.put("merchant_id", rs.getString("merchant_id"));
        m.put("payment_id", rs.getString("payment_id"));
        m.put("status", rs.getString("status"));
        m.put("attempts", rs.getInt("attempts"));
        m.put("next_attempt_at", ts(rs, "next_attempt_at"));
        m.put("last_error", rs.getString("last_error"));
        m.put("created_at", ts(rs, "created_at"));
        m.put("delivered_at", ts(rs, "delivered_at"));
        return m;
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("event_id", UUID.class), rs.getString("event_type"),
                rs.getString("destination"), rs.getString("target_endpoint_id"), rs.getString("merchant_id"),
                rs.getString("payment_id"), rs.getString("payload"), rs.getInt("attempts"));
    }

    private static String ts(ResultSet rs, String col) throws SQLException {
        OffsetDateTime t = rs.getObject(col, OffsetDateTime.class);
        return t == null ? null : PaymentViews.ts(t.toInstant());
    }

    private static String trim(String s) {
        if (s == null) return null;
        return s.length() > 900 ? s.substring(0, 900) : s;
    }

    /** Non-retryable delivery problem → DEAD immediately. */
    static class PermanentFailure extends RuntimeException {
        PermanentFailure(String msg) { super(msg); }
    }
}

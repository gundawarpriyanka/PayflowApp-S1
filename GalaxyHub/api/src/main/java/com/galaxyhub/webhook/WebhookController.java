package com.galaxyhub.webhook;

import java.time.Clock;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.galaxyhub.common.ApiException;
import com.galaxyhub.config.GalaxyHubProperties;
import com.galaxyhub.order.OrderService;
import com.galaxyhub.payflow.PayFlowClient;
import com.galaxyhub.payflow.PayFlowException;
import com.galaxyhub.payflow.PayFlowPayment;

/**
 * PayFlow webhook receiver. Public and CSRF-exempt; authenticity comes from the HMAC signature.
 * The event body is only a hint: the payment is re-fetched from the PayFlow API (authoritative) before the order changes.
 */
@RestController
public class WebhookController {
    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final GalaxyHubProperties.PayFlow cfg;
    private final JsonMapper json;
    private final JdbcClient jdbc;
    private final PayFlowClient payflow;
    private final OrderService orders;
    private final Clock clock;

    public WebhookController(GalaxyHubProperties props, JsonMapper json, JdbcClient jdbc, PayFlowClient payflow,
                             OrderService orders, java.util.Optional<Clock> clock) {
        this.cfg = props.payflow();
        this.json = json;
        this.jdbc = jdbc;
        this.payflow = payflow;
        this.orders = orders;
        this.clock = clock.orElse(Clock.systemUTC());
    }

    @PostMapping("/api/webhooks/payflow")
    public ResponseEntity<Map<String, Object>> receive(
            @RequestHeader(value = "PayFlow-Signature", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        if (cfg.webhookSecret() == null || cfg.webhookSecret().isBlank()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "webhooks_not_configured",
                    "PAYFLOW_WEBHOOK_SECRET is not configured – run payflow\\scripts\\seed-demo.ps1");
        }
        byte[] raw = body == null ? new byte[0] : body;
        long tolerance = cfg.webhookToleranceSeconds() > 0 ? cfg.webhookToleranceSeconds() : 300;
        var result = new WebhookSignatureVerifier(cfg.webhookSecret(), tolerance, clock).verify(signature, raw);
        if (result != WebhookSignatureVerifier.Result.VALID) {
            log.warn("Rejected PayFlow webhook: signature {}", result);
            throw ApiException.badRequest("invalid_signature", "Invalid webhook signature (" + result.name().toLowerCase() + ")");
        }

        JsonNode event;
        try {
            event = json.readTree(raw);
        } catch (RuntimeException e) {
            throw ApiException.badRequest("validation_error", "Webhook body is not valid JSON");
        }
        String eventId = textOrNull(event.path("event_id"));
        String type = textOrNull(event.path("type"));
        String paymentId = textOrNull(event.path("data").path("payment").path("payment_id"));
        if (eventId == null) throw ApiException.badRequest("validation_error", "event_id is missing");

        if (alreadyProcessed(eventId)) {
            log.info("PayFlow webhook {} ({}) already processed - ignored", eventId, type);
            return ResponseEntity.ok(Map.of("received", true, "duplicate", true));
        }
        if (paymentId != null) {
            try {
                PayFlowPayment payment = payflow.getPayment(paymentId); // authoritative state
                orders.applyPayment(payment);
            } catch (PayFlowException e) {
                // Not recorded as processed: PayFlow will redeliver and the reconciler also catches up.
                log.warn("PayFlow webhook {}: could not fetch payment {}: {}", eventId, paymentId, e.getMessage());
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "payment_provider_unavailable",
                        "Could not confirm the payment with PayFlow; please redeliver later");
            }
        }
        int inserted = jdbc.sql("insert into shop.processed_webhook_events(event_id, event_type) values (:id, :type) on conflict do nothing")
                .param("id", eventId).param("type", type).update();
        log.info("PayFlow webhook {} ({}) for payment {} processed", eventId, type, paymentId);
        return ResponseEntity.ok(Map.of("received", true, "duplicate", inserted == 0));
    }

    private boolean alreadyProcessed(String eventId) {
        return jdbc.sql("select count(*) from shop.processed_webhook_events where event_id = :id")
                .param("id", eventId).query(Long.class).single() > 0;
    }

    private static String textOrNull(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) return null;
        String s = n.asString();
        return s == null || s.isBlank() ? null : s;
    }
}

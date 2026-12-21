package com.galaxyhub.webhook;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import tools.jackson.databind.JsonNode;

import com.galaxyhub.support.IntegrationTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WebhookApiTest extends IntegrationTestBase {
    private static final String SECRET = "whsec_test_secret";

    private String[] pendingOrder() throws Exception {
        Cookie s = register("hook@example.com");
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TS-256-BLK\",\"quantity\":1}")).andExpect(status().isOk());
        JsonNode r = read(mvc.perform(web(post("/api/checkout"), s, ADDRESS)).andExpect(status().isOk()).andReturn());
        return new String[] {r.path("orderId").asString(), PAYFLOW.payments.keySet().iterator().next()};
    }

    private String event(String eventId, String paymentId, String orderId, String status) {
        // The event claims a status, but GalaxyHub re-fetches the payment from PayFlow anyway.
        return "{\"event_id\":\"" + eventId + "\",\"type\":\"payment." + status.toLowerCase() + "\",\"created_at\":\"2026-12-14T10:15:30Z\","
                + "\"data\":{\"payment\":{\"payment_id\":\"" + paymentId + "\",\"order_id\":\"" + orderId + "\",\"status\":\"" + status + "\"}}}";
    }

    private String orderStatus(String orderId) {
        return jdbc.sql("select status from shop.orders where order_id = :id").param("id", orderId).query(String.class).single();
    }

    @Test
    void validSignatureUpdatesOrderFromAuthoritativePayFlowState() throws Exception {
        String[] o = pendingOrder();
        PAYFLOW.setStatus(o[1], "SUCCEEDED");
        byte[] body = event("evt_1", o[1], o[0], "SUCCEEDED").getBytes(StandardCharsets.UTF_8);
        long t = Instant.now().getEpochSecond();
        // No cookie / no CSRF header: the webhook is exempt.
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("PayFlow-Signature", WebhookSignatureVerifier.header(SECRET, t, body)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(false));
        assertThat(orderStatus(o[0])).isEqualTo("PAID");
        assertThat(PAYFLOW.requests("GET", "/api/v1/payments/" + o[1])).hasSize(1);
    }

    @Test
    void forgedEventClaimIsNotTrusted() throws Exception {
        String[] o = pendingOrder();
        // PayFlow still says REQUIRES_PAYMENT_METHOD; the (validly signed) body claims SUCCEEDED.
        byte[] body = event("evt_claim", o[1], o[0], "SUCCEEDED").getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("PayFlow-Signature", WebhookSignatureVerifier.header(SECRET, Instant.now().getEpochSecond(), body)))
                .andExpect(status().isOk());
        assertThat(orderStatus(o[0])).isEqualTo("PENDING_PAYMENT");
    }

    @Test
    void invalidSignatureIsRejected() throws Exception {
        String[] o = pendingOrder();
        PAYFLOW.setStatus(o[1], "SUCCEEDED");
        byte[] body = event("evt_bad", o[1], o[0], "SUCCEEDED").getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("PayFlow-Signature", WebhookSignatureVerifier.header("wrong_secret", Instant.now().getEpochSecond(), body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("invalid_signature"));
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        assertThat(orderStatus(o[0])).isEqualTo("PENDING_PAYMENT");
        assertThat(PAYFLOW.requests("GET", "/api/v1/payments/")).isEmpty();
    }

    @Test
    void staleTimestampIsRejected() throws Exception {
        String[] o = pendingOrder();
        PAYFLOW.setStatus(o[1], "SUCCEEDED");
        byte[] body = event("evt_old", o[1], o[0], "SUCCEEDED").getBytes(StandardCharsets.UTF_8);
        long old = Instant.now().getEpochSecond() - 301;
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("PayFlow-Signature", WebhookSignatureVerifier.header(SECRET, old, body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value("Invalid webhook signature (stale)"));
        assertThat(orderStatus(o[0])).isEqualTo("PENDING_PAYMENT");
    }

    @Test
    void replayedEventIsProcessedOnce() throws Exception {
        String[] o = pendingOrder();
        PAYFLOW.setStatus(o[1], "FAILED");
        byte[] body = event("evt_dup", o[1], o[0], "FAILED").getBytes(StandardCharsets.UTF_8);
        String sig = WebhookSignatureVerifier.header(SECRET, Instant.now().getEpochSecond(), body);
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body).header("PayFlow-Signature", sig))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(false));
        assertThat(orderStatus(o[0])).isEqualTo("PAYMENT_FAILED");
        assertThat(stock("TS-256-BLK")).isEqualTo(10);
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content(body).header("PayFlow-Signature", sig))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true));
        assertThat(PAYFLOW.requests("GET", "/api/v1/payments/")).hasSize(1);
        assertThat(stock("TS-256-BLK")).isEqualTo(10); // not released twice
    }
}

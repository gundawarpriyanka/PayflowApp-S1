package com.galaxyhub.payflow;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.galaxyhub.config.GalaxyHubProperties;

/** Server-to-server client for the PayFlow payments API (secret key auth). */
@Component
public class PayFlowClient {
    private static final Logger log = LoggerFactory.getLogger(PayFlowClient.class);

    private final GalaxyHubProperties.PayFlow cfg;
    private final RestClient http;
    private final JsonMapper json;

    public PayFlowClient(GalaxyHubProperties props, RestClient.Builder builder, JsonMapper json) {
        this.cfg = props.payflow();
        this.json = json;
        Duration connect = cfg.connectTimeout() == null ? Duration.ofSeconds(3) : cfg.connectTimeout();
        Duration read = cfg.readTimeout() == null ? Duration.ofSeconds(10) : cfg.readTimeout();
        HttpClient jdk = HttpClient.newBuilder().connectTimeout(connect).version(HttpClient.Version.HTTP_1_1).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(read);
        String base = cfg.baseUrl() == null ? "http://localhost:8100" : cfg.baseUrl().replaceAll("/+$", "");
        this.http = builder.clone().baseUrl(base).requestFactory(factory).build();
    }

    public boolean configured() { return cfg.configured(); }

    public record CreatePayment(String orderId, long amount, String customerId, String description,
                                String returnUrl, String cancelUrl) {}

    public PayFlowPayment createPayment(CreatePayment req, String idempotencyKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("order_id", req.orderId());
        body.put("amount", req.amount());
        body.put("currency", "INR");
        body.put("customer_id", req.customerId());
        body.put("description", req.description());
        body.put("return_url", req.returnUrl());
        body.put("cancel_url", req.cancelUrl());
        body.put("metadata", Map.of("source", "galaxyhub"));
        return call("create payment for " + req.orderId(), () -> http.post().uri("/api/v1/payments")
                .headers(h -> auth(h, idempotencyKey))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve().body(byte[].class));
    }

    public PayFlowPayment getPayment(String paymentId) {
        return call("get payment " + paymentId, () -> http.get().uri("/api/v1/payments/{id}", paymentId)
                .headers(h -> auth(h, null))
                .retrieve().body(byte[].class));
    }

    public PayFlowPayment cancelPayment(String paymentId) {
        return call("cancel payment " + paymentId, () -> http.post().uri("/api/v1/payments/{id}/cancel", paymentId)
                .headers(h -> auth(h, null))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of())
                .retrieve().body(byte[].class));
    }

    private void auth(HttpHeaders h, String idempotencyKey) {
        h.setBearerAuth(cfg.secretKey() == null ? "" : cfg.secretKey().trim());
        h.setAccept(java.util.List.of(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON));
        if (idempotencyKey != null) h.set("Idempotency-Key", idempotencyKey);
        String rid = MDC.get("requestId");
        if (rid != null) h.set("X-Request-Id", rid);
    }

    private PayFlowPayment call(String what, java.util.function.Supplier<byte[]> exchange) {
        if (!configured()) {
            throw new PayFlowException(0, "not_configured", "PAYFLOW_SECRET_KEY is not configured", false, null);
        }
        try {
            byte[] raw = exchange.get();
            return parse(json.readTree(raw == null ? "{}".getBytes(StandardCharsets.UTF_8) : raw));
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            String code = null, detail = null;
            try {
                JsonNode p = json.readTree(e.getResponseBodyAsByteArray());
                code = text(p, "code");
                detail = text(p, "detail");
                if (detail == null) detail = text(p, "title");
            } catch (RuntimeException ignored) {
                // not problem+json
            }
            log.warn("PayFlow {} failed: HTTP {} code={} detail={}", what, status, code, detail);
            throw new PayFlowException(status, code == null ? "http_" + status : code,
                    detail == null ? "PayFlow returned HTTP " + status : detail, status >= 500 || status == 429, e);
        } catch (ResourceAccessException e) {
            log.warn("PayFlow {} failed: unreachable ({})", what, e.getMostSpecificCause().getClass().getSimpleName());
            throw new PayFlowException(0, "unreachable", "PayFlow is unreachable", true, e);
        } catch (PayFlowException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("PayFlow {} failed: {}", what, e.toString());
            throw new PayFlowException(0, "bad_response", "Unexpected response from PayFlow", true, e);
        }
    }

    static PayFlowPayment parse(JsonNode n) {
        String id = text(n, "payment_id");
        if (id == null) throw new IllegalStateException("payment_id missing in PayFlow response");
        return new PayFlowPayment(id, text(n, "order_id"), n.path("amount").asLong(0), text(n, "currency"),
                text(n, "status"), text(n, "checkout_url"), text(n, "failure_code"), text(n, "failure_message"),
                text(n, "cancellation_reason"));
    }

    static String text(JsonNode n, String field) {
        JsonNode v = n == null ? null : n.get(field);
        if (v == null || v.isNull() || v.isMissingNode()) return null;
        String s = v.asString();
        return s == null || s.isBlank() ? null : s;
    }
}

package com.payflow.payment.client;

import com.payflow.common.web.ApiException;
import com.payflow.payment.config.HttpClients;
import com.payflow.payment.config.PaymentSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Merchant lookup via merchant-service {@code GET /internal/v1/merchants/{id}} (positive results cached 60 s).
 * The response contains decrypted webhook signing secrets: they are kept in memory only, never logged or stored.
 */
@Component
public class MerchantDirectory {

    private static final Logger log = LoggerFactory.getLogger(MerchantDirectory.class);

    public record WebhookEndpoint(String id, String url, String signingSecret, String status) {
        public boolean active() { return status == null || "ACTIVE".equalsIgnoreCase(status); }
        @Override public String toString() { return "WebhookEndpoint[id=" + id + ", url=" + url + ", status=" + status + "]"; }
    }

    public record MerchantInfo(String merchantId, String businessName, String status,
                               List<String> allowedRedirectOrigins, List<WebhookEndpoint> webhookEndpoints) {
        public boolean active() { return "ACTIVE".equals(status); }
        public Optional<WebhookEndpoint> endpoint(String id) {
            return webhookEndpoints.stream().filter(e -> e.id().equals(id)).findFirst();
        }
    }

    /** merchant-service could not be reached / answered with an error. */
    public static class MerchantServiceUnavailable extends ApiException {
        public MerchantServiceUnavailable(String detail) {
            super(HttpStatus.SERVICE_UNAVAILABLE, "service_unavailable", detail);
        }
    }

    private record Cached(MerchantInfo info, Instant expiresAt) {}

    private final PaymentSettings settings;
    private final JsonMapper json;
    private final RestClient http;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public MerchantDirectory(PaymentSettings settings, JsonMapper json) {
        this.settings = settings;
        this.json = json;
        this.http = HttpClients.restClient(Duration.ofSeconds(2), Duration.ofSeconds(5));
    }

    /** @return merchant, or empty when merchant-service says 404; throws {@link MerchantServiceUnavailable} otherwise */
    public Optional<MerchantInfo> find(String merchantId) {
        Cached c = cache.get(merchantId);
        if (c != null && c.expiresAt().isAfter(Instant.now())) return Optional.of(c.info());
        String body;
        try {
            body = http.get()
                    .uri(settings.merchantServiceUrl() + "/internal/v1/merchants/{id}", merchantId)
                    .header("X-Internal-Token", settings.internalToken())
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (Exception e) {
            log.warn("merchant-service lookup failed for {}: {}", merchantId, e.getClass().getSimpleName());
            throw new MerchantServiceUnavailable("Merchant service is unavailable");
        }
        MerchantInfo info = parse(merchantId, body);
        cache.put(merchantId, new Cached(info, Instant.now().plus(settings.merchantCacheTtl())));
        return Optional.of(info);
    }

    public void evict(String merchantId) { cache.remove(merchantId); }

    public void clear() { cache.clear(); }

    @SuppressWarnings("unchecked")
    private MerchantInfo parse(String merchantId, String body) {
        Map<String, Object> m;
        try {
            m = json.readValue(body, Map.class);
        } catch (Exception e) {
            throw new MerchantServiceUnavailable("Merchant service returned an invalid response");
        }
        List<String> origins = new ArrayList<>();
        if (m.get("allowed_redirect_origins") instanceof List<?> l) {
            for (Object o : l) if (o != null) origins.add(o.toString());
        }
        List<WebhookEndpoint> endpoints = new ArrayList<>();
        if (m.get("webhook_endpoints") instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> e && e.get("id") != null && e.get("url") != null) {
                    endpoints.add(new WebhookEndpoint(e.get("id").toString(), e.get("url").toString(),
                            e.get("signing_secret") == null ? null : e.get("signing_secret").toString(),
                            e.get("status") == null ? null : e.get("status").toString()));
                }
            }
        }
        return new MerchantInfo(
                m.get("merchant_id") == null ? merchantId : m.get("merchant_id").toString(),
                m.get("business_name") == null ? null : m.get("business_name").toString(),
                m.get("status") == null ? null : m.get("status").toString(),
                List.copyOf(origins), List.copyOf(endpoints));
    }
}

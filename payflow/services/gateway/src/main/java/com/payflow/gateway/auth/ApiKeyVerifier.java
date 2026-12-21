package com.payflow.gateway.auth;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Verifies secret API keys with merchant-service ({@code POST /internal/v1/api-keys/verify}) and caches
 * positive answers for 30 s keyed by SHA-256 of the key (the key itself is never kept in memory maps).
 */
public class ApiKeyVerifier {

    public record KeyInfo(boolean valid, String keyId, String merchantId, String merchantStatus, String keyType) {
        public static final KeyInfo INVALID = new KeyInfo(false, null, null, null, null);
    }

    /** Thrown when merchant-service cannot be reached or answers unexpectedly. */
    public static class VerifierUnavailableException extends RuntimeException {
        public VerifierUnavailableException(String msg, Throwable cause) { super(msg, cause); }
    }

    private record Cached(KeyInfo info, long expiresAtNanos) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MAX_ENTRIES = 10_000;

    private final HttpClient http;
    private final URI verifyUri;
    private final String internalToken;
    private final Duration ttl;
    private final Duration timeout;
    private final LongSupplier nanoClock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public ApiKeyVerifier(HttpClient http, String merchantBaseUrl, String internalToken, Duration ttl, Duration timeout, LongSupplier nanoClock) {
        this.http = http;
        this.verifyUri = URI.create(merchantBaseUrl.replaceAll("/+$", "") + "/internal/v1/api-keys/verify");
        this.internalToken = internalToken;
        this.ttl = ttl;
        this.timeout = timeout;
        this.nanoClock = nanoClock;
    }

    public KeyInfo verify(String apiKey, String requestId) {
        String cacheKey = sha256(apiKey);
        long now = nanoClock.getAsLong();
        Cached hit = cache.get(cacheKey);
        if (hit != null && hit.expiresAtNanos() - now > 0) return hit.info();

        KeyInfo info = callMerchantService(apiKey, requestId);
        if (info.valid()) {
            if (cache.size() >= MAX_ENTRIES) cache.clear();
            cache.put(cacheKey, new Cached(info, now + ttl.toNanos()));
        } else {
            cache.remove(cacheKey);
        }
        return info;
    }

    public void invalidateAll() { cache.clear(); }

    private KeyInfo callMerchantService(String apiKey, String requestId) {
        try {
            String body = JSON.writeValueAsString(Map.of("api_key", apiKey));
            HttpRequest.Builder b = HttpRequest.newBuilder(verifyUri).timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("X-Internal-Token", internalToken)
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            if (requestId != null) b.header("X-Request-Id", requestId);
            HttpResponse<byte[]> res = http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) {
                throw new VerifierUnavailableException("merchant-service answered " + res.statusCode() + " to key verification", null);
            }
            JsonNode n = JSON.readTree(res.body());
            if (!n.path("valid").asBoolean(false)) return KeyInfo.INVALID;
            return new KeyInfo(true, text(n, "key_id"), text(n, "merchant_id"), text(n, "merchant_status"), text(n, "key_type"));
        } catch (IOException e) {
            throw new VerifierUnavailableException("merchant-service unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VerifierUnavailableException("interrupted", e);
        } catch (VerifierUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new VerifierUnavailableException("invalid verification response", e);
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asString();
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

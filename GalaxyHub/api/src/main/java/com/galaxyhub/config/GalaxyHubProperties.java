package com.galaxyhub.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "galaxyhub")
public record GalaxyHubProperties(
        String publicUrl,
        Jwt jwt,
        Cookie cookie,
        Seed seed,
        int reservationMinutes,
        int maxQtyPerSku,
        Jobs jobs,
        PayFlow payflow) {

    public record Jwt(String secret, Duration ttl) {}

    public record Cookie(boolean secure) {}

    public record Seed(boolean enabled) {}

    public record Jobs(boolean enabled, long reconcileIntervalMs, long syncAfterSeconds) {}

    public record PayFlow(String baseUrl, String secretKey, String webhookSecret,
                          long webhookToleranceSeconds, Duration connectTimeout, Duration readTimeout) {
        public boolean configured() {
            return secretKey != null && !secretKey.isBlank();
        }
    }

    public String publicUrlNoSlash() {
        String u = publicUrl == null || publicUrl.isBlank() ? "http://localhost:3000" : publicUrl.trim();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }
}

package com.payflow.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@ConfigurationProperties("gateway")
public record GatewayProperties(
        String internalToken,
        String jwtSecret,
        Map<String, String> services,
        List<String> corsAllowedOrigins,
        int rateLimitPerMinute,
        int authRateLimitPerMinute,
        Duration apiKeyCacheTtl,
        Duration connectTimeout,
        Duration readTimeout,
        long maxBodyBytes) {

    public GatewayProperties {
        if (services == null) services = Map.of();
        if (corsAllowedOrigins == null) corsAllowedOrigins = List.of("http://localhost:3100");
        if (rateLimitPerMinute <= 0) rateLimitPerMinute = 120;
        if (authRateLimitPerMinute <= 0) authRateLimitPerMinute = 10;
        if (apiKeyCacheTtl == null) apiKeyCacheTtl = Duration.ofSeconds(30);
        if (connectTimeout == null) connectTimeout = Duration.ofSeconds(2);
        if (readTimeout == null) readTimeout = Duration.ofSeconds(15);
        if (maxBodyBytes <= 0) maxBodyBytes = 1024 * 1024;
    }
}

package com.payflow.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Settings bound from {@code payflow.*} (values ultimately come from the repo-root .env). */
@ConfigurationProperties("payflow")
public record MerchantProperties(
        String jwtSecret,
        Duration jwtTtl,
        String apiKeyPepper,
        String dataKey,
        boolean devMode,
        String webBaseUrl,
        boolean cookieSecure,
        int bcryptStrength,
        String adminBootstrapEmail,
        String adminBootstrapPassword) {

    public MerchantProperties {
        if (jwtTtl == null) jwtTtl = Duration.ofHours(8);
        if (webBaseUrl == null || webBaseUrl.isBlank()) webBaseUrl = "http://localhost:3100";
        if (bcryptStrength < 4) bcryptStrength = 12;
    }
}

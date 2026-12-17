package com.payflow.payment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Typed access to payment-service settings (all have local defaults; see application.yml). */
@Component
public class PaymentSettings {

    @Value("${payflow.checkout-base-url:http://localhost:3100}") private String checkoutBaseUrl;
    @Value("${payflow.payment-expiry-minutes:15}") private long paymentExpiryMinutes;
    @Value("${payflow.pending-resolve-seconds:30}") private long pendingResolveSeconds;
    @Value("${payflow.fraud-service-url:http://localhost:8105}") private String fraudServiceUrl;
    @Value("${payflow.merchant-service-url:http://localhost:8101}") private String merchantServiceUrl;
    @Value("${payflow.ledger-service-url:http://localhost:8103}") private String ledgerServiceUrl;
    @Value("${payflow.analytics-service-url:http://localhost:8104}") private String analyticsServiceUrl;
    @Value("${PAYFLOW_INTERNAL_TOKEN:}") private String internalToken;
    @Value("${payflow.fraud-timeout-seconds:${FRAUD_TIMEOUT_SECONDS:10}}") private long fraudTimeoutSeconds;
    /** Optional millisecond override (tests); <= 0 means use fraud-timeout-seconds. */
    @Value("${payflow.fraud-timeout-ms:0}") private long fraudTimeoutMs;
    @Value("${payflow.merchant-cache-seconds:60}") private long merchantCacheSeconds;
    @Value("${payflow.outbox.batch-size:20}") private int outboxBatchSize;
    @Value("${payflow.outbox.max-attempts:10}") private int outboxMaxAttempts;
    @Value("${payflow.outbox.delivery-timeout-ms:5000}") private long deliveryTimeoutMs;
    @Value("${payflow.jobs.stuck-processing-minutes:5}") private long stuckProcessingMinutes;

    public String checkoutBaseUrl() { return stripSlash(checkoutBaseUrl); }
    public Duration paymentExpiry() { return Duration.ofMinutes(paymentExpiryMinutes); }
    public Duration pendingResolve() { return Duration.ofSeconds(pendingResolveSeconds); }
    public String fraudServiceUrl() { return stripSlash(fraudServiceUrl); }
    public String merchantServiceUrl() { return stripSlash(merchantServiceUrl); }
    public String ledgerServiceUrl() { return stripSlash(ledgerServiceUrl); }
    public String analyticsServiceUrl() { return stripSlash(analyticsServiceUrl); }
    public String internalToken() { return internalToken; }
    public Duration fraudTimeout() { return fraudTimeoutMs > 0 ? Duration.ofMillis(fraudTimeoutMs) : Duration.ofSeconds(fraudTimeoutSeconds); }
    public Duration merchantCacheTtl() { return Duration.ofSeconds(merchantCacheSeconds); }
    public int outboxBatchSize() { return outboxBatchSize; }
    public int outboxMaxAttempts() { return outboxMaxAttempts; }
    public Duration deliveryTimeout() { return Duration.ofMillis(deliveryTimeoutMs); }
    public Duration stuckProcessing() { return Duration.ofMinutes(stuckProcessingMinutes); }

    private static String stripSlash(String s) {
        return s != null && s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}

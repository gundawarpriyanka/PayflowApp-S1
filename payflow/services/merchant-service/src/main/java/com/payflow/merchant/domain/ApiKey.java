package com.payflow.merchant.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "api_keys")
public class ApiKey {

    @Id
    @Column(name = "key_id")
    private UUID keyId;
    @Column(name = "merchant_id", nullable = false, length = 12)
    private String merchantId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Enums.KeyType type;
    @Column(nullable = false, length = 10)
    private String mode = "TEST";
    @Column(nullable = false, length = 12)
    private String prefix;
    @Column(nullable = false, length = 4)
    private String last4;
    @Column(name = "secret_hash", length = 64)
    private String secretHash;
    @Column(name = "publishable_value", length = 64)
    private String publishableValue;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Enums.KeyStatus status;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "revoked_at")
    private Instant revokedAt;
    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    protected ApiKey() {}

    public static ApiKey secret(String merchantId, String prefix, String last4, String secretHash, Instant now) {
        ApiKey k = base(merchantId, Enums.KeyType.SECRET, prefix, last4, now);
        k.secretHash = secretHash;
        return k;
    }

    public static ApiKey publishable(String merchantId, String value, Instant now) {
        ApiKey k = base(merchantId, Enums.KeyType.PUBLISHABLE, value.substring(0, 12), value.substring(value.length() - 4), now);
        k.publishableValue = value;
        return k;
    }

    private static ApiKey base(String merchantId, Enums.KeyType type, String prefix, String last4, Instant now) {
        ApiKey k = new ApiKey();
        k.keyId = UUID.randomUUID();
        k.merchantId = merchantId;
        k.type = type;
        k.prefix = prefix;
        k.last4 = last4;
        k.status = Enums.KeyStatus.ACTIVE;
        k.createdAt = now;
        return k;
    }

    public void revoke(Instant now) {
        if (status != Enums.KeyStatus.REVOKED) {
            status = Enums.KeyStatus.REVOKED;
            revokedAt = now;
        }
    }

    public UUID getKeyId() { return keyId; }
    public String getMerchantId() { return merchantId; }
    public Enums.KeyType getType() { return type; }
    public String getMode() { return mode; }
    public String getPrefix() { return prefix; }
    public String getLast4() { return last4; }
    public String getSecretHash() { return secretHash; }
    public String getPublishableValue() { return publishableValue; }
    public Enums.KeyStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public Instant getLastUsedAt() { return lastUsedAt; }
}

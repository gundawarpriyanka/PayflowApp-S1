package com.payflow.merchant.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "email_verifications")
public class EmailVerification {

    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;
    @Column(name = "merchant_id", nullable = false, length = 12)
    private String merchantId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "used_at")
    private Instant usedAt;

    protected EmailVerification() {}

    public EmailVerification(String tokenHash, String merchantId, Instant now, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.merchantId = merchantId;
        this.createdAt = now;
        this.expiresAt = expiresAt;
    }

    public String getTokenHash() { return tokenHash; }
    public String getMerchantId() { return merchantId; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getUsedAt() { return usedAt; }
    public boolean isUsable(Instant now) { return usedAt == null && expiresAt.isAfter(now); }
    public void markUsed(Instant now) { this.usedAt = now; }
}

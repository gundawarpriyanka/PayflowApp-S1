package com.payflow.merchant.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpoint {

    @Id
    private UUID id;
    @Column(name = "merchant_id", nullable = false, length = 12)
    private String merchantId;
    @Column(nullable = false, length = 2048)
    private String url;
    @Column(name = "secret_ciphertext", nullable = false, columnDefinition = "text")
    private String secretCiphertext;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Enums.WebhookStatus status;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected WebhookEndpoint() {}

    public WebhookEndpoint(String merchantId, String url, String secretCiphertext, Instant now) {
        this.id = UUID.randomUUID();
        this.merchantId = merchantId;
        this.url = url;
        this.secretCiphertext = secretCiphertext;
        this.status = Enums.WebhookStatus.ACTIVE;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public String getUrl() { return url; }
    public String getSecretCiphertext() { return secretCiphertext; }
    public Enums.WebhookStatus getStatus() { return status; }
    public void disable() { this.status = Enums.WebhookStatus.DISABLED; }
    public Instant getCreatedAt() { return createdAt; }
}

package com.payflow.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "payouts")
public class Payout {
    @Id
    @Column(name = "payout_id", length = 20)
    private String payoutId;
    @Column(name = "merchant_id", nullable = false, length = 32)
    private String merchantId;
    @Column(name = "amount", nullable = false)
    private long amount;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "status", nullable = false, length = 10)
    private String status;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Payout() {}

    public String getPayoutId() { return payoutId; }
    public String getMerchantId() { return merchantId; }
    public long getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}

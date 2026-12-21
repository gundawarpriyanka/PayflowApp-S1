package com.payflow.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Ledger account. merchant_id is null for platform accounts (clearing accounts). */
@Entity
@Table(name = "accounts")
public class Account {
    @Id
    @Column(name = "account_id")
    private UUID accountId;
    @Column(name = "merchant_id", length = 32)
    private String merchantId;
    @Column(name = "type", nullable = false, length = 40)
    private String type;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() {}

    public UUID getAccountId() { return accountId; }
    public String getMerchantId() { return merchantId; }
    public String getType() { return type; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
}

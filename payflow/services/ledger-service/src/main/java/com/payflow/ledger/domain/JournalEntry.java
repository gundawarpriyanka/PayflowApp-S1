package com.payflow.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "journal_entries")
public class JournalEntry {
    @Id
    @Column(name = "entry_id", length = 20)
    private String entryId;
    @Column(name = "source_type", nullable = false, length = 20)
    private String sourceType;
    @Column(name = "source_id", nullable = false, length = 64)
    private String sourceId;
    @Column(name = "entry_type", nullable = false, length = 20)
    private String entryType;
    @Column(name = "merchant_id", nullable = false, length = 32)
    private String merchantId;
    @Column(name = "amount", nullable = false)
    private long amount;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "description")
    private String description;
    @Column(name = "event_id", length = 64)
    private String eventId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected JournalEntry() {}

    public String getEntryId() { return entryId; }
    public String getSourceType() { return sourceType; }
    public String getSourceId() { return sourceId; }
    public String getEntryType() { return entryType; }
    public String getMerchantId() { return merchantId; }
    public long getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public String getEventId() { return eventId; }
    public Instant getCreatedAt() { return createdAt; }
}

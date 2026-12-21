package com.payflow.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "postings")
public class Posting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "entry_id", nullable = false, length = 20)
    private String entryId;
    @Column(name = "account_id", nullable = false)
    private UUID accountId;
    @Column(name = "direction", nullable = false, length = 6)
    private String direction;
    @Column(name = "amount", nullable = false)
    private long amount;

    protected Posting() {}

    public Long getId() { return id; }
    public String getEntryId() { return entryId; }
    public UUID getAccountId() { return accountId; }
    public String getDirection() { return direction; }
    public long getAmount() { return amount; }
}

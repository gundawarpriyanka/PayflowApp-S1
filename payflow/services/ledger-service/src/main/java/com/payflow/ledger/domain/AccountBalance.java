package com.payflow.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.util.UUID;

/** Running balance per account (credits minus debits), updated in the same transaction as the postings. */
@Entity
@Table(name = "account_balances")
public class AccountBalance {
    @Id
    @Column(name = "account_id")
    private UUID accountId;
    @Column(name = "balance", nullable = false)
    private long balance;
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected AccountBalance() {}

    public UUID getAccountId() { return accountId; }
    public long getBalance() { return balance; }
    public int getVersion() { return version; }
}

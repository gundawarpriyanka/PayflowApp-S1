package com.payflow.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "payment_status_history")
public class PaymentStatusHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "payment_id", nullable = false, length = 20)
    private String paymentId;
    @Column(name = "from_status", length = 32)
    private String fromStatus;
    @Column(name = "to_status", nullable = false, length = 32)
    private String toStatus;
    @Column(name = "reason", length = 500)
    private String reason;
    @Column(name = "actor", nullable = false, length = 20)
    private String actor;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PaymentStatusHistory() {}

    public PaymentStatusHistory(String paymentId, String fromStatus, String toStatus, String reason, String actor, Instant createdAt) {
        this.paymentId = paymentId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reason = reason == null ? null : (reason.length() > 500 ? reason.substring(0, 500) : reason);
        this.actor = actor;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getPaymentId() { return paymentId; }
    public String getFromStatus() { return fromStatus; }
    public String getToStatus() { return toStatus; }
    public String getReason() { return reason; }
    public String getActor() { return actor; }
    public Instant getCreatedAt() { return createdAt; }
}

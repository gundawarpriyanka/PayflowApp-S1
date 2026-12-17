package com.payflow.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;
import java.util.UUID;

/** Transactional outbox row. Written in the same DB transaction as the payment change; delivered by OutboxRelay. */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id
    @Column(name = "id")
    private UUID id;
    @Column(name = "event_id", nullable = false)
    private UUID eventId;
    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;
    @Column(name = "destination", nullable = false, length = 10)
    private String destination;
    @Column(name = "target_endpoint_id", length = 64)
    private String targetEndpointId;
    @Column(name = "merchant_id", nullable = false, length = 32)
    private String merchantId;
    @Column(name = "payment_id", nullable = false, length = 20)
    private String paymentId;
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String payload;
    @Column(name = "status", nullable = false, length = 10)
    private String status;
    @Column(name = "attempts", nullable = false)
    private int attempts;
    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;
    @Column(name = "last_error", length = 1000)
    private String lastError;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "delivered_at")
    private Instant deliveredAt;

    protected OutboxEvent() {}

    public OutboxEvent(UUID eventId, String eventType, String destination, String targetEndpointId,
                       String merchantId, String paymentId, String payload, Instant now) {
        this.id = UUID.randomUUID();
        this.eventId = eventId;
        this.eventType = eventType;
        this.destination = destination;
        this.targetEndpointId = targetEndpointId;
        this.merchantId = merchantId;
        this.paymentId = paymentId;
        this.payload = payload;
        this.status = "PENDING";
        this.attempts = 0;
        this.nextAttemptAt = now;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public String getDestination() { return destination; }
    public String getTargetEndpointId() { return targetEndpointId; }
    public String getMerchantId() { return merchantId; }
    public String getPaymentId() { return paymentId; }
    public String getPayload() { return payload; }
    public String getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
}

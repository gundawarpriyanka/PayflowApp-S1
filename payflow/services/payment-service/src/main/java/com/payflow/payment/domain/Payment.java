package com.payflow.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;

@Entity
@Table(name = "payments")
public class Payment {
    @Id
    @Column(name = "payment_id", length = 20)
    private String paymentId;
    @Column(name = "merchant_id", nullable = false, length = 32)
    private String merchantId;
    @Column(name = "order_id", nullable = false, length = 64)
    private String orderId;
    @Column(name = "customer_ref", nullable = false, length = 64)
    private String customerRef;
    @Column(name = "amount", nullable = false)
    private long amount;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "description", length = 500)
    private String description;
    @Column(name = "status", nullable = false, length = 32)
    private String status;
    @Column(name = "cancellation_reason", length = 64)
    private String cancellationReason;
    @Column(name = "failure_code", length = 64)
    private String failureCode;
    @Column(name = "failure_message")
    private String failureMessage;
    @Column(name = "return_url", nullable = false, length = 2048)
    private String returnUrl;
    @Column(name = "cancel_url", nullable = false, length = 2048)
    private String cancelUrl;
    @Column(name = "metadata", columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String metadata;
    @Column(name = "checkout_token_hash", nullable = false, length = 64, unique = true)
    private String checkoutTokenHash;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "payment_method", length = 20)
    private String paymentMethod;
    @Column(name = "fraud_assessment_id", length = 32)
    private String fraudAssessmentId;
    @Column(name = "fraud_decision", length = 10)
    private String fraudDecision;
    @Column(name = "fraud_reason", length = 500)
    private String fraudReason;
    @Column(name = "risk_score")
    private Integer riskScore;
    @Column(name = "risk_level", length = 10)
    private String riskLevel;
    @Column(name = "fraud_status", nullable = false, length = 10)
    private String fraudStatus = "NONE";
    @Version
    @Column(name = "version", nullable = false)
    private Integer version; // wrapper: null = new entity (persist, not merge)
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "succeeded_at")
    private Instant succeededAt;

    public Payment() {}

    public PaymentStatus statusEnum() { return status == null ? null : PaymentStatus.valueOf(status); }

    /** Only {@code PaymentTransitions} should call this (it enforces the state machine). */
    void setStatusInternal(PaymentStatus s) { this.status = s.name(); }

    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String v) { this.paymentId = v; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String v) { this.orderId = v; }
    public String getCustomerRef() { return customerRef; }
    public void setCustomerRef(String v) { this.customerRef = v; }
    public long getAmount() { return amount; }
    public void setAmount(long v) { this.amount = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getStatus() { return status; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String v) { this.cancellationReason = v; }
    public String getFailureCode() { return failureCode; }
    public void setFailureCode(String v) { this.failureCode = v; }
    public String getFailureMessage() { return failureMessage; }
    public void setFailureMessage(String v) { this.failureMessage = v; }
    public String getReturnUrl() { return returnUrl; }
    public void setReturnUrl(String v) { this.returnUrl = v; }
    public String getCancelUrl() { return cancelUrl; }
    public void setCancelUrl(String v) { this.cancelUrl = v; }
    public String getMetadata() { return metadata; }
    public void setMetadata(String v) { this.metadata = v; }
    public String getCheckoutTokenHash() { return checkoutTokenHash; }
    public void setCheckoutTokenHash(String v) { this.checkoutTokenHash = v; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant v) { this.expiresAt = v; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String v) { this.paymentMethod = v; }
    public String getFraudAssessmentId() { return fraudAssessmentId; }
    public void setFraudAssessmentId(String v) { this.fraudAssessmentId = v; }
    public String getFraudDecision() { return fraudDecision; }
    public void setFraudDecision(String v) { this.fraudDecision = v; }
    public String getFraudReason() { return fraudReason; }
    public void setFraudReason(String v) { this.fraudReason = v; }
    public Integer getRiskScore() { return riskScore; }
    public void setRiskScore(Integer v) { this.riskScore = v; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String v) { this.riskLevel = v; }
    public String getFraudStatus() { return fraudStatus; }
    public void setFraudStatus(String v) { this.fraudStatus = v; }
    public Integer getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant v) { this.createdAt = v; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant v) { this.updatedAt = v; }
    public Instant getSucceededAt() { return succeededAt; }
    public void setSucceededAt(Instant v) { this.succeededAt = v; }
}

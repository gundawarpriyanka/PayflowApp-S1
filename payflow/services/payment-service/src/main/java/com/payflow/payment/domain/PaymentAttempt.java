package com.payflow.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** A transaction = one attempt to pay a payment with a concrete method. Holds only masked method details. */
@Entity
@Table(name = "payment_attempts")
public class PaymentAttempt {
    @Id
    @Column(name = "txn_id", length = 20)
    private String txnId;
    @Column(name = "payment_id", nullable = false, length = 20)
    private String paymentId;
    @Column(name = "merchant_id", nullable = false, length = 32)
    private String merchantId;
    @Column(name = "customer_ref", nullable = false, length = 64)
    private String customerRef;
    @Column(name = "amount", nullable = false)
    private long amount;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "payment_method", nullable = false, length = 20)
    private String paymentMethod;
    @Column(name = "method_detail", nullable = false, length = 100)
    private String methodDetail;
    @Column(name = "simulated_outcome", nullable = false, length = 20)
    private String simulatedOutcome;
    @Column(name = "status", nullable = false, length = 20)
    private String status;
    @Column(name = "failure_code", length = 64)
    private String failureCode;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "completed_at")
    private Instant completedAt;

    public PaymentAttempt() {}

    public String getTxnId() { return txnId; }
    public void setTxnId(String v) { this.txnId = v; }
    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String v) { this.paymentId = v; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public String getCustomerRef() { return customerRef; }
    public void setCustomerRef(String v) { this.customerRef = v; }
    public long getAmount() { return amount; }
    public void setAmount(long v) { this.amount = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String v) { this.paymentMethod = v; }
    public String getMethodDetail() { return methodDetail; }
    public void setMethodDetail(String v) { this.methodDetail = v; }
    public String getSimulatedOutcome() { return simulatedOutcome; }
    public void setSimulatedOutcome(String v) { this.simulatedOutcome = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public String getFailureCode() { return failureCode; }
    public void setFailureCode(String v) { this.failureCode = v; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant v) { this.createdAt = v; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant v) { this.completedAt = v; }
}

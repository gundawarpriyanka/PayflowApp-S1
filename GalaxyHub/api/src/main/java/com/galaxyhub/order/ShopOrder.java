package com.galaxyhub.order;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity(name = "ShopOrder")
@Table(name = "orders")
public class ShopOrder {
    @Id
    @Column(name = "order_id")
    private String orderId;
    @Column(name = "customer_id", nullable = false)
    private UUID customerId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;
    @Column(nullable = false)
    private long total;
    @Column(nullable = false)
    private String currency = "INR";
    @Column(name = "shipping_name", nullable = false)
    private String shippingName;
    @Column(name = "shipping_mobile", nullable = false)
    private String shippingMobile;
    @Column(name = "shipping_address_line1", nullable = false)
    private String shippingAddressLine1;
    @Column(name = "shipping_address_line2")
    private String shippingAddressLine2;
    @Column(name = "shipping_city", nullable = false)
    private String shippingCity;
    @Column(name = "shipping_state", nullable = false)
    private String shippingState;
    @Column(name = "shipping_pincode", nullable = false)
    private String shippingPincode;
    @Column(name = "payflow_payment_id")
    private String payflowPaymentId;
    @Column(name = "payment_status")
    private String paymentStatus;
    @Column(name = "payment_failure_message")
    private String paymentFailureMessage;
    @Column(name = "checkout_url")
    private String checkoutUrl;
    @Column(name = "payment_attempts", nullable = false)
    private int paymentAttempts;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "paid_at")
    private Instant paidAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShopOrder() {}

    public ShopOrder(String orderId, UUID customerId, long total, String shippingName, String shippingMobile,
                     String line1, String line2, String city, String state, String pincode) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.status = OrderStatus.PENDING_PAYMENT;
        this.total = total;
        this.shippingName = shippingName;
        this.shippingMobile = shippingMobile;
        this.shippingAddressLine1 = line1;
        this.shippingAddressLine2 = line2;
        this.shippingCity = city;
        this.shippingState = state;
        this.shippingPincode = pincode;
        this.paymentAttempts = 1;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void touch() { this.updatedAt = Instant.now(); }

    public String getOrderId() { return orderId; }
    public UUID getCustomerId() { return customerId; }
    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public long getTotal() { return total; }
    public String getCurrency() { return currency; }
    public String getShippingName() { return shippingName; }
    public String getShippingMobile() { return shippingMobile; }
    public String getShippingAddressLine1() { return shippingAddressLine1; }
    public String getShippingAddressLine2() { return shippingAddressLine2; }
    public String getShippingCity() { return shippingCity; }
    public String getShippingState() { return shippingState; }
    public String getShippingPincode() { return shippingPincode; }
    public String getPayflowPaymentId() { return payflowPaymentId; }
    public void setPayflowPaymentId(String v) { this.payflowPaymentId = v; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String v) { this.paymentStatus = v; }
    public String getPaymentFailureMessage() { return paymentFailureMessage; }
    public void setPaymentFailureMessage(String v) { this.paymentFailureMessage = v == null || v.length() <= 500 ? v : v.substring(0, 500); }
    public String getCheckoutUrl() { return checkoutUrl; }
    public void setCheckoutUrl(String v) { this.checkoutUrl = v; }
    public int getPaymentAttempts() { return paymentAttempts; }
    public void setPaymentAttempts(int v) { this.paymentAttempts = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPaidAt() { return paidAt; }
    public void setPaidAt(Instant v) { this.paidAt = v; }
    public Instant getUpdatedAt() { return updatedAt; }
}

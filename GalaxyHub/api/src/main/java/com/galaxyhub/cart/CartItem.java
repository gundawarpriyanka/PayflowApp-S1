package com.galaxyhub.cart;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "cart_items")
@IdClass(CartItem.Key.class)
public class CartItem {
    @Id
    @Column(name = "customer_id")
    private UUID customerId;
    @Id
    private String sku;
    @Column(nullable = false)
    private int quantity;
    @Column(name = "added_at", nullable = false)
    private Instant addedAt;

    protected CartItem() {}

    public CartItem(UUID customerId, String sku, int quantity) {
        this.customerId = customerId;
        this.sku = sku;
        this.quantity = quantity;
        this.addedAt = Instant.now();
    }

    public UUID getCustomerId() { return customerId; }
    public String getSku() { return sku; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public Instant getAddedAt() { return addedAt; }

    public static class Key implements Serializable {
        private UUID customerId;
        private String sku;

        public Key() {}
        public Key(UUID customerId, String sku) { this.customerId = customerId; this.sku = sku; }

        @Override public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(customerId, k.customerId) && Objects.equals(sku, k.sku);
        }
        @Override public int hashCode() { return Objects.hash(customerId, sku); }
    }
}

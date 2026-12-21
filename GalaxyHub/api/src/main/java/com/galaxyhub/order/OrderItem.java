package com.galaxyhub.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_items")
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "order_id", nullable = false)
    private String orderId;
    @Column(nullable = false)
    private String sku;
    @Column(name = "product_name", nullable = false)
    private String productName;
    @Column(nullable = false)
    private String colour;
    @Column(nullable = false)
    private String storage;
    private String image;
    @Column(name = "unit_price", nullable = false)
    private long unitPrice;
    @Column(nullable = false)
    private int quantity;
    @Column(name = "line_total", nullable = false)
    private long lineTotal;

    protected OrderItem() {}

    public OrderItem(String orderId, String sku, String productName, String colour, String storage, String image,
                     long unitPrice, int quantity) {
        this.orderId = orderId;
        this.sku = sku;
        this.productName = productName;
        this.colour = colour;
        this.storage = storage;
        this.image = image;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
        this.lineTotal = Pricing.lineTotal(unitPrice, quantity);
    }

    public Long getId() { return id; }
    public String getOrderId() { return orderId; }
    public String getSku() { return sku; }
    public String getProductName() { return productName; }
    public String getColour() { return colour; }
    public String getStorage() { return storage; }
    public String getImage() { return image; }
    public long getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
    public long getLineTotal() { return lineTotal; }
}

package com.payflow.merchant.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "merchants")
public class Merchant {

    @Id
    @Column(name = "merchant_id", length = 12)
    private String merchantId;
    @Column(name = "business_name", nullable = false, length = 200)
    private String businessName;
    @Column(name = "business_type", length = 100)
    private String businessType;
    @Column(name = "owner_name", nullable = false, length = 200)
    private String ownerName;
    @Column(nullable = false, length = 320)
    private String email;
    @Column(length = 20)
    private String mobile;
    @Column(length = 500)
    private String website;
    @Column(nullable = false, length = 60)
    private String country;
    @Column(name = "default_currency", nullable = false, length = 3)
    private String defaultCurrency;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Enums.MerchantStatus status;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "allowed_redirect_origins", nullable = false, columnDefinition = "text[]")
    private String[] allowedRedirectOrigins = new String[0];
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Merchant() {}

    public Merchant(String merchantId, String businessName, String businessType, String ownerName, String email,
                    String mobile, String website, String country, String defaultCurrency, Instant now) {
        this.merchantId = merchantId;
        this.businessName = businessName;
        this.businessType = businessType;
        this.ownerName = ownerName;
        this.email = email;
        this.mobile = mobile;
        this.website = website;
        this.country = country;
        this.defaultCurrency = defaultCurrency;
        this.status = Enums.MerchantStatus.REGISTERED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public String getMerchantId() { return merchantId; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String v) { this.businessName = v; }
    public String getBusinessType() { return businessType; }
    public void setBusinessType(String v) { this.businessType = v; }
    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String v) { this.ownerName = v; }
    public String getEmail() { return email; }
    public String getMobile() { return mobile; }
    public void setMobile(String v) { this.mobile = v; }
    public String getWebsite() { return website; }
    public void setWebsite(String v) { this.website = v; }
    public String getCountry() { return country; }
    public String getDefaultCurrency() { return defaultCurrency; }
    public Enums.MerchantStatus getStatus() { return status; }
    public void setStatus(Enums.MerchantStatus s, Instant now) { this.status = s; this.updatedAt = now; }
    public List<String> getAllowedRedirectOrigins() {
        return allowedRedirectOrigins == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(allowedRedirectOrigins));
    }
    public void setAllowedRedirectOrigins(List<String> origins) { this.allowedRedirectOrigins = origins.toArray(String[]::new); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void touch(Instant now) { this.updatedAt = now; }
}

package com.payflow.merchant.domain;

/** Holder for the small domain enums (stored as their names). */
public final class Enums {
    private Enums() {}
    public enum MerchantStatus { REGISTERED, PENDING_VERIFICATION, ACTIVE, SUSPENDED }
    public enum Role { MERCHANT, ADMIN }
    public enum KeyType { PUBLISHABLE, SECRET }
    public enum KeyStatus { ACTIVE, REVOKED }
    public enum WebhookStatus { ACTIVE, DISABLED }
}

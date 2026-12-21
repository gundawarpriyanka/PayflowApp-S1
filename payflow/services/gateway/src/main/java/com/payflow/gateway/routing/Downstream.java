package com.payflow.gateway.routing;

/** Backend services the gateway routes to (key = name used in {@code gateway.services.*}). */
public enum Downstream {
    MERCHANT("merchant"), PAYMENT("payment"), LEDGER("ledger"), ANALYTICS("analytics"), FRAUD("fraud");

    private final String key;
    Downstream(String key) { this.key = key; }
    public String key() { return key; }
}

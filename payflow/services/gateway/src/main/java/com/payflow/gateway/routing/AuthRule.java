package com.payflow.gateway.routing;

/** Who may call a route (contract §4: P, K, M, A and combinations). */
public enum AuthRule {
    /** P – anyone; credentials are ignored. */
    PUBLIC,
    /** Any portal session (merchant or admin JWT) – /auth/me, /auth/logout. */
    SESSION,
    /** M – merchant JWT. */
    MERCHANT,
    /** K or M – secret API key or merchant JWT. */
    KEY_OR_MERCHANT,
    /** K – secret API key only. */
    KEY,
    /** A – admin JWT. */
    ADMIN;

    public boolean acceptsApiKey() { return this == KEY || this == KEY_OR_MERCHANT; }
}

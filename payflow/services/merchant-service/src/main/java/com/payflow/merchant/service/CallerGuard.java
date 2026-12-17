package com.payflow.merchant.service;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;

/** Defence in depth: the gateway already enforces roles, the service re-checks the trusted headers. */
public final class CallerGuard {
    private CallerGuard() {}

    /** A merchant portal user (JWT, role MERCHANT). */
    public static String portalMerchant(Caller caller) {
        if (caller.userId() == null || caller.merchantId() == null) throw ApiException.unauthorized("Merchant login required");
        if (!"MERCHANT".equals(caller.role()) || caller.isApiKey()) throw ApiException.forbidden("Merchant portal session required");
        return caller.merchantId();
    }

    public static void admin(Caller caller) {
        if (caller.userId() == null) throw ApiException.unauthorized("Login required");
        caller.requireAdmin();
    }

    public static String user(Caller caller) {
        if (caller.userId() == null || caller.isApiKey()) throw ApiException.unauthorized("Login required");
        return caller.userId();
    }
}

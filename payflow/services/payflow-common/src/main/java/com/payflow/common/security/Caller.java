package com.payflow.common.security;

import com.payflow.common.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * The authenticated caller as established by the gateway (trusted headers, only accepted together with
 * a valid internal token – see {@link InternalTokenFilter}).
 *
 * @param authType  API_KEY, JWT or NONE
 * @param merchantId merchant the caller acts for (null for admins / anonymous)
 * @param userId    portal user id (null for API-key calls)
 * @param role      MERCHANT, ADMIN or null
 */
public record Caller(String authType, String merchantId, String userId, String role) {

    public static final String H_AUTH_TYPE = "X-PF-Auth-Type";
    public static final String H_MERCHANT_ID = "X-PF-Merchant-Id";
    public static final String H_USER_ID = "X-PF-User-Id";
    public static final String H_ROLE = "X-PF-Role";

    public static Caller from(HttpServletRequest request) {
        return new Caller(
                blankToNull(request.getHeader(H_AUTH_TYPE)),
                blankToNull(request.getHeader(H_MERCHANT_ID)),
                blankToNull(request.getHeader(H_USER_ID)),
                blankToNull(request.getHeader(H_ROLE)));
    }

    public boolean isAdmin() { return "ADMIN".equals(role); }
    public boolean isApiKey() { return "API_KEY".equals(authType); }

    /** Merchant id of a merchant caller (API key or merchant JWT); 401 otherwise. */
    public String requireMerchant() {
        if (merchantId == null) throw ApiException.unauthorized("Merchant authentication required");
        return merchantId;
    }

    public void requireAdmin() {
        if (!isAdmin()) throw ApiException.forbidden("Administrator role required");
    }

    public void requireApiKey() {
        if (!isApiKey() || merchantId == null) throw ApiException.unauthorized("A secret API key is required for this endpoint");
    }

    public String actorLabel() {
        if (isAdmin()) return "ADMIN";
        if (isApiKey()) return "MERCHANT_API";
        if (merchantId != null) return "MERCHANT";
        return "ANONYMOUS";
    }

    private static String blankToNull(String s) { return (s == null || s.isBlank()) ? null : s.trim(); }
}

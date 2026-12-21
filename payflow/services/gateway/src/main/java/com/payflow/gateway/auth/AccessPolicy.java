package com.payflow.gateway.auth;

import com.payflow.gateway.routing.AuthRule;

import java.util.Locale;
import java.util.Set;

/** Pure authorization decisions (unit tested). */
public final class AccessPolicy {

    public enum Decision { ALLOW, UNAUTHORIZED, FORBIDDEN }

    public static final String CSRF_HEADER = "X-Requested-With";
    public static final String CSRF_VALUE = "payflow-web";
    private static final Set<String> STATE_CHANGING = Set.of("POST", "PUT", "PATCH", "DELETE");

    private AccessPolicy() {}

    public static Decision decide(AuthRule rule, Principal p) {
        boolean allowed = switch (rule) {
            case PUBLIC -> true;
            case SESSION -> p.isMerchantJwt() || p.isAdminJwt();
            case MERCHANT -> p.isMerchantJwt();
            case KEY_OR_MERCHANT -> p.isApiKey() || p.isMerchantJwt();
            case KEY -> p.isApiKey();
            case ADMIN -> p.isAdminJwt();
        };
        if (allowed) return Decision.ALLOW;
        return p.isAnonymous() ? Decision.UNAUTHORIZED : Decision.FORBIDDEN;
    }

    /** Cookie-authenticated state-changing requests must carry {@code X-Requested-With: payflow-web}. */
    public static boolean csrfViolation(String method, Principal p, String requestedWith) {
        if (!p.fromCookie()) return false;
        if (!STATE_CHANGING.contains(method.toUpperCase(Locale.ROOT))) return false;
        return !CSRF_VALUE.equals(requestedWith);
    }
}

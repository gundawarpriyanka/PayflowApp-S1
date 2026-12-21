package com.payflow.gateway.auth;

/** Who is calling, as established by the gateway. */
public record Principal(Type type, String userId, String merchantId, String role, boolean fromCookie, String keyId) {

    public enum Type { NONE, JWT, API_KEY }

    public static final Principal ANONYMOUS = new Principal(Type.NONE, null, null, null, false, null);

    public static Principal jwt(String userId, String role, String merchantId, boolean fromCookie) {
        return new Principal(Type.JWT, userId, merchantId, role, fromCookie, null);
    }

    public static Principal apiKey(String keyId, String merchantId) {
        return new Principal(Type.API_KEY, null, merchantId, "MERCHANT", false, keyId);
    }

    public boolean isAnonymous() { return type == Type.NONE; }
    public boolean isApiKey() { return type == Type.API_KEY; }
    public boolean isMerchantJwt() { return type == Type.JWT && "MERCHANT".equals(role) && merchantId != null; }
    public boolean isAdminJwt() { return type == Type.JWT && "ADMIN".equals(role); }

    /** Bucket key for the per-key / per-user rate limit. */
    public String rateKey() {
        return switch (type) {
            case API_KEY -> "key:" + keyId;
            case JWT -> "user:" + userId;
            case NONE -> null;
        };
    }
}

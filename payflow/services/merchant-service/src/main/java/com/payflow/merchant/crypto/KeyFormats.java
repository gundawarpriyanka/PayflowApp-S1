package com.payflow.merchant.crypto;

import com.payflow.common.util.Ids;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Formats of PayFlow keys and tokens (pk_test_, sk_test_, whsec_), plus small hashing helpers. */
public final class KeyFormats {

    public static final String PUBLISHABLE_PREFIX = "pk_test_";
    public static final String SECRET_PREFIX = "sk_test_";
    public static final String WEBHOOK_SECRET_PREFIX = "whsec_";
    public static final int LOOKUP_PREFIX_LENGTH = 12;

    private KeyFormats() {}

    public static String newPublishableKey() { return PUBLISHABLE_PREFIX + Ids.base62(24); }
    public static String newSecretKey() { return SECRET_PREFIX + Ids.base62(32); }
    public static String newWebhookSecret() { return WEBHOOK_SECRET_PREFIX + Ids.base62(32); }
    public static String newVerificationToken() { return Ids.base62(40); }

    public static boolean looksLikeSecretKey(String key) {
        return key != null && key.length() == SECRET_PREFIX.length() + 32 && key.startsWith(SECRET_PREFIX)
                && key.substring(SECRET_PREFIX.length()).chars().allMatch(KeyFormats::isBase62);
    }

    public static boolean looksLikePublishableKey(String key) {
        return key != null && key.length() == PUBLISHABLE_PREFIX.length() + 24 && key.startsWith(PUBLISHABLE_PREFIX)
                && key.substring(PUBLISHABLE_PREFIX.length()).chars().allMatch(KeyFormats::isBase62);
    }

    /** First 12 chars – stored in clear to narrow the lookup before the constant-time HMAC compare. */
    public static String lookupPrefix(String key) { return key.substring(0, LOOKUP_PREFIX_LENGTH); }

    public static String last4(String key) { return key.substring(key.length() - 4); }

    public static String maskedSecret(String last4) { return SECRET_PREFIX + "••••" + last4; }

    public static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isBase62(int c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }
}

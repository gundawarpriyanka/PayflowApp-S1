package com.payflow.merchant.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/** HMAC-SHA256(pepper, key) – the only form in which secret API keys are stored. */
public class ApiKeyHasher {

    private final SecretKeySpec key;

    public ApiKeyHasher(String pepper) {
        if (pepper == null || pepper.length() < 16) {
            throw new IllegalStateException("PAYFLOW_API_KEY_PEPPER must be configured (>= 16 chars)");
        }
        this.key = new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String hash(String apiKey) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(apiKey.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    /** Constant-time comparison of a presented key against a stored HMAC hex. */
    public boolean matches(String apiKey, String storedHashHex) {
        if (apiKey == null || storedHashHex == null) return false;
        return MessageDigest.isEqual(hash(apiKey).getBytes(StandardCharsets.US_ASCII),
                storedHashHex.getBytes(StandardCharsets.US_ASCII));
    }
}

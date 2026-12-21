package com.galaxyhub.webhook;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies {@code PayFlow-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256(secret, t + "." + rawBody)>}.
 * Constant-time comparison, tolerance window against replay of old deliveries.
 */
public final class WebhookSignatureVerifier {
    public enum Result { VALID, MISSING, MALFORMED, STALE, MISMATCH }

    private final byte[] secret;
    private final long toleranceSeconds;
    private final Clock clock;

    public WebhookSignatureVerifier(String secret, long toleranceSeconds, Clock clock) {
        this.secret = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        this.toleranceSeconds = toleranceSeconds;
        this.clock = clock;
    }

    public Result verify(String header, byte[] rawBody) {
        if (header == null || header.isBlank()) return Result.MISSING;
        Long t = null;
        List<String> v1 = new ArrayList<>();
        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            switch (kv[0].trim()) {
                case "t" -> {
                    try { t = Long.parseLong(kv[1].trim()); } catch (NumberFormatException e) { return Result.MALFORMED; }
                }
                case "v1" -> v1.add(kv[1].trim().toLowerCase(Locale.ROOT));
                default -> { }
            }
        }
        if (t == null || v1.isEmpty()) return Result.MALFORMED;
        long now = clock.instant().getEpochSecond();
        if (Math.abs(now - t) > toleranceSeconds) return Result.STALE;
        byte[] expected = sign(secret, t, rawBody).getBytes(StandardCharsets.US_ASCII);
        boolean ok = false;
        for (String candidate : v1) {
            ok |= MessageDigest.isEqual(expected, candidate.getBytes(StandardCharsets.US_ASCII));
        }
        return ok ? Result.VALID : Result.MISMATCH;
    }

    /** hex(HMAC-SHA256(secret, t + "." + body)) */
    public static String sign(byte[] secret, long t, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.length == 0 ? new byte[1] : secret, "HmacSHA256"));
            mac.update((t + ".").getBytes(StandardCharsets.UTF_8));
            mac.update(body == null ? new byte[0] : body);
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String header(String secret, long t, byte[] body) {
        return "t=" + t + ",v1=" + sign(secret.getBytes(StandardCharsets.UTF_8), t, body);
    }
}

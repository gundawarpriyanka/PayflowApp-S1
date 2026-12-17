package com.payflow.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.AbstractSerializer;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.json.JsonMapper;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

/** Mints tokens the way merchant-service does (HS256, same claims). */
public final class TestJwts {
    public static final String SECRET = "gateway-test-jwt-secret-0123456789-abcdefgh";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TestJwts() {}

    public static String token(String secret, String userId, String role, String merchantId, Instant now, Duration ttl) {
        return Jwts.builder()
                .json(new AbstractSerializer<Map<String, ?>>() {
                    @Override protected void doSerialize(Map<String, ?> m, OutputStream out) throws Exception { out.write(JSON.writeValueAsBytes(m)); }
                })
                .subject(userId).claim("role", role).claim("merchant_id", merchantId).claim("email", "x@y.com").claim("name", "X")
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(ttl)))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
    }

    public static String merchant(String userId, String merchantId) {
        return token(SECRET, userId, "MERCHANT", merchantId, Instant.now(), Duration.ofHours(8));
    }

    public static String admin(String userId) {
        return token(SECRET, userId, "ADMIN", null, Instant.now(), Duration.ofHours(8));
    }
}

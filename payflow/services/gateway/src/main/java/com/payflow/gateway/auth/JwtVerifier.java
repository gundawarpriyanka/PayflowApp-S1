package com.payflow.gateway.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.AbstractDeserializer;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;
import java.util.Map;
import java.util.Optional;

/** Verifies portal JWTs issued by merchant-service (HS256, shared PAYFLOW_JWT_SECRET). */
public class JwtVerifier {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final SecretKey key;
    private final Clock clock;

    public JwtVerifier(String secret, Clock clock) {
        if (secret == null || secret.length() < 32) throw new IllegalStateException("PAYFLOW_JWT_SECRET must be configured (>= 32 chars)");
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.clock = clock;
    }

    /** @return the principal, or empty if the token is invalid/expired/tampered or lacks required claims */
    public Optional<Principal> verify(String token, boolean fromCookie) {
        if (token == null || token.isBlank() || token.length() > 4096) return Optional.empty();
        try {
            Claims c = Jwts.parser()
                    .json(new AbstractDeserializer<Map<String, ?>>() {
                        @Override @SuppressWarnings("unchecked")
                        protected Map<String, ?> doDeserialize(Reader reader) throws Exception { return JSON.readValue(reader, Map.class); }
                    })
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (c.getExpiration() == null || c.getSubject() == null) return Optional.empty();
            String role = c.get("role", String.class);
            String merchantId = c.get("merchant_id", String.class);
            if ("MERCHANT".equals(role) && merchantId != null) return Optional.of(Principal.jwt(c.getSubject(), role, merchantId, fromCookie));
            if ("ADMIN".equals(role)) return Optional.of(Principal.jwt(c.getSubject(), role, null, fromCookie));
            return Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}

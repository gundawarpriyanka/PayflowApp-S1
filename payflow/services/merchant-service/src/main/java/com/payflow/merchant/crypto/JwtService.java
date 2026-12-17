package com.payflow.merchant.crypto;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.AbstractDeserializer;
import io.jsonwebtoken.io.AbstractSerializer;
import io.jsonwebtoken.security.Keys;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

/** Issues and parses the portal JWT (HS256). Claims: sub, role, merchant_id, email, name, iat, exp. */
public class JwtService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final SecretKey key;
    private final Duration ttl;
    private final Clock clock;

    public JwtService(String secret, Duration ttl, Clock clock) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("PAYFLOW_JWT_SECRET must be configured (>= 32 chars)");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttl = ttl;
        this.clock = clock;
    }

    public Duration ttl() { return ttl; }

    public record PortalClaims(String userId, String role, String merchantId, String email, String name, Instant expiresAt) {}

    public String issue(UUID userId, String role, String merchantId, String email, String name) {
        Instant now = clock.instant();
        return Jwts.builder()
                .json(new AbstractSerializer<Map<String, ?>>() {
                    @Override protected void doSerialize(Map<String, ?> m, OutputStream out) throws Exception {
                        out.write(JSON.writeValueAsBytes(m));
                    }
                })
                .subject(userId.toString())
                .claim("role", role)
                .claim("merchant_id", merchantId)
                .claim("email", email)
                .claim("name", name)
                .issuer("payflow")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** @throws JwtException if the token is invalid, tampered or expired */
    public PortalClaims parse(String token) {
        Claims c = Jwts.parser()
                .json(new AbstractDeserializer<Map<String, ?>>() {
                    @Override @SuppressWarnings("unchecked")
                    protected Map<String, ?> doDeserialize(Reader reader) throws Exception {
                        return JSON.readValue(reader, Map.class);
                    }
                })
                .verifyWith(key)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return new PortalClaims(c.getSubject(), c.get("role", String.class), c.get("merchant_id", String.class),
                c.get("email", String.class), c.get("name", String.class), c.getExpiration().toInstant());
    }
}

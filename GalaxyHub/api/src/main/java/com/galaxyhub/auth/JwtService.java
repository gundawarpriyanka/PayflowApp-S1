package com.galaxyhub.auth;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.galaxyhub.config.GalaxyHubProperties;

/** HS256 customer session tokens. */
@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ISSUER = "galaxyhub";

    private final SecretKey key;
    private final Duration ttl;

    public JwtService(GalaxyHubProperties props) {
        String secret = props.jwt() == null ? null : props.jwt().secret();
        byte[] bytes;
        if (secret == null || secret.isBlank()) {
            bytes = new byte[48];
            new SecureRandom().nextBytes(bytes);
            log.warn("GALAXYHUB_JWT_SECRET is not set - using a random in-memory key (sessions end on restart). Run scripts\\init-env.ps1.");
        } else {
            bytes = secret.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                throw new IllegalStateException("GALAXYHUB_JWT_SECRET must be at least 32 characters");
            }
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.ttl = props.jwt() == null || props.jwt().ttl() == null ? Duration.ofDays(7) : props.jwt().ttl();
    }

    public Duration ttl() { return ttl; }

    public String issue(UUID customerId, String customerRef, String email) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(customerId.toString())
                .claim("ref", customerRef)
                .claim("email", email)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** Returns the customer id if the token is valid and unexpired. */
    public Optional<UUID> verify(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        try {
            Claims c = Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build()
                    .parseSignedClaims(token).getPayload();
            return Optional.of(UUID.fromString(c.getSubject()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}

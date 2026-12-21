package com.payflow.merchant.crypto;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class CryptoUnitTest {

    private static final String PEPPER = "unit-test-pepper-0123456789abcdef";
    private static final String JWT_SECRET = "unit-test-jwt-secret-0123456789abcdefghijkl";
    private static final String DATA_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void keyFormatsMatchContract() {
        String sk = KeyFormats.newSecretKey();
        String pk = KeyFormats.newPublishableKey();
        String wh = KeyFormats.newWebhookSecret();
        assertThat(sk).matches("sk_test_[0-9A-Za-z]{32}");
        assertThat(pk).matches("pk_test_[0-9A-Za-z]{24}");
        assertThat(wh).matches("whsec_[0-9A-Za-z]{32}");
        assertThat(KeyFormats.looksLikeSecretKey(sk)).isTrue();
        assertThat(KeyFormats.looksLikeSecretKey(pk)).isFalse();
        assertThat(KeyFormats.looksLikeSecretKey("sk_test_short")).isFalse();
        assertThat(KeyFormats.looksLikePublishableKey(pk)).isTrue();
        assertThat(KeyFormats.lookupPrefix(sk)).hasSize(12).startsWith("sk_test_");
        assertThat(KeyFormats.maskedSecret(KeyFormats.last4(sk))).isEqualTo("sk_test_••••" + sk.substring(36));
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) assertThat(seen.add(KeyFormats.newSecretKey())).isTrue();
    }

    @Test
    void hmacHashingIsDeterministicPepperedAndVerifies() {
        ApiKeyHasher h = new ApiKeyHasher(PEPPER);
        String sk = KeyFormats.newSecretKey();
        String hash = h.hash(sk);
        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}").isEqualTo(h.hash(sk)).doesNotContain(sk);
        assertThat(new ApiKeyHasher(PEPPER + "x").hash(sk)).isNotEqualTo(hash);
        assertThat(h.matches(sk, hash)).isTrue();
        assertThat(h.matches(sk + "x", hash)).isFalse();
        assertThat(h.matches(null, hash)).isFalse();
        assertThatThrownBy(() -> new ApiKeyHasher("short")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aesGcmRoundTripAndTamperDetection() {
        SecretCipher c = new SecretCipher(DATA_KEY);
        String secret = KeyFormats.newWebhookSecret();
        String ct1 = c.encrypt(secret);
        String ct2 = c.encrypt(secret);
        assertThat(ct1).startsWith("v1:").doesNotContain(secret).isNotEqualTo(ct2); // random IV
        assertThat(c.decrypt(ct1)).isEqualTo(secret);
        assertThat(c.decrypt(ct2)).isEqualTo(secret);

        byte[] raw = Base64.getDecoder().decode(ct1.substring(3));
        raw[raw.length - 1] ^= 1;
        String tampered = "v1:" + Base64.getEncoder().encodeToString(raw);
        assertThatThrownBy(() -> c.decrypt(tampered)).isInstanceOf(IllegalStateException.class);

        byte[] other = new byte[32];
        other[0] = 1;
        SecretCipher wrongKey = new SecretCipher(Base64.getEncoder().encodeToString(other));
        assertThatThrownBy(() -> wrongKey.decrypt(ct1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16]))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void jwtIssueAndParse() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
        JwtService jwt = new JwtService(JWT_SECRET, Duration.ofHours(8), clock);
        UUID uid = UUID.randomUUID();
        String token = jwt.issue(uid, "MERCHANT", "MER-ABCD1234", "a@b.com", "Asha");
        assertThat(token.split("\\.")).hasSize(3);
        JwtService.PortalClaims c = jwt.parse(token);
        assertThat(c.userId()).isEqualTo(uid.toString());
        assertThat(c.role()).isEqualTo("MERCHANT");
        assertThat(c.merchantId()).isEqualTo("MER-ABCD1234");
        assertThat(c.email()).isEqualTo("a@b.com");
        assertThat(c.expiresAt()).isEqualTo(Instant.parse("2026-12-14T18:00:00Z"));

        String admin = jwt.issue(uid, "ADMIN", null, "admin@x.com", "Admin");
        assertThat(jwt.parse(admin).merchantId()).isNull();

        // expired
        JwtService later = new JwtService(JWT_SECRET, Duration.ofHours(8), Clock.offset(clock, Duration.ofHours(9)));
        assertThatThrownBy(() -> later.parse(token)).isInstanceOf(JwtException.class);
        // wrong secret
        JwtService other = new JwtService(JWT_SECRET + "-other", Duration.ofHours(8), clock);
        assertThatThrownBy(() -> other.parse(token)).isInstanceOf(JwtException.class);
        // tampered payload
        String[] parts = token.split("\\.");
        String forged = parts[0] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"sub\":\"x\",\"role\":\"ADMIN\",\"exp\":9999999999}".getBytes()) + "." + parts[2];
        assertThatThrownBy(() -> jwt.parse(forged)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> new JwtService("too-short", Duration.ofHours(1), clock)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void origins() {
        assertThat(Origins.originOf("https://Shop.Example.com/path?q=1")).isEqualTo("https://shop.example.com");
        assertThat(Origins.originOf("http://localhost:3000/orders/1")).isEqualTo("http://localhost:3000");
        assertThat(Origins.originOf("https://x.com:443/")).isEqualTo("https://x.com");
        assertThat(Origins.originOf("javascript:alert(1)")).isNull();
        assertThat(Origins.originOf("https://user:pw@evil.com")).isNull();
        assertThat(Origins.normaliseOrigin("http://localhost:3000")).isEqualTo("http://localhost:3000");
        assertThat(Origins.normaliseOrigin("http://localhost:3000/x")).isNull();
    }
}

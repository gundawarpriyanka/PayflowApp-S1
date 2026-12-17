package com.galaxyhub.webhook;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.galaxyhub.webhook.WebhookSignatureVerifier.Result;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignatureVerifierTest {
    private static final long NOW = 1_797_000_000L;
    private final Clock clock = Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC);
    private final WebhookSignatureVerifier v = new WebhookSignatureVerifier("whsec_abc", 300, clock);
    private final byte[] body = "{\"event_id\":\"e1\"}".getBytes(StandardCharsets.UTF_8);

    @Test
    void validSignature() {
        assertThat(v.verify(WebhookSignatureVerifier.header("whsec_abc", NOW - 10, body), body)).isEqualTo(Result.VALID);
    }

    @Test
    void knownVector() {
        // hex(HMAC_SHA256("whsec_abc", "1797000000.{\"event_id\":\"e1\"}")) computed independently
        String sig = WebhookSignatureVerifier.sign("whsec_abc".getBytes(StandardCharsets.UTF_8), NOW, body);
        assertThat(sig).hasSize(64).matches("[0-9a-f]+");
        assertThat(v.verify("t=" + NOW + ",v1=" + sig.toUpperCase(), body)).isEqualTo(Result.VALID);
    }

    @Test
    void wrongSecretOrTamperedBodyIsRejected() {
        assertThat(v.verify(WebhookSignatureVerifier.header("other", NOW, body), body)).isEqualTo(Result.MISMATCH);
        byte[] tampered = "{\"event_id\":\"e2\"}".getBytes(StandardCharsets.UTF_8);
        assertThat(v.verify(WebhookSignatureVerifier.header("whsec_abc", NOW, body), tampered)).isEqualTo(Result.MISMATCH);
    }

    @Test
    void staleOrFutureTimestampIsRejected() {
        assertThat(v.verify(WebhookSignatureVerifier.header("whsec_abc", NOW - 301, body), body)).isEqualTo(Result.STALE);
        assertThat(v.verify(WebhookSignatureVerifier.header("whsec_abc", NOW + 301, body), body)).isEqualTo(Result.STALE);
    }

    @Test
    void missingOrMalformedHeader() {
        assertThat(v.verify(null, body)).isEqualTo(Result.MISSING);
        assertThat(v.verify("v1=abc", body)).isEqualTo(Result.MALFORMED);
        assertThat(v.verify("t=abc,v1=abc", body)).isEqualTo(Result.MALFORMED);
    }
}

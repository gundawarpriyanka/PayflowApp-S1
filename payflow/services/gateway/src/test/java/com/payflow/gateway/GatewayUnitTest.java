package com.payflow.gateway;

import com.payflow.gateway.auth.AccessPolicy;
import com.payflow.gateway.auth.AccessPolicy.Decision;
import com.payflow.gateway.auth.ApiKeyVerifier;
import com.payflow.gateway.auth.JwtVerifier;
import com.payflow.gateway.auth.Principal;
import com.payflow.gateway.proxy.ProxyService;
import com.payflow.gateway.ratelimit.TokenBucketRateLimiter;
import com.payflow.gateway.routing.AuthRule;
import com.payflow.gateway.routing.Downstream;
import com.payflow.gateway.routing.RouteTable;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.*;

class GatewayUnitTest {

    private static RouteTable.Route r(String method, String path) { return RouteTable.resolve(method, path).orElse(null); }

    @Test
    void routeTableMatchesContract() {
        assertThat(r("POST", "/api/v1/auth/login")).isEqualTo(new RouteTable.Route(Downstream.MERCHANT, AuthRule.PUBLIC));
        assertThat(r("GET", "/api/v1/auth/dev-mailbox")).isEqualTo(new RouteTable.Route(Downstream.MERCHANT, AuthRule.PUBLIC));
        assertThat(r("GET", "/api/v1/auth/me").rule()).isEqualTo(AuthRule.SESSION);
        assertThat(r("POST", "/api/v1/auth/logout").rule()).isEqualTo(AuthRule.SESSION);
        assertThat(r("GET", "/api/v1/merchants/me")).isEqualTo(new RouteTable.Route(Downstream.MERCHANT, AuthRule.MERCHANT));
        assertThat(r("POST", "/api/v1/api-keys/abc/revoke").rule()).isEqualTo(AuthRule.MERCHANT);
        assertThat(r("DELETE", "/api/v1/webhook-endpoints/1").target()).isEqualTo(Downstream.MERCHANT);
        assertThat(r("POST", "/api/v1/payments")).isEqualTo(new RouteTable.Route(Downstream.PAYMENT, AuthRule.KEY));
        assertThat(r("GET", "/api/v1/payments").rule()).isEqualTo(AuthRule.MERCHANT);
        assertThat(r("GET", "/api/v1/payments/PAY-1").rule()).isEqualTo(AuthRule.KEY_OR_MERCHANT);
        assertThat(r("POST", "/api/v1/payments/PAY-1/cancel").rule()).isEqualTo(AuthRule.KEY_OR_MERCHANT);
        assertThat(r("GET", "/api/v1/payments/PAY-1/history").rule()).isEqualTo(AuthRule.MERCHANT);
        assertThat(r("GET", "/api/v1/transactions/TXN-1")).isEqualTo(new RouteTable.Route(Downstream.PAYMENT, AuthRule.MERCHANT));
        assertThat(r("POST", "/api/v1/checkout/sessions/cs_test_x/confirm")).isEqualTo(new RouteTable.Route(Downstream.PAYMENT, AuthRule.PUBLIC));
        assertThat(r("GET", "/api/v1/balance")).isEqualTo(new RouteTable.Route(Downstream.LEDGER, AuthRule.MERCHANT));
        assertThat(r("POST", "/api/v1/payouts").target()).isEqualTo(Downstream.LEDGER);
        assertThat(r("GET", "/api/v1/ledger/entries").target()).isEqualTo(Downstream.LEDGER);
        assertThat(r("GET", "/api/v1/analytics/export.csv")).isEqualTo(new RouteTable.Route(Downstream.ANALYTICS, AuthRule.MERCHANT));
        assertThat(r("GET", "/api/v1/admin/merchants/stats")).isEqualTo(new RouteTable.Route(Downstream.MERCHANT, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/audit-logs")).isEqualTo(new RouteTable.Route(Downstream.MERCHANT, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/users")).isEqualTo(new RouteTable.Route(Downstream.MERCHANT, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/payments/outbox")).isEqualTo(new RouteTable.Route(Downstream.PAYMENT, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/transactions")).isEqualTo(new RouteTable.Route(Downstream.PAYMENT, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/ledger/summary")).isEqualTo(new RouteTable.Route(Downstream.LEDGER, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/fraud/stats")).isEqualTo(new RouteTable.Route(Downstream.FRAUD, AuthRule.ADMIN));
        assertThat(r("GET", "/api/v1/admin/analytics/summary")).isEqualTo(new RouteTable.Route(Downstream.ANALYTICS, AuthRule.ADMIN));

        // not routed
        assertThat(r("GET", "/api/v1/unknown")).isNull();
        assertThat(r("GET", "/api/v1/admin/other")).isNull();
        assertThat(r("POST", "/internal/v1/api-keys/verify")).isNull();
        assertThat(r("GET", "/api/v1/merchantsX")).isNull();          // prefix must end at a segment boundary
        assertThat(r("GET", "/api/v1/balance-sheet")).isNull();
        // traversal / ambiguous encodings
        assertThat(r("GET", "/api/v1/checkout/../admin/merchants")).isNull();
        assertThat(r("GET", "/api/v1/checkout/%2e%2e/admin/merchants")).isNull();
        assertThat(r("GET", "/api/v1/checkout/x%2Fy")).isNull();
        assertThat(r("GET", "/api/v1/checkout//x")).isNull();
        assertThat(r("GET", "/api/v1/checkout/x;jsessionid=1")).isNull();
    }

    @Test
    void accessPolicyDecisions() {
        Principal anon = Principal.ANONYMOUS;
        Principal merchant = Principal.jwt("u1", "MERCHANT", "MER-1", false);
        Principal admin = Principal.jwt("u2", "ADMIN", null, false);
        Principal key = Principal.apiKey("k1", "MER-1");

        for (Principal p : new Principal[]{anon, merchant, admin, key}) assertThat(AccessPolicy.decide(AuthRule.PUBLIC, p)).isEqualTo(Decision.ALLOW);

        assertThat(AccessPolicy.decide(AuthRule.SESSION, merchant)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.SESSION, admin)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.SESSION, key)).isEqualTo(Decision.FORBIDDEN);
        assertThat(AccessPolicy.decide(AuthRule.SESSION, anon)).isEqualTo(Decision.UNAUTHORIZED);

        assertThat(AccessPolicy.decide(AuthRule.MERCHANT, merchant)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.MERCHANT, admin)).isEqualTo(Decision.FORBIDDEN);
        assertThat(AccessPolicy.decide(AuthRule.MERCHANT, key)).isEqualTo(Decision.FORBIDDEN);
        assertThat(AccessPolicy.decide(AuthRule.MERCHANT, anon)).isEqualTo(Decision.UNAUTHORIZED);

        assertThat(AccessPolicy.decide(AuthRule.KEY_OR_MERCHANT, key)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.KEY_OR_MERCHANT, merchant)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.KEY_OR_MERCHANT, admin)).isEqualTo(Decision.FORBIDDEN);

        assertThat(AccessPolicy.decide(AuthRule.KEY, key)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.KEY, merchant)).isEqualTo(Decision.FORBIDDEN);
        assertThat(AccessPolicy.decide(AuthRule.KEY, anon)).isEqualTo(Decision.UNAUTHORIZED);

        assertThat(AccessPolicy.decide(AuthRule.ADMIN, admin)).isEqualTo(Decision.ALLOW);
        assertThat(AccessPolicy.decide(AuthRule.ADMIN, merchant)).isEqualTo(Decision.FORBIDDEN);
        assertThat(AccessPolicy.decide(AuthRule.ADMIN, key)).isEqualTo(Decision.FORBIDDEN);
        assertThat(AccessPolicy.decide(AuthRule.ADMIN, anon)).isEqualTo(Decision.UNAUTHORIZED);

        // a MERCHANT jwt without merchant_id is not a merchant
        assertThat(AccessPolicy.decide(AuthRule.MERCHANT, Principal.jwt("u", "MERCHANT", null, false))).isEqualTo(Decision.FORBIDDEN);
    }

    @Test
    void csrfRuleOnlyForCookieStateChanges() {
        Principal cookie = Principal.jwt("u", "MERCHANT", "MER-1", true);
        Principal bearer = Principal.jwt("u", "MERCHANT", "MER-1", false);
        assertThat(AccessPolicy.csrfViolation("POST", cookie, null)).isTrue();
        assertThat(AccessPolicy.csrfViolation("DELETE", cookie, "XMLHttpRequest")).isTrue();
        assertThat(AccessPolicy.csrfViolation("PATCH", cookie, "payflow-web")).isFalse();
        assertThat(AccessPolicy.csrfViolation("GET", cookie, null)).isFalse();
        assertThat(AccessPolicy.csrfViolation("POST", bearer, null)).isFalse();
        assertThat(AccessPolicy.csrfViolation("POST", Principal.apiKey("k", "MER-1"), null)).isFalse();
    }

    @Test
    void headerStripping() {
        assertThat(ProxyService.isStrippedIncoming("X-PF-Role")).isTrue();
        assertThat(ProxyService.isStrippedIncoming("x-pf-merchant-id")).isTrue();
        assertThat(ProxyService.isStrippedIncoming("X-Internal-Token")).isTrue();
        assertThat(ProxyService.isStrippedIncoming("Authorization")).isTrue();
        assertThat(ProxyService.isStrippedIncoming("Cookie")).isTrue();
        assertThat(ProxyService.isStrippedIncoming("Content-Type")).isFalse();
        assertThat(ProxyService.isStrippedIncoming("Idempotency-Key")).isFalse();
    }

    @Test
    void tokenBucketLimitsAndRefills() {
        AtomicLong now = new AtomicLong(0);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(10, now::get);
        for (int i = 0; i < 10; i++) assertThat(limiter.tryAcquire("ip:1").allowed()).isTrue();
        TokenBucketRateLimiter.Result denied = limiter.tryAcquire("ip:1");
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterSeconds()).isBetween(1L, 6L);
        assertThat(limiter.tryAcquire("ip:2").allowed()).isTrue();          // independent buckets

        now.addAndGet(6_000_000_000L);                                        // 6 s -> 1 token (10/min)
        assertThat(limiter.tryAcquire("ip:1").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:1").allowed()).isFalse();
        now.addAndGet(600_000_000_000L);                                      // long idle: capped at capacity
        for (int i = 0; i < 10; i++) assertThat(limiter.tryAcquire("ip:1").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:1").allowed()).isFalse();
    }

    @Test
    void jwtVerification() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
        JwtVerifier v = new JwtVerifier(TestJwts.SECRET, clock);
        String t = TestJwts.token(TestJwts.SECRET, "u1", "MERCHANT", "MER-1", clock.instant(), Duration.ofHours(8));
        Principal p = v.verify(t, true).orElseThrow();
        assertThat(p.isMerchantJwt()).isTrue();
        assertThat(p.fromCookie()).isTrue();
        assertThat(p.merchantId()).isEqualTo("MER-1");
        assertThat(v.verify(TestJwts.token(TestJwts.SECRET, "a", "ADMIN", null, clock.instant(), Duration.ofHours(1)), false).orElseThrow().isAdminJwt()).isTrue();
        assertThat(v.verify(TestJwts.token(TestJwts.SECRET, "u1", "MERCHANT", "MER-1", clock.instant().minus(Duration.ofHours(9)), Duration.ofHours(8)), false)).isEmpty();
        assertThat(v.verify(TestJwts.token(TestJwts.SECRET + "x", "u1", "ADMIN", null, clock.instant(), Duration.ofHours(8)), false)).isEmpty();
        assertThat(v.verify(TestJwts.token(TestJwts.SECRET, "u1", "ROOT", null, clock.instant(), Duration.ofHours(8)), false)).isEmpty();
        assertThat(v.verify("not.a.jwt", false)).isEmpty();
        assertThat(v.verify("sk_test_abc", false)).isEmpty();
    }

    @Test
    void apiKeyVerifierCachesPositiveResultsBySha256() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/api-keys/verify", ex -> {
            calls.incrementAndGet();
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean tokenOk = "tok".equals(ex.getRequestHeaders().getFirst("X-Internal-Token"));
            String resp = tokenOk && body.contains("sk_test_good")
                    ? "{\"valid\":true,\"key_id\":\"k1\",\"merchant_id\":\"MER-1\",\"merchant_status\":\"ACTIVE\",\"key_type\":\"SECRET\"}"
                    : "{\"valid\":false}";
            byte[] b = resp.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        try {
            AtomicLong now = new AtomicLong(0);
            ApiKeyVerifier v = new ApiKeyVerifier(HttpClient.newHttpClient(), "http://127.0.0.1:" + server.getAddress().getPort(),
                    "tok", Duration.ofSeconds(30), Duration.ofSeconds(2), now::get);
            assertThat(v.verify("sk_test_good", null).merchantId()).isEqualTo("MER-1");
            assertThat(v.verify("sk_test_good", null).valid()).isTrue();
            assertThat(calls.get()).isEqualTo(1);                       // cached
            assertThat(v.verify("sk_test_bad", null).valid()).isFalse();
            assertThat(v.verify("sk_test_bad", null).valid()).isFalse();
            assertThat(calls.get()).isEqualTo(3);                       // negatives not cached
            now.addAndGet(Duration.ofSeconds(31).toNanos());
            v.verify("sk_test_good", null);
            assertThat(calls.get()).isEqualTo(4);                       // expired after 30 s
        } finally {
            server.stop(0);
        }
        ApiKeyVerifier down = new ApiKeyVerifier(HttpClient.newHttpClient(), "http://127.0.0.1:1", "tok",
                Duration.ofSeconds(30), Duration.ofSeconds(2), System::nanoTime);
        assertThatThrownBy(() -> down.verify("sk_test_good", null)).isInstanceOf(ApiKeyVerifier.VerifierUnavailableException.class);
    }
}

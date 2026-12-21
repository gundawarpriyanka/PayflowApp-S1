package com.payflow.gateway;

import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Gateway end-to-end against an in-process stub downstream (no real services needed). */
@SpringBootTest(properties = {
        "PAYFLOW_INTERNAL_TOKEN=" + GatewayIntegrationTest.INTERNAL,
        "PAYFLOW_JWT_SECRET=" + TestJwts.SECRET,
        "GATEWAY_AUTH_RATE_LIMIT_PER_MINUTE=3",
        "GATEWAY_RATE_LIMIT_PER_MINUTE=1000",
        "GATEWAY_CORS_ORIGINS=http://localhost:3100"
})
@AutoConfigureMockMvc
class GatewayIntegrationTest {

    static final String INTERNAL = "gw-test-internal-token-123456";
    static HttpServer stub;
    static int deadPort;
    static final AtomicReference<Recorded> last = new AtomicReference<>();

    record Recorded(String method, String uri, Map<String, String> headers, String body) {}

    @Autowired MockMvc mvc;

    @BeforeAll
    static void startStub() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) { deadPort = s.getLocalPort(); }
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", ex -> {
            Map<String, String> h = new ConcurrentHashMap<>();
            ex.getRequestHeaders().forEach((k, v) -> h.put(k.toLowerCase(), String.join(",", v)));
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String path = ex.getRequestURI().getRawPath();
            String status = "200";
            String ct = "application/json";
            String resp;
            if (path.equals("/internal/v1/api-keys/verify")) {
                if (body.contains("sk_test_good")) resp = "{\"valid\":true,\"key_id\":\"k1\",\"merchant_id\":\"MER-KEY00001\",\"merchant_status\":\"ACTIVE\",\"key_type\":\"SECRET\"}";
                else if (body.contains("sk_test_susp")) resp = "{\"valid\":true,\"key_id\":\"k2\",\"merchant_id\":\"MER-SUSP0001\",\"merchant_status\":\"SUSPENDED\",\"key_type\":\"SECRET\"}";
                else resp = "{\"valid\":false}";
            } else {
                last.set(new Recorded(ex.getRequestMethod(), ex.getRequestURI().toString(), h, body));
                if (path.equals("/api/v1/auth/login")) {
                    ex.getResponseHeaders().add("Set-Cookie", "pf_session=abc; Path=/; HttpOnly; SameSite=Lax");
                    resp = "{\"access_token\":\"abc\"}";
                } else if (path.endsWith("export.csv")) {
                    ct = "text/csv; charset=UTF-8";
                    ex.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"payments.csv\"");
                    resp = "payment_id,amount_inr\nPAY-1,10.00\n";
                } else if (path.equals("/api/v1/payments")) {
                    status = "201";
                    resp = "{\"payment_id\":\"PAY-1\"}";
                } else {
                    resp = "{\"ok\":true}";
                }
            }
            byte[] b = resp.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", ct);
            ex.sendResponseHeaders(Integer.parseInt(status), b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        stub.start();
    }

    @AfterAll
    static void stopStub() { stub.stop(0); }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        String url = "http://127.0.0.1:" + stub.getAddress().getPort();
        r.add("MERCHANT_SERVICE_URL", () -> url);
        r.add("PAYMENT_SERVICE_URL", () -> url);
        r.add("ANALYTICS_SERVICE_URL", () -> url);
        r.add("FRAUD_SERVICE_URL", () -> url);
        r.add("LEDGER_SERVICE_URL", () -> "http://127.0.0.1:" + deadPort);
    }

    @BeforeEach
    void reset() { last.set(null); }

    @Test
    void stripsSpoofedHeadersAndForwardsIdentity() throws Exception {
        mvc.perform(get("/api/v1/merchants/me").queryParam("expand", "x y")
                        .header("Authorization", "Bearer " + TestJwts.merchant("user-1", "MER-AAAA1111"))
                        .header("X-PF-Role", "ADMIN").header("X-PF-Merchant-Id", "MER-EVIL0000")
                        .header("X-Internal-Token", "spoofed").header("X-Request-Id", "req-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "req-123"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Cache-Control", "no-store"));
        Recorded r = last.get();
        assertThat(r.uri()).isEqualTo("/api/v1/merchants/me?expand=x%20y");
        assertThat(r.headers()).containsEntry("x-pf-role", "MERCHANT").containsEntry("x-pf-merchant-id", "MER-AAAA1111")
                .containsEntry("x-pf-user-id", "user-1").containsEntry("x-pf-auth-type", "JWT")
                .containsEntry("x-internal-token", INTERNAL).containsEntry("x-request-id", "req-123")
                .doesNotContainKey("authorization").doesNotContainKey("cookie");
    }

    @Test
    void publicRoutesForwardAnonymouslyAndRelaySetCookie() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@b.com\",\"password\":\"x\"}")
                        .header("X-PF-User-Id", "spoof"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("pf_session=abc")))
                .andExpect(jsonPath("$.access_token").value("abc"));
        Recorded r = last.get();
        assertThat(r.headers()).containsEntry("x-pf-auth-type", "NONE").doesNotContainKey("x-pf-user-id");
        assertThat(r.body()).isEqualTo("{\"email\":\"a@b.com\",\"password\":\"x\"}");
        assertThat(r.headers().get("content-type")).startsWith("application/json");
    }

    @Test
    void roleChecks() throws Exception {
        mvc.perform(get("/api/v1/merchants/me")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("unauthorized"));
        mvc.perform(get("/api/v1/admin/merchants").header("Authorization", "Bearer " + TestJwts.merchant("u", "MER-1")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("forbidden"));
        mvc.perform(get("/api/v1/admin/merchants").header("Authorization", "Bearer " + TestJwts.admin("adm")))
                .andExpect(status().isOk());
        assertThat(last.get().headers()).containsEntry("x-pf-role", "ADMIN").doesNotContainKey("x-pf-merchant-id");
        mvc.perform(get("/api/v1/merchants/me").header("Authorization", "Bearer " + TestJwts.admin("adm")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/merchants/me").header("Authorization", "Bearer garbage")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + TestJwts.admin("adm"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/nope")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("not_found"));
        mvc.perform(get("/internal/v1/merchants/MER-1")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/payments").header("Authorization", "Bearer " + TestJwts.merchant("u", "MER-1"))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
    }

    @Test
    void apiKeyAuthentication() throws Exception {
        mvc.perform(post("/api/v1/payments").header("Authorization", "Bearer sk_test_good").header("Idempotency-Key", "o-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":100}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.payment_id").value("PAY-1"));
        Recorded r = last.get();
        assertThat(r.headers()).containsEntry("x-pf-auth-type", "API_KEY").containsEntry("x-pf-merchant-id", "MER-KEY00001")
                .containsEntry("x-pf-role", "MERCHANT").containsEntry("idempotency-key", "o-1").doesNotContainKey("authorization");
        assertThat(r.body()).isEqualTo("{\"amount\":100}");

        mvc.perform(get("/api/v1/payments/PAY-1").header("Authorization", "Bearer sk_test_wrong")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/payments/PAY-1").header("Authorization", "Bearer sk_test_susp"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("merchant_not_active"));
        mvc.perform(get("/api/v1/payments/PAY-1").header("Authorization", "Bearer pk_test_abc")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/api-keys").header("Authorization", "Bearer sk_test_good")).andExpect(status().isForbidden());
    }

    @Test
    void csrfForCookieAuth() throws Exception {
        Cookie session = new Cookie("pf_session", TestJwts.merchant("u-c", "MER-CCCC0001"));
        mvc.perform(post("/api/v1/api-keys").cookie(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value(containsString("CSRF")));
        mvc.perform(post("/api/v1/api-keys").cookie(session).header("X-Requested-With", "payflow-web")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/api-keys").cookie(session)).andExpect(status().isOk());
        assertThat(last.get().headers()).containsEntry("x-pf-user-id", "u-c");
        // bearer requests are exempt
        mvc.perform(post("/api/v1/api-keys").header("Authorization", "Bearer " + session.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
    }

    @Test
    void downstreamDownGives503() throws Exception {
        mvc.perform(get("/api/v1/balance").header("Authorization", "Bearer " + TestJwts.merchant("u", "MER-1")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("service_unavailable"));
    }

    @Test
    void csvPassThrough() throws Exception {
        mvc.perform(get("/api/v1/analytics/export.csv").queryParam("from", "2026-12-01")
                        .header("Authorization", "Bearer " + TestJwts.merchant("u", "MER-1")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"payments.csv\""))
                .andExpect(content().string("payment_id,amount_inr\nPAY-1,10.00\n"));
    }

    @Test
    void corsForWebOrigin() throws Exception {
        mvc.perform(options("/api/v1/payments").header("Origin", "http://localhost:3100")
                        .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "content-type, x-requested-with"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3100"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string("Access-Control-Allow-Headers", "content-type, x-requested-with"));
        mvc.perform(options("/api/v1/payments").header("Origin", "http://evil.example").header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        mvc.perform(get("/api/v1/checkout/sessions/cs_test_1").header("Origin", "http://localhost:3100"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3100"));
        mvc.perform(get("/api/v1/checkout/sessions/cs_test_1").header("Origin", "http://evil.example"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void loginRateLimitedPerIp() throws Exception {
        // limit configured to 3/min for this test context; the other login test may already have used one token
        int ok = 0, limited = 0;
        for (int i = 0; i < 5; i++) {
            int s = mvc.perform(post("/api/v1/auth/register").with(req -> { req.setRemoteAddr("10.9.9.9"); return req; })
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
            if (s == 429) limited++; else ok++;
        }
        assertThat(ok).isEqualTo(3);
        assertThat(limited).isEqualTo(2);
        mvc.perform(post("/api/v1/auth/register").with(req -> { req.setRemoteAddr("10.9.9.9"); return req; })
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("rate_limited"))
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void actuatorHealthIsOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}

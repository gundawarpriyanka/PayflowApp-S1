package com.payflow.merchant;

import com.payflow.merchant.service.AdminBootstrap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack tests against the payflow_test database (schema merchant, role pf_merchant).
 * All secrets are test-only values set here; nothing is read from the repo .env.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/payflow_test",
        "spring.datasource.username=pf_merchant",
        "spring.datasource.password=pf_merchant_dev",
        "PAYFLOW_INTERNAL_TOKEN=" + MerchantServiceIntegrationTest.INTERNAL,
        "PAYFLOW_JWT_SECRET=test-jwt-secret-0123456789-0123456789-abcdef",
        "PAYFLOW_API_KEY_PEPPER=test-pepper-0123456789abcdef",
        "PAYFLOW_DATA_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "PAYFLOW_DEV_MODE=true",
        "PAYFLOW_WEB_BASE_URL=http://localhost:3100",
        "PAYFLOW_BCRYPT_STRENGTH=4",
        "ADMIN_BOOTSTRAP_EMAIL=admin@test.local",
        "ADMIN_BOOTSTRAP_PASSWORD=AdminTest123"
})
@AutoConfigureMockMvc
class MerchantServiceIntegrationTest {

    static final String INTERNAL = "test-internal-token-0123456789";
    static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired AdminBootstrap bootstrap;

    @BeforeEach
    void clean() {
        jdbc.sql("TRUNCATE audit_log, api_keys, webhook_endpoints, email_verifications, dev_mailbox, users, merchants RESTART IDENTITY CASCADE").update();
        bootstrap.ensureAdmin();
    }

    // ---------------------------------------------------------------- helpers

    private MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", INTERNAL).contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder b, JsonNode user) {
        String role = user.get("role").asString();
        internal(b).header("X-PF-Auth-Type", "JWT").header("X-PF-User-Id", user.get("id").asString()).header("X-PF-Role", role);
        if (!user.get("merchant_id").isNull()) b.header("X-PF-Merchant-Id", user.get("merchant_id").asString());
        return b;
    }

    private JsonNode json(MvcResult r) throws Exception { return JSON.readTree(r.getResponse().getContentAsString()); }

    private String registerBody(String email) {
        return JSON.writeValueAsString(Map.of("business_name", "GalaxyHub", "business_type", "Retail", "owner_name", "Asha Rao",
                "email", email, "mobile", "9876543210", "website", "http://localhost:3000/shop", "country", "IN",
                "default_currency", "INR", "password", "Secret123"));
    }

    private JsonNode register(String email) throws Exception {
        return json(mvc.perform(internal(post("/api/v1/auth/register")).content(registerBody(email)))
                .andExpect(status().isCreated()).andReturn());
    }

    private String tokenFrom(JsonNode reg) {
        return reg.get("dev_verification_url").asString().replaceAll(".*token=", "");
    }

    private JsonNode login(String email, String password) throws Exception {
        return json(mvc.perform(internal(post("/api/v1/auth/login"))
                        .content(JSON.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andReturn());
    }

    private JsonNode activeMerchantUser(String email) throws Exception {
        JsonNode reg = register(email);
        mvc.perform(internal(post("/api/v1/auth/verify-email")).content("{\"token\":\"" + tokenFrom(reg) + "\"}"))
                .andExpect(status().isOk());
        return login(email, "Secret123").get("user");
    }

    // ---------------------------------------------------------------- tests

    @Test
    void rejectsRequestsWithoutInternalToken() throws Exception {
        mvc.perform(get("/api/v1/merchants/me")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("unauthorized"));
        mvc.perform(post("/internal/v1/api-keys/verify").header("X-Internal-Token", "wrong").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void registerVerifyLoginFlow() throws Exception {
        JsonNode reg = register("Owner@Example.com");
        assertThat(reg.get("merchant_id").asString()).matches("MER-[0-9A-Z]{8}");
        assertThat(reg.get("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(reg.get("dev_verification_url").asString()).startsWith("http://localhost:3100/verify-email?token=");

        // dev mailbox has the e-mail
        mvc.perform(internal(get("/api/v1/auth/dev-mailbox").param("email", "owner@example.com")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].to_email").value("owner@example.com"))
                .andExpect(jsonPath("$.data[0].link").value(reg.get("dev_verification_url").asString()));

        // duplicate e-mail (case-insensitive)
        mvc.perform(internal(post("/api/v1/auth/register")).content(registerBody("owner@example.COM")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("conflict"));

        // pending merchant can log in but cannot create keys
        JsonNode pendingUser = login("owner@example.com", "Secret123").get("user");
        mvc.perform(asUser(post("/api/v1/api-keys"), pendingUser).content("{\"type\":\"SECRET\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("merchant_not_active"));

        mvc.perform(internal(post("/api/v1/auth/verify-email")).content("{\"token\":\"" + tokenFrom(reg) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchant_id").value(reg.get("merchant_id").asString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        // token is single-use
        mvc.perform(internal(post("/api/v1/auth/verify-email")).content("{\"token\":\"" + tokenFrom(reg) + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation_error"));

        MvcResult res = mvc.perform(internal(post("/api/v1/auth/login")).content("{\"email\":\"OWNER@example.com\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(28800))
                .andExpect(jsonPath("$.user.role").value("MERCHANT"))
                .andExpect(jsonPath("$.user.merchant_id").value(reg.get("merchant_id").asString()))
                .andReturn();
        String cookie = res.getResponse().getHeader("Set-Cookie");
        assertThat(cookie).startsWith("pf_session=" + json(res).get("access_token").asString())
                .contains("HttpOnly").contains("SameSite=Lax").contains("Path=/").doesNotContain("Secure");
        JsonNode user = json(res).get("user");

        mvc.perform(asUser(get("/api/v1/auth/me"), user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("owner@example.com"))
                .andExpect(jsonPath("$.merchant.status").value("ACTIVE"))
                .andExpect(jsonPath("$.merchant.allowed_redirect_origins[0]").value("http://localhost:3000"));

        // publishable key auto-created on verification
        mvc.perform(asUser(get("/api/v1/api-keys"), user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].type").value("PUBLISHABLE"))
                .andExpect(jsonPath("$.data[0].display").value(org.hamcrest.Matchers.startsWith("pk_test_")));

        mvc.perform(internal(post("/api/v1/auth/logout"))).andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
    }

    @Test
    void registrationValidation() throws Exception {
        String bad = JSON.writeValueAsString(Map.of("business_name", "X", "owner_name", "Y", "email", "not-an-email",
                "mobile", "12", "default_currency", "USD", "password", "short"));
        MvcResult r = mvc.perform(internal(post("/api/v1/auth/register")).content(bad))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("validation_error")).andReturn();
        String detail = json(r).get("detail").asString();
        assertThat(detail).contains("email").contains("mobile").contains("default_currency").contains("password");
        String noDigit = registerBody("x@y.com").replace("Secret123", "OnlyLetters");
        mvc.perform(internal(post("/api/v1/auth/register")).content(noDigit)).andExpect(status().isBadRequest());
    }

    @Test
    void lockoutAfterFiveFailures() throws Exception {
        activeMerchantUser("lock@example.com");
        for (int i = 0; i < 5; i++) {
            mvc.perform(internal(post("/api/v1/auth/login")).content("{\"email\":\"lock@example.com\",\"password\":\"Wrong1234\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(internal(post("/api/v1/auth/login")).content("{\"email\":\"lock@example.com\",\"password\":\"Secret123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("locked")));
        Long failed = jdbc.sql("SELECT count(*) FROM audit_log WHERE action='LOGIN_FAILED'").query(Long.class).single();
        assertThat(failed).isEqualTo(6);
        mvc.perform(internal(post("/api/v1/auth/login")).content("{\"email\":\"nobody@example.com\",\"password\":\"Secret123\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void secretKeyLifecycleAndInternalVerify() throws Exception {
        JsonNode user = activeMerchantUser("keys@example.com");
        JsonNode created = json(mvc.perform(asUser(post("/api/v1/api-keys"), user).content("{\"type\":\"SECRET\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.warning").value("Store this key now. It will not be shown again."))
                .andReturn());
        String secret = created.get("secret").asString();
        assertThat(secret).matches("sk_test_[0-9A-Za-z]{32}");
        assertThat(created.get("display").asString()).isEqualTo("sk_test_••••" + secret.substring(secret.length() - 4));

        // secret never stored or listed in clear
        String listed = mvc.perform(asUser(get("/api/v1/api-keys"), user)).andReturn().getResponse().getContentAsString();
        assertThat(listed).doesNotContain(secret);
        Long clear = jdbc.sql("SELECT count(*) FROM api_keys WHERE secret_hash = ? OR publishable_value = ?").params(secret, secret).query(Long.class).single();
        assertThat(clear).isZero();

        mvc.perform(internal(post("/internal/v1/api-keys/verify")).content("{\"api_key\":\"" + secret + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.key_id").value(created.get("key_id").asString()))
                .andExpect(jsonPath("$.merchant_id").value(user.get("merchant_id").asString()))
                .andExpect(jsonPath("$.merchant_status").value("ACTIVE"))
                .andExpect(jsonPath("$.key_type").value("SECRET"));
        String wrong = secret.substring(0, secret.length() - 1) + (secret.endsWith("A") ? "B" : "A");
        mvc.perform(internal(post("/internal/v1/api-keys/verify")).content("{\"api_key\":\"" + wrong + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.merchant_id").doesNotExist());
        mvc.perform(internal(post("/internal/v1/api-keys/verify")).content("{\"api_key\":\"garbage\"}"))
                .andExpect(jsonPath("$.valid").value(false));

        assertThat(jdbc.sql("SELECT count(*) FROM api_keys WHERE last_used_at IS NOT NULL").query(Long.class).single()).isEqualTo(1);

        mvc.perform(asUser(post("/api/v1/api-keys/" + created.get("key_id").asString() + "/revoke"), user))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.revoked_at").exists());
        mvc.perform(internal(post("/internal/v1/api-keys/verify")).content("{\"api_key\":\"" + secret + "\"}"))
                .andExpect(jsonPath("$.valid").value(false));

        // another merchant cannot revoke someone else's key (404)
        JsonNode other = activeMerchantUser("other@example.com");
        mvc.perform(asUser(post("/api/v1/api-keys/" + created.get("key_id").asString() + "/revoke"), other))
                .andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action IN ('API_KEY_CREATED','API_KEY_REVOKED')").query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void webhookEndpointsAreEncryptedAndExposedInternally() throws Exception {
        JsonNode user = activeMerchantUser("hooks@example.com");
        JsonNode wh = json(mvc.perform(asUser(post("/api/v1/webhook-endpoints"), user)
                        .content("{\"url\":\"http://localhost:8080/api/webhooks/payflow\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE")).andReturn());
        String secret = wh.get("signing_secret").asString();
        assertThat(secret).matches("whsec_[0-9A-Za-z]{32}");
        String stored = jdbc.sql("SELECT secret_ciphertext FROM webhook_endpoints").query(String.class).single();
        assertThat(stored).startsWith("v1:").doesNotContain(secret);

        mvc.perform(asUser(get("/api/v1/webhook-endpoints"), user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].url").value("http://localhost:8080/api/webhooks/payflow"))
                .andExpect(jsonPath("$.data[0].signing_secret").doesNotExist());

        String mid = user.get("merchant_id").asString();
        mvc.perform(internal(get("/internal/v1/merchants/" + mid))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.business_name").value("GalaxyHub"))
                .andExpect(jsonPath("$.allowed_redirect_origins[0]").value("http://localhost:3000"))
                .andExpect(jsonPath("$.webhook_endpoints[0].signing_secret").value(secret));

        mvc.perform(asUser(post("/api/v1/webhook-endpoints"), user).content("{\"url\":\"ftp://x\"}")).andExpect(status().isBadRequest());
        mvc.perform(asUser(delete("/api/v1/webhook-endpoints/" + wh.get("id").asString()), user)).andExpect(status().isNoContent());
        mvc.perform(internal(get("/internal/v1/merchants/" + mid))).andExpect(jsonPath("$.webhook_endpoints.length()").value(0));
        mvc.perform(internal(get("/internal/v1/merchants/MER-NOPE0000"))).andExpect(status().isNotFound());
    }

    @Test
    void profileUpdate() throws Exception {
        JsonNode user = activeMerchantUser("profile@example.com");
        mvc.perform(asUser(patch("/api/v1/merchants/me"), user)
                        .content("{\"business_name\":\"GalaxyHub India\",\"allowed_redirect_origins\":[\"http://localhost:3000\",\"HTTPS://Shop.Example.com\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business_name").value("GalaxyHub India"))
                .andExpect(jsonPath("$.allowed_redirect_origins[1]").value("https://shop.example.com"))
                .andExpect(jsonPath("$.created_at").exists());
        mvc.perform(asUser(patch("/api/v1/merchants/me"), user).content("{\"allowed_redirect_origins\":[\"http://x.com/path\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(asUser(get("/api/v1/merchants/me"), user)).andExpect(jsonPath("$.business_name").value("GalaxyHub India"));
    }

    @Test
    void adminManagement() throws Exception {
        JsonNode merchantUser = activeMerchantUser("shop@example.com");
        register("pending@example.com");
        String mid = merchantUser.get("merchant_id").asString();
        JsonNode admin = login("admin@test.local", "AdminTest123").get("user");
        assertThat(admin.get("role").asString()).isEqualTo("ADMIN");
        assertThat(admin.get("merchant_id").isNull()).isTrue();

        // merchants cannot use admin endpoints
        mvc.perform(asUser(get("/api/v1/admin/merchants"), merchantUser)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("forbidden"));

        mvc.perform(asUser(get("/api/v1/admin/merchants"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(20));
        mvc.perform(asUser(get("/api/v1/admin/merchants").param("status", "ACTIVE").param("q", "shop@"), admin))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.data[0].merchant_id").value(mid))
                .andExpect(jsonPath("$.data[0].user_email").value("shop@example.com"));
        mvc.perform(asUser(get("/api/v1/admin/merchants/stats"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.active").value(1))
                .andExpect(jsonPath("$.pending_verification").value(1)).andExpect(jsonPath("$.suspended").value(0));

        String secret = json(mvc.perform(asUser(post("/api/v1/api-keys"), merchantUser).content("{}")).andReturn()).get("secret").asString();

        mvc.perform(asUser(post("/api/v1/admin/merchants/" + mid + "/status"), admin).content("{\"status\":\"SUSPENDED\",\"reason\":\"KYC review\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUSPENDED"));
        mvc.perform(asUser(post("/api/v1/admin/merchants/" + mid + "/status"), admin).content("{\"status\":\"REGISTERED\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(internal(post("/internal/v1/api-keys/verify")).content("{\"api_key\":\"" + secret + "\"}"))
                .andExpect(jsonPath("$.valid").value(true)).andExpect(jsonPath("$.merchant_status").value("SUSPENDED"));

        mvc.perform(asUser(get("/api/v1/admin/audit-logs").param("merchant_id", mid).param("action", "MERCHANT_STATUS_CHANGED"), admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.data[0].details.reason").value("KYC review"))
                .andExpect(jsonPath("$.data[0].actor_role").value("ADMIN"))
                .andExpect(jsonPath("$.data[0].actor_user_id").value(admin.get("id").asString()));
        mvc.perform(asUser(get("/api/v1/admin/users").param("role", "ADMIN"), admin))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.data[0].email").value("admin@test.local"));
        mvc.perform(asUser(get("/api/v1/admin/merchants/MER-NOPE0000"), admin)).andExpect(status().isNotFound());
        mvc.perform(asUser(get("/api/v1/auth/me"), admin)).andExpect(jsonPath("$.merchant").isEmpty());
    }
}

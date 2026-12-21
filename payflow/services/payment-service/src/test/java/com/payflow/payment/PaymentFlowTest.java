package com.payflow.payment;

import com.jayway.jsonpath.JsonPath;
import com.payflow.payment.client.MerchantDirectory;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentRepository;
import com.payflow.payment.jobs.PaymentJobs;
import com.payflow.payment.outbox.OutboxRelay;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "PAYFLOW_INTERNAL_TOKEN=" + PaymentFlowTest.TOKEN,
        "spring.datasource.url=jdbc:postgresql://localhost:5432/payflow_test",
        "spring.datasource.username=pf_payment",
        "spring.datasource.password=pf_payment_dev",
        "payflow.scheduling.enabled=false",
        "payflow.fraud-timeout-ms=1000",
        "payflow.checkout-base-url=http://localhost:3100",
        "payflow.payment-expiry-minutes=15",
        "payflow.pending-resolve-seconds=30",
        "payflow.outbox.max-attempts=10"
})
@AutoConfigureMockMvc
class PaymentFlowTest {

    static final String TOKEN = "test-internal-token-payment";
    static final String MER_A = "MER-AAAAAAAA";
    static final String MER_B = "MER-BBBBBBBB";
    static final String MER_SUSPENDED = "MER-SSSSSSSS";
    static final String WEBHOOK_SECRET = "whsec_testsecretforwebhooks0000000000";
    static final StubServer STUB = StubServer.start();

    @DynamicPropertySource
    static void stubs(DynamicPropertyRegistry r) {
        r.add("payflow.fraud-service-url", STUB::url);
        r.add("payflow.merchant-service-url", STUB::url);
        r.add("payflow.ledger-service-url", STUB::url);
        r.add("payflow.analytics-service-url", STUB::url);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PaymentJobs jobs;
    @Autowired OutboxRelay relay;
    @Autowired MerchantDirectory directory;
    @Autowired PaymentRepository paymentRepository;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE outbox_events, idempotency_records, payment_status_history, payment_attempts, payments RESTART IDENTITY CASCADE");
        directory.clear();
        STUB.reset();
        STUB.route("/internal/v1/merchants/" + MER_A, r -> StubServer.Reply.ok(merchantJson(MER_A, "GalaxyHub", "ACTIVE", true)));
        STUB.route("/internal/v1/merchants/" + MER_B, r -> StubServer.Reply.ok(merchantJson(MER_B, "Other Shop", "ACTIVE", false)));
        STUB.route("/internal/v1/merchants/" + MER_SUSPENDED, r -> StubServer.Reply.ok(merchantJson(MER_SUSPENDED, "Bad Shop", "SUSPENDED", false)));
        fraudReturns("ALLOW", 12, "LOW");
        STUB.route("/internal/v1/ledger/payment-credits", r -> StubServer.Reply.ok("{\"entry_id\":\"LE-TEST\",\"duplicate\":false}"));
        STUB.route("/internal/v1/events", r -> StubServer.Reply.ok("{}"));
        STUB.route("/webhooks/a", r -> StubServer.Reply.ok("{}"));
    }

    // ------------------------------------------------------------------ helpers

    private static String merchantJson(String id, String name, String status, boolean webhook) {
        String endpoints = webhook
                ? "[{\"id\":\"we_1\",\"url\":\"" + STUB.url() + "/webhooks/a\",\"signing_secret\":\"" + WEBHOOK_SECRET + "\"}]"
                : "[]";
        return """
                {"merchant_id":"%s","business_name":"%s","status":"%s",
                 "allowed_redirect_origins":["http://localhost:3000","https://shop.example.com/"],
                 "webhook_endpoints":%s}""".formatted(id, name, status, endpoints);
    }

    private void fraudReturns(String decision, int score, String level) {
        STUB.route("/internal/v1/assessments", r -> StubServer.Reply.ok("""
                {"assessment_id":"FRA-TEST00000001","risk_score":%d,"risk_level":"%s","decision":"%s",
                 "reason_codes":["TEST_RULE"],"explanation":"mock","provider":"mock","model":null,"ai_status":"SKIPPED"}"""
                .formatted(score, level, decision)));
    }

    private MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", TOKEN).header("X-PF-Auth-Type", "NONE").contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder apiKey(MockHttpServletRequestBuilder b, String merchantId) {
        return b.header("X-Internal-Token", TOKEN).header("X-PF-Auth-Type", "API_KEY").header("X-PF-Merchant-Id", merchantId)
                .contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder portal(MockHttpServletRequestBuilder b, String merchantId) {
        return b.header("X-Internal-Token", TOKEN).header("X-PF-Auth-Type", "JWT").header("X-PF-Merchant-Id", merchantId)
                .header("X-PF-User-Id", UUID.randomUUID().toString()).header("X-PF-Role", "MERCHANT").contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", TOKEN).header("X-PF-Auth-Type", "JWT")
                .header("X-PF-User-Id", UUID.randomUUID().toString()).header("X-PF-Role", "ADMIN").contentType(MediaType.APPLICATION_JSON);
    }

    private static String body(String orderId, long amount, String customer) {
        return """
                {"order_id":"%s","amount":%d,"currency":"INR","customer_id":"%s","description":"Galaxy S26",
                 "return_url":"http://localhost:3000/orders/%s/result","cancel_url":"http://localhost:3000/orders/%s/result?cancelled=1",
                 "metadata":{"source":"galaxyhub"}}""".formatted(orderId, amount, customer, orderId, orderId);
    }

    /** Creates a payment for MER_A; returns [payment_id, checkout token]. */
    private String[] create(String orderId, long amount, String customer) throws Exception {
        MvcResult res = mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "key-" + UUID.randomUUID())
                        .content(body(orderId, amount, customer)))
                .andExpect(status().isCreated()).andReturn();
        String json = res.getResponse().getContentAsString();
        String url = JsonPath.read(json, "$.checkout_url");
        return new String[]{JsonPath.read(json, "$.payment_id"), url.substring(url.lastIndexOf('/') + 1)};
    }

    private MvcResult confirm(String token, String json) throws Exception {
        return mvc.perform(internal(post("/api/v1/checkout/sessions/" + token + "/confirm")).content(json)).andReturn();
    }

    private static final String UPI_SUCCESS = "{\"payment_method\":\"UPI\",\"upi_id\":\"success@payflow\"}";

    private List<Map<String, Object>> outbox(String paymentId) {
        return jdbc.queryForList("SELECT event_type, destination, status, payload::text AS payload FROM outbox_events WHERE payment_id = ? ORDER BY created_at, destination", paymentId);
    }

    // ------------------------------------------------------------------ create + idempotency

    @Test
    void createReturnsCheckoutUrlAndStoresOnlyTokenHash() throws Exception {
        MvcResult res = mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "order-1-1")
                        .content(body("GH-ORD-10001", 13_999_900, "GH-CUST-000001")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payment_id", startsWith("PAY-")))
                .andExpect(jsonPath("$.object", is("payment")))
                .andExpect(jsonPath("$.status", is("REQUIRES_PAYMENT_METHOD")))
                .andExpect(jsonPath("$.customer_id", is("GH-CUST-000001")))
                .andExpect(jsonPath("$.amount", is(13_999_900)))
                .andExpect(jsonPath("$.checkout_url", startsWith("http://localhost:3100/checkout/cs_test_")))
                .andReturn();
        String json = res.getResponse().getContentAsString();
        String paymentId = JsonPath.read(json, "$.payment_id");
        String url = JsonPath.read(json, "$.checkout_url");
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(token).matches("cs_test_[0-9A-Za-z]{32}");
        assertThat(paymentId).matches("PAY-[0-9A-Z]{12}");

        String hash = jdbc.queryForObject("SELECT checkout_token_hash FROM payments WHERE payment_id = ?", String.class, paymentId);
        assertThat(hash).hasSize(64).isNotEqualTo(token);
        Integer leaks = jdbc.queryForObject("SELECT COUNT(*) FROM idempotency_records WHERE response_body::text LIKE ?", Integer.class, "%" + token + "%");
        assertThat(leaks).isZero();

        mvc.perform(portal(get("/api/v1/payments/" + paymentId + "/history"), MER_A))
                .andExpect(jsonPath("$.data.length()", is(2)))
                .andExpect(jsonPath("$.data[0].to_status", is("CREATED")))
                .andExpect(jsonPath("$.data[1].from_status", is("CREATED")))
                .andExpect(jsonPath("$.data[1].to_status", is("REQUIRES_PAYMENT_METHOD")));
        var events = outbox(paymentId);
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsEntry("event_type", "payment.created").containsEntry("destination", "ANALYTICS");
    }

    @Test
    void idempotentCreateReplaysAndRejectsDifferentBody() throws Exception {
        String b = body("GH-ORD-10002", 7_999_900, "GH-CUST-000002");
        String first = mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "GH-ORD-10002-1").content(b))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String paymentId = JsonPath.read(first, "$.payment_id");

        // same key + same body (keys in different order / whitespace) -> replay, same status code + same payment
        String reordered = """
                {"metadata":{"source":"galaxyhub"},"customer_id":"GH-CUST-000002","amount":7999900,"order_id":"GH-ORD-10002",
                 "currency":"INR","description":"Galaxy S26","cancel_url":"http://localhost:3000/orders/GH-ORD-10002/result?cancelled=1",
                 "return_url":"http://localhost:3000/orders/GH-ORD-10002/result"}""";
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "GH-ORD-10002-1").content(reordered))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.payment_id", is(paymentId)))
                .andExpect(jsonPath("$.checkout_url", startsWith("http://localhost:3100/checkout/cs_test_")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments", Integer.class)).isEqualTo(1);

        // same key + different body -> 422
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "GH-ORD-10002-1")
                        .content(body("GH-ORD-10002", 100, "GH-CUST-000002")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code", is("idempotency_key_reuse")));
        // the same key used by ANOTHER merchant is independent
        STUB.route("/internal/v1/merchants/" + MER_B, r -> StubServer.Reply.ok(merchantJson(MER_B, "Other Shop", "ACTIVE", false)));
        mvc.perform(apiKey(post("/api/v1/payments"), MER_B).header("Idempotency-Key", "GH-ORD-10002-1").content(b))
                .andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments", Integer.class)).isEqualTo(2);
    }

    @Test
    void createValidation() throws Exception {
        // portal JWT cannot create (secret API key only)
        mvc.perform(portal(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k1").content(body("O1", 1000, "C1")))
                .andExpect(status().isUnauthorized());
        // Idempotency-Key required
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).content(body("O1", 1000, "C1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code", is("validation_error")));
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "x".repeat(256)).content(body("O1", 1000, "C1")))
                .andExpect(status().isBadRequest());
        // amount range
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k2").content(body("O1", 99, "C1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail", startsWith("amount")));
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k3").content(body("O1", 100_000_001, "C1")))
                .andExpect(status().isBadRequest());
        // currency
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k4").content(body("O1", 1000, "C1").replace("INR", "USD")))
                .andExpect(status().isBadRequest());
        // redirect origin not allowed
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k5")
                        .content(body("O1", 1000, "C1").replace("http://localhost:3000/orders/O1/result\"", "https://evil.example.com/x\"")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail", startsWith("return_url origin")));
        // https origin with trailing slash in allowed list works
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k6")
                        .content(body("O1", 1000, "C1").replace("http://localhost:3000", "https://shop.example.com:443")))
                .andExpect(status().isCreated());
        // merchant not active
        mvc.perform(apiKey(post("/api/v1/payments"), MER_SUSPENDED).header("Idempotency-Key", "k7").content(body("O1", 1000, "C1")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code", is("merchant_not_active")));
        // malformed JSON
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k8").content("{nope"))
                .andExpect(status().isBadRequest());
        // missing internal token
        mvc.perform(post("/api/v1/payments").header("X-PF-Auth-Type", "API_KEY").header("X-PF-Merchant-Id", MER_A)
                        .header("Idempotency-Key", "k9").contentType(MediaType.APPLICATION_JSON).content(body("O1", 1000, "C1")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void merchantServiceDownMeansCreateIs503() throws Exception {
        STUB.route("/internal/v1/merchants/", r -> StubServer.Reply.status(500));
        STUB.route("/internal/v1/merchants/" + MER_A, r -> StubServer.Reply.status(500));
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "k-down").content(body("O1", 1000, "C1")))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code", is("service_unavailable")));
    }

    @Test
    void merchantIsolation() throws Exception {
        String[] p = create("GH-ORD-20001", 50_000, "C-ISO");
        mvc.perform(portal(get("/api/v1/payments/" + p[0]), MER_A)).andExpect(status().isOk());
        mvc.perform(apiKey(get("/api/v1/payments/" + p[0]), MER_A)).andExpect(status().isOk());
        mvc.perform(portal(get("/api/v1/payments/" + p[0]), MER_B)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code", is("not_found")));
        mvc.perform(apiKey(get("/api/v1/payments/" + p[0]), MER_B)).andExpect(status().isNotFound());
        mvc.perform(portal(get("/api/v1/payments/" + p[0] + "/history"), MER_B)).andExpect(status().isNotFound());
        mvc.perform(portal(get("/api/v1/payments/" + p[0] + "/attempts"), MER_B)).andExpect(status().isNotFound());
        mvc.perform(portal(post("/api/v1/payments/" + p[0] + "/cancel"), MER_B)).andExpect(status().isNotFound());
        mvc.perform(portal(get("/api/v1/payments"), MER_B)).andExpect(jsonPath("$.total", is(0)));
        mvc.perform(portal(get("/api/v1/payments"), MER_A)).andExpect(jsonPath("$.total", is(1)));
        // no merchant at all
        mvc.perform(internal(get("/api/v1/payments/" + p[0]))).andExpect(status().isUnauthorized());
        // transactions are isolated too
        confirm(p[1], UPI_SUCCESS);
        mvc.perform(portal(get("/api/v1/transactions"), MER_A)).andExpect(jsonPath("$.total", is(1)));
        mvc.perform(portal(get("/api/v1/transactions"), MER_B)).andExpect(jsonPath("$.total", is(0)));
    }

    // ------------------------------------------------------------------ checkout + fraud

    @Test
    void checkoutSessionExposesSafeFields() throws Exception {
        String[] p = create("GH-ORD-30001", 7_999_900, "C-SESSION");
        mvc.perform(internal(get("/api/v1/checkout/sessions/" + p[1])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payment_id", is(p[0])))
                .andExpect(jsonPath("$.merchant_name", is("GalaxyHub")))
                .andExpect(jsonPath("$.amount", is(7_999_900)))
                .andExpect(jsonPath("$.status", is("REQUIRES_PAYMENT_METHOD")))
                .andExpect(jsonPath("$.test_mode", is(true)))
                .andExpect(jsonPath("$.return_url", is("http://localhost:3000/orders/GH-ORD-30001/result")));
        mvc.perform(internal(get("/api/v1/checkout/sessions/cs_test_doesnotexist0000000000000000000"))).andExpect(status().isNotFound());
        mvc.perform(internal(get("/api/v1/checkout/sessions/" + p[0]))).andExpect(status().isNotFound());
    }

    @Test
    void confirmAllowSucceedsAndWritesOutboxThenRelayDelivers() throws Exception {
        String[] p = create("GH-ORD-40001", 13_999_900, "C-ALLOW");
        MvcResult r = confirm(p[1], UPI_SUCCESS);
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        String json = r.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("SUCCEEDED");
        assertThat((String) JsonPath.read(json, "$.redirect_url"))
                .isEqualTo("http://localhost:3000/orders/GH-ORD-40001/result?payment_id=" + p[0] + "&status=SUCCEEDED");

        // fraud request carried the features computed from our own tables
        var fraudCalls = STUB.requests("/internal/v1/assessments");
        assertThat(fraudCalls).hasSize(1);
        assertThat(fraudCalls.get(0).header("X-Internal-Token")).isEqualTo(TOKEN);
        String fb = fraudCalls.get(0).body();
        assertThat((String) JsonPath.read(fb, "$.payment_id")).isEqualTo(p[0]);
        assertThat((String) JsonPath.read(fb, "$.customer_ref")).isEqualTo("C-ALLOW");
        assertThat((Integer) JsonPath.read(fb, "$.features.customer_attempts_last_hour")).isEqualTo(0);
        assertThat((Integer) JsonPath.read(fb, "$.features.customer_successful_count")).isEqualTo(0);
        assertThat((Object) JsonPath.read(fb, "$.features.customer_avg_amount")).isNull();
        assertThat((Integer) JsonPath.read(fb, "$.features.minutes_since_payment_created")).isEqualTo(0);

        mvc.perform(apiKey(get("/api/v1/payments/" + p[0]), MER_A))
                .andExpect(jsonPath("$.status", is("SUCCEEDED")))
                .andExpect(jsonPath("$.payment_method", is("UPI")))
                .andExpect(jsonPath("$.fraud.decision", is("ALLOW")))
                .andExpect(jsonPath("$.fraud.risk_level", is("LOW")))
                .andExpect(jsonPath("$.fraud.risk_score", is(12)))
                .andExpect(jsonPath("$.fraud.fraud_status", is("NONE")))
                .andExpect(jsonPath("$.succeeded_at").exists());
        mvc.perform(portal(get("/api/v1/payments/" + p[0] + "/history"), MER_A))
                .andExpect(jsonPath("$.data[2].to_status", is("PROCESSING")))
                .andExpect(jsonPath("$.data[2].actor", is("CUSTOMER")))
                .andExpect(jsonPath("$.data[3].to_status", is("SUCCEEDED")));
        mvc.perform(portal(get("/api/v1/payments/" + p[0] + "/attempts"), MER_A))
                .andExpect(jsonPath("$.data[0].txn_id", startsWith("TXN-")))
                .andExpect(jsonPath("$.data[0].method_detail", is("success@payflow")))
                .andExpect(jsonPath("$.data[0].status", is("SUCCEEDED")));

        var events = outbox(p[0]);
        assertThat(events).extracting(e -> e.get("event_type") + "/" + e.get("destination"))
                .containsExactlyInAnyOrder("payment.created/ANALYTICS", "payment.succeeded/ANALYTICS",
                        "payment.succeeded/LEDGER", "payment.succeeded/WEBHOOK");
        String ledgerPayload = (String) events.stream().filter(e -> "LEDGER".equals(e.get("destination"))).findFirst().orElseThrow().get("payload");
        assertThat((Boolean) JsonPath.read(ledgerPayload, "$.hold")).isFalse();
        assertThat((Integer) JsonPath.read(ledgerPayload, "$.amount")).isEqualTo(13_999_900);

        // relay: first pass delivers analytics + ledger and fans the webhook out; second pass delivers the webhook
        relay.relayOnce();
        relay.relayOnce();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE status <> 'DELIVERED'", Integer.class)).isZero();
        var ledgerCalls = STUB.requests("/internal/v1/ledger/payment-credits");
        assertThat(ledgerCalls).hasSize(1);
        assertThat(ledgerCalls.get(0).header("X-Internal-Token")).isEqualTo(TOKEN);
        assertThat((String) JsonPath.read(ledgerCalls.get(0).body(), "$.payment_id")).isEqualTo(p[0]);
        assertThat(STUB.requests("/internal/v1/events")).hasSize(2);
        var hooks = STUB.requests("/webhooks/a");
        assertThat(hooks).hasSize(1);
        var hook = hooks.get(0);
        assertThat(hook.header("X-Internal-Token")).isNull();
        assertThat((String) JsonPath.read(hook.body(), "$.type")).isEqualTo("payment.succeeded");
        assertThat((String) JsonPath.read(hook.body(), "$.data.payment.status")).isEqualTo("SUCCEEDED");
        assertThat(hook.header("PayFlow-Event-Id")).isEqualTo(JsonPath.read(hook.body(), "$.event_id"));
        String sig = hook.header("PayFlow-Signature");
        assertThat(sig).matches("t=\\d+,v1=[0-9a-f]{64}");
        String t = sig.substring(2, sig.indexOf(','));
        assertThat(sig.substring(sig.indexOf("v1=") + 3)).isEqualTo(OutboxRelay.hmacSha256Hex(WEBHOOK_SECRET, t + "." + hook.body()));

        // order now paid -> a new payment for the same order is rejected
        mvc.perform(apiKey(post("/api/v1/payments"), MER_A).header("Idempotency-Key", "again")
                        .content(body("GH-ORD-40001", 13_999_900, "C-ALLOW")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code", is("order_already_paid")));
        // second confirm on a finished session -> 409
        assertThat(confirm(p[1], UPI_SUCCESS).getResponse().getStatus()).isEqualTo(409);
        // terminal: merchant cannot cancel
        mvc.perform(portal(post("/api/v1/payments/" + p[0] + "/cancel"), MER_A))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code", is("invalid_state_transition")));
    }

    @Test
    void confirmBlockFails() throws Exception {
        fraudReturns("BLOCK", 100, "HIGH");
        String[] p = create("GH-ORD-50001", 60_000_000, "C-BLOCK");
        String json = confirm(p[1], UPI_SUCCESS).getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("FAILED");
        assertThat((String) JsonPath.read(json, "$.failure_code")).isEqualTo("FRAUD_BLOCKED");
        mvc.perform(portal(get("/api/v1/payments/" + p[0]), MER_A))
                .andExpect(jsonPath("$.fraud.decision", is("BLOCK")))
                .andExpect(jsonPath("$.failure_code", is("FRAUD_BLOCKED")));
        assertThat(outbox(p[0])).extracting(e -> e.get("event_type") + "/" + e.get("destination"))
                .containsExactlyInAnyOrder("payment.created/ANALYTICS", "payment.failed/ANALYTICS", "payment.failed/WEBHOOK");
        mvc.perform(portal(get("/api/v1/transactions").param("status", "FAILED"), MER_A))
                .andExpect(jsonPath("$.data[0].failure_code", is("FRAUD_BLOCKED")))
                .andExpect(jsonPath("$.data[0].risk_level", is("HIGH")));
    }

    @Test
    void fraudServiceDownFailsSafeToReviewAndHold() throws Exception {
        STUB.route("/internal/v1/assessments", r -> StubServer.Reply.status(503));
        String[] p = create("GH-ORD-60001", 1_000_000, "C-DOWN");
        String json = confirm(p[1], UPI_SUCCESS).getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("SUCCEEDED");
        mvc.perform(portal(get("/api/v1/payments/" + p[0]), MER_A))
                .andExpect(jsonPath("$.fraud.decision", is("REVIEW")))
                .andExpect(jsonPath("$.fraud.risk_level", is("UNKNOWN")))
                .andExpect(jsonPath("$.fraud.risk_score", nullValue()))
                .andExpect(jsonPath("$.fraud.fraud_status", is("HELD")))
                .andExpect(jsonPath("$.fraud.reason_codes[0]", is("FRAUD_SERVICE_UNAVAILABLE")));
        String ledger = (String) outbox(p[0]).stream().filter(e -> "LEDGER".equals(e.get("destination"))).findFirst().orElseThrow().get("payload");
        assertThat((Boolean) JsonPath.read(ledger, "$.hold")).isTrue();

        // admin approves via fraud-service -> internal fraud-status callback
        mvc.perform(internal(post("/internal/v1/payments/" + p[0] + "/fraud-status")).content("{\"fraud_status\":\"APPROVED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fraud.fraud_status", is("APPROVED")));
        mvc.perform(internal(post("/internal/v1/payments/" + p[0] + "/fraud-status")).content("{\"fraud_status\":\"APPROVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(internal(post("/internal/v1/payments/" + p[0] + "/fraud-status")).content("{\"fraud_status\":\"REJECTED\"}"))
                .andExpect(status().isConflict());
        mvc.perform(internal(post("/internal/v1/payments/" + p[0] + "/fraud-status")).content("{\"fraud_status\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fraudServiceTimeoutFailsSafe() throws Exception {
        STUB.route("/internal/v1/assessments", r -> new StubServer.Reply(200, "{\"decision\":\"ALLOW\"}", 2500));
        String[] p = create("GH-ORD-60002", 1_000_000, "C-SLOW");
        long start = System.currentTimeMillis();
        String json = confirm(p[1], UPI_SUCCESS).getResponse().getContentAsString();
        assertThat(System.currentTimeMillis() - start).isLessThan(2400);
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("SUCCEEDED");
        mvc.perform(portal(get("/api/v1/payments/" + p[0]), MER_A))
                .andExpect(jsonPath("$.fraud.decision", is("REVIEW")))
                .andExpect(jsonPath("$.fraud.fraud_status", is("HELD")));
    }

    @Test
    void cardRulesAndFailures() throws Exception {
        String[] p = create("GH-ORD-70001", 500_000, "C-CARD");
        // non-test card -> 400, nothing changes
        MvcResult bad = confirm(p[1], "{\"payment_method\":\"CARD\",\"card_number\":\"5555555555554444\",\"card_expiry\":\"12/30\",\"card_cvc\":\"123\"}");
        assertThat(bad.getResponse().getStatus()).isEqualTo(400);
        assertThat((String) JsonPath.read(bad.getResponse().getContentAsString(), "$.detail")).isEqualTo("Use a PayFlow test card");
        mvc.perform(portal(get("/api/v1/payments/" + p[0]), MER_A)).andExpect(jsonPath("$.status", is("REQUIRES_PAYMENT_METHOD")));
        assertThat(STUB.requests("/internal/v1/assessments")).isEmpty();

        // decline card -> FAILED CARD_DECLINED
        String json = confirm(p[1], "{\"payment_method\":\"CARD\",\"card_number\":\"4000 0000 0000 0002\",\"card_expiry\":\"12/30\",\"card_cvc\":\"123\"}")
                .getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("FAILED");
        assertThat((String) JsonPath.read(json, "$.failure_code")).isEqualTo("CARD_DECLINED");
        mvc.perform(portal(get("/api/v1/payments/" + p[0] + "/attempts"), MER_A))
                .andExpect(jsonPath("$.data[0].method_detail", is("•••• 0002")))
                .andExpect(jsonPath("$.data[0].failure_code", is("CARD_DECLINED")));
        // no full card number / cvc anywhere in our tables
        for (String table : List.of("payments", "payment_attempts", "payment_status_history", "outbox_events", "idempotency_records")) {
            Integer hits = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " t WHERE t::text LIKE '%4000000000000002%' OR t::text LIKE '%4000 0000 0000 0002%'", Integer.class);
            assertThat(hits).as(table).isZero();
        }

        // success card on a fresh payment; NETBANKING with explicit FAILURE outcome -> PAYMENT_DECLINED
        String[] p2 = create("GH-ORD-70002", 500_000, "C-CARD");
        assertThat((String) JsonPath.read(confirm(p2[1], "{\"payment_method\":\"CARD\",\"card_number\":\"4242424242424242\",\"card_expiry\":\"12/30\",\"card_cvc\":\"123\"}")
                .getResponse().getContentAsString(), "$.status")).isEqualTo("SUCCEEDED");
        String[] p3 = create("GH-ORD-70003", 500_000, "C-CARD");
        String nb = confirm(p3[1], "{\"payment_method\":\"NETBANKING\",\"bank_code\":\"HDFC\",\"simulated_outcome\":\"FAILURE\"}").getResponse().getContentAsString();
        assertThat((String) JsonPath.read(nb, "$.failure_code")).isEqualTo("PAYMENT_DECLINED");

        // features now see this customer's history (1 attempt in last hour excluding current: p, p2; 1 failed; 1 succeeded)
        String fb = STUB.requests("/internal/v1/assessments").get(2).body();
        assertThat((Integer) JsonPath.read(fb, "$.features.customer_attempts_last_hour")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(fb, "$.features.customer_failed_last_24h")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(fb, "$.features.customer_successful_count")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(fb, "$.features.customer_avg_amount")).isEqualTo(500_000);
    }

    @Test
    void pendingAndTimeoutAreResolvedByReconciler() throws Exception {
        String[] ok = create("GH-ORD-80001", 300_000, "C-PEND");
        String[] to = create("GH-ORD-80002", 300_000, "C-PEND");
        assertThat((String) JsonPath.read(confirm(ok[1], "{\"payment_method\":\"UPI\",\"upi_id\":\"pending@payflow\"}").getResponse().getContentAsString(), "$.status")).isEqualTo("PENDING");
        assertThat((String) JsonPath.read(confirm(to[1], "{\"payment_method\":\"CARD\",\"card_number\":\"4000000000000119\",\"card_expiry\":\"12/30\",\"card_cvc\":\"123\"}").getResponse().getContentAsString(), "$.status")).isEqualTo("PENDING");

        assertThat(jobs.reconcilePending()).isZero(); // too young
        jdbc.update("UPDATE payments SET updated_at = now() - interval '31 seconds' WHERE status = 'PENDING'");
        assertThat(jobs.reconcilePending()).isEqualTo(2);

        mvc.perform(portal(get("/api/v1/payments/" + ok[0]), MER_A)).andExpect(jsonPath("$.status", is("SUCCEEDED")));
        mvc.perform(portal(get("/api/v1/payments/" + to[0]), MER_A))
                .andExpect(jsonPath("$.status", is("FAILED")))
                .andExpect(jsonPath("$.failure_code", is("PROCESSOR_TIMEOUT")));
        mvc.perform(portal(get("/api/v1/payments/" + ok[0] + "/history"), MER_A))
                .andExpect(jsonPath("$.data[4].from_status", is("PENDING")))
                .andExpect(jsonPath("$.data[4].actor", is("RECONCILER")));
        mvc.perform(portal(get("/api/v1/payments/" + to[0] + "/attempts"), MER_A))
                .andExpect(jsonPath("$.data[0].status", is("FAILED")));
        assertThat(outbox(ok[0])).extracting(e -> e.get("event_type") + "/" + e.get("destination"))
                .contains("payment.pending/ANALYTICS", "payment.succeeded/LEDGER");
    }

    @Test
    void expiryJobCancelsOverduePayments() throws Exception {
        String[] old = create("GH-ORD-90001", 100_000, "C-EXP");
        String[] fresh = create("GH-ORD-90002", 100_000, "C-EXP");
        jdbc.update("UPDATE payments SET expires_at = now() - interval '1 minute' WHERE payment_id = ?", old[0]);
        assertThat(jobs.expireOverdue()).isEqualTo(1);
        mvc.perform(portal(get("/api/v1/payments/" + old[0]), MER_A))
                .andExpect(jsonPath("$.status", is("CANCELLED")))
                .andExpect(jsonPath("$.cancellation_reason", is("EXPIRED")));
        mvc.perform(portal(get("/api/v1/payments/" + fresh[0]), MER_A)).andExpect(jsonPath("$.status", is("REQUIRES_PAYMENT_METHOD")));
        assertThat(confirm(old[1], UPI_SUCCESS).getResponse().getStatus()).isEqualTo(409);
        assertThat(outbox(old[0])).extracting(e -> e.get("event_type")).contains("payment.cancelled");

        // expired but not yet swept: confirm expires it and answers 409
        jdbc.update("UPDATE payments SET expires_at = now() - interval '1 second' WHERE payment_id = ?", fresh[0]);
        MvcResult r = confirm(fresh[1], UPI_SUCCESS);
        assertThat(r.getResponse().getStatus()).isEqualTo(409);
        mvc.perform(portal(get("/api/v1/payments/" + fresh[0]), MER_A)).andExpect(jsonPath("$.cancellation_reason", is("EXPIRED")));
    }

    @Test
    void cancellations() throws Exception {
        String[] a = create("GH-ORD-11001", 100_000, "C-CAN");
        mvc.perform(internal(post("/api/v1/checkout/sessions/" + a[1] + "/cancel")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")))
                .andExpect(jsonPath("$.redirect_url", is("http://localhost:3000/orders/GH-ORD-11001/result?cancelled=1&payment_id=" + a[0] + "&status=CANCELLED")));
        mvc.perform(portal(get("/api/v1/payments/" + a[0]), MER_A)).andExpect(jsonPath("$.cancellation_reason", is("CUSTOMER_CANCELLED")));

        String[] b = create("GH-ORD-11002", 100_000, "C-CAN");
        mvc.perform(apiKey(post("/api/v1/payments/" + b[0] + "/cancel"), MER_A))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status", is("CANCELLED")))
                .andExpect(jsonPath("$.cancellation_reason", is("MERCHANT_CANCELLED")));
        mvc.perform(apiKey(post("/api/v1/payments/" + b[0] + "/cancel"), MER_A))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code", is("invalid_state_transition")));

        // customer chose "cancel" as simulated outcome at the processor
        String[] c = create("GH-ORD-11003", 100_000, "C-CAN");
        String json = confirm(c[1], "{\"payment_method\":\"UPI\",\"upi_id\":\"success@payflow\",\"simulated_outcome\":\"CANCELLED\"}").getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("CANCELLED");
        assertThat((String) JsonPath.read(json, "$.redirect_url")).contains("cancelled=1");
    }

    @Test
    void optimisticLockingDetectsConcurrentUpdates() throws Exception {
        String id = create("GH-ORD-12001", 100_000, "C-LOCK")[0];
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            Payment p = paymentRepository.findById(id).orElseThrow();
            jdbc.update("UPDATE payments SET version = version + 1 WHERE payment_id = ?", id); // concurrent writer
            p.setDescription("changed");
            paymentRepository.saveAndFlush(p);
        })).isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void outboxBackoffDeadAndAdminRetry() throws Exception {
        STUB.route("/internal/v1/ledger/payment-credits", r -> StubServer.Reply.status(500));
        String[] p = create("GH-ORD-13001", 100_000, "C-OUT");
        confirm(p[1], UPI_SUCCESS);
        relay.relayOnce();
        Map<String, Object> row = jdbc.queryForMap("SELECT id, status, attempts, EXTRACT(EPOCH FROM (next_attempt_at - now())) AS wait FROM outbox_events WHERE destination='LEDGER'");
        assertThat(row.get("status")).isEqualTo("FAILED");
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat(((Number) row.get("wait")).doubleValue()).isBetween(0.5, 2.5);

        jdbc.update("UPDATE outbox_events SET attempts = 9, next_attempt_at = now() WHERE destination='LEDGER'");
        relay.relayOnce();
        assertThat(jdbc.queryForObject("SELECT status FROM outbox_events WHERE destination='LEDGER'", String.class)).isEqualTo("DEAD");

        mvc.perform(admin(get("/api/v1/admin/payments/outbox").param("status", "DEAD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.counts.DEAD", is(1)))
                .andExpect(jsonPath("$.data[0].destination", is("LEDGER")));
        mvc.perform(portal(get("/api/v1/admin/payments/outbox"), MER_A)).andExpect(status().isForbidden());

        STUB.route("/internal/v1/ledger/payment-credits", r -> StubServer.Reply.ok("{\"entry_id\":\"LE-X\",\"duplicate\":false}"));
        String id = row.get("id").toString();
        mvc.perform(admin(post("/api/v1/admin/payments/outbox/" + id + "/retry")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status", is("PENDING"))).andExpect(jsonPath("$.attempts", is(0)));
        relay.relayOnce();
        assertThat(jdbc.queryForObject("SELECT status FROM outbox_events WHERE destination='LEDGER'", String.class)).isEqualTo("DELIVERED");
        mvc.perform(admin(post("/api/v1/admin/payments/outbox/" + id + "/retry"))).andExpect(status().isConflict());
    }

    @Test
    void adminViews() throws Exception {
        String[] a = create("GH-ORD-14001", 100_000, "C-ADM");
        confirm(a[1], UPI_SUCCESS);
        mvc.perform(admin(get("/api/v1/admin/payments").param("merchant_id", MER_A)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total", is(1)));
        mvc.perform(admin(get("/api/v1/admin/payments").param("status", "SUCCEEDED").param("q", "14001")))
                .andExpect(jsonPath("$.total", is(1)));
        mvc.perform(admin(get("/api/v1/admin/payments").param("status", "FAILED"))).andExpect(jsonPath("$.total", is(0)));
        mvc.perform(admin(get("/api/v1/admin/payments/" + a[0])))
                .andExpect(jsonPath("$.payment_id", is(a[0])))
                .andExpect(jsonPath("$.history.length()", is(4)))
                .andExpect(jsonPath("$.attempts.length()", is(1)));
        mvc.perform(admin(get("/api/v1/admin/transactions").param("method", "UPI"))).andExpect(jsonPath("$.total", is(1)));
        mvc.perform(portal(get("/api/v1/admin/payments"), MER_A)).andExpect(status().isForbidden());
        // merchant list filters
        mvc.perform(portal(get("/api/v1/payments").param("q", "C-ADM").param("from", "2020-01-01"), MER_A)).andExpect(jsonPath("$.total", is(1)));
        mvc.perform(portal(get("/api/v1/payments").param("status", "BOGUS"), MER_A)).andExpect(status().isBadRequest());
    }
}

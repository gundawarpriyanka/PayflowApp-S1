package com.payflow.ledger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "PAYFLOW_INTERNAL_TOKEN=" + LedgerApiTest.TOKEN,
        "spring.datasource.url=jdbc:postgresql://localhost:5432/payflow_test",
        "spring.datasource.username=pf_ledger",
        "spring.datasource.password=pf_ledger_dev"
})
@AutoConfigureMockMvc
class LedgerApiTest {

    static final String TOKEN = "test-internal-token-ledger";
    static final String MER_A = "MER-TESTAAAA";
    static final String MER_B = "MER-TESTBBBB";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.execute("TRUNCATE postings, journal_entries, account_balances, accounts, payouts RESTART IDENTITY CASCADE");
    }

    private MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", TOKEN).contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder asMerchant(MockHttpServletRequestBuilder b, String merchantId) {
        return internal(b).header("X-PF-Auth-Type", "JWT").header("X-PF-Merchant-Id", merchantId)
                .header("X-PF-User-Id", UUID.randomUUID().toString()).header("X-PF-Role", "MERCHANT");
    }

    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder b) {
        return internal(b).header("X-PF-Auth-Type", "JWT").header("X-PF-User-Id", UUID.randomUUID().toString()).header("X-PF-Role", "ADMIN");
    }

    private ResultActions credit(String paymentId, String merchantId, long amount, boolean hold) throws Exception {
        return mvc.perform(internal(post("/internal/v1/ledger/payment-credits")).content("""
                {"event_id":"%s","payment_id":"%s","merchant_id":"%s","amount":%d,"currency":"INR","hold":%s}
                """.formatted(UUID.randomUUID(), paymentId, merchantId, amount, hold)));
    }

    @Test
    void requestsWithoutInternalTokenAreRejected() throws Exception {
        mvc.perform(get("/api/v1/balance").header("X-PF-Merchant-Id", MER_A))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("unauthorized")));
    }

    @Test
    void creditPostsBalancedEntryToAvailable() throws Exception {
        credit("PAY-AAAAAAAAAAAA", MER_A, 13_999_900, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate", is(false)));

        mvc.perform(asMerchant(get("/api/v1/ledger/entries"), MER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.data[0].entry_type", is("PAYMENT_CREDIT")))
                .andExpect(jsonPath("$.data[0].source_id", is("PAY-AAAAAAAAAAAA")))
                .andExpect(jsonPath("$.data[0].postings.length()", is(2)))
                .andExpect(jsonPath("$.data[0].postings[0].account_type", is("CUSTOMER_FUNDS_CLEARING")))
                .andExpect(jsonPath("$.data[0].postings[0].direction", is("DEBIT")))
                .andExpect(jsonPath("$.data[0].postings[1].account_type", is("MERCHANT_AVAILABLE")))
                .andExpect(jsonPath("$.data[0].postings[1].direction", is("CREDIT")));

        Long debits = jdbc.queryForObject("SELECT SUM(amount) FROM postings WHERE direction='DEBIT'", Long.class);
        Long credits = jdbc.queryForObject("SELECT SUM(amount) FROM postings WHERE direction='CREDIT'", Long.class);
        assertThat(debits).isEqualTo(credits).isEqualTo(13_999_900L);

        mvc.perform(asMerchant(get("/api/v1/balance"), MER_A))
                .andExpect(jsonPath("$.available", is(13_999_900)))
                .andExpect(jsonPath("$.held", is(0)))
                .andExpect(jsonPath("$.total_received", is(13_999_900)))
                .andExpect(jsonPath("$.currency", is("INR")));
        // merchant isolation: B sees nothing
        mvc.perform(asMerchant(get("/api/v1/balance"), MER_B))
                .andExpect(jsonPath("$.available", is(0)))
                .andExpect(jsonPath("$.total_received", is(0)));
        mvc.perform(asMerchant(get("/api/v1/ledger/entries"), MER_B)).andExpect(jsonPath("$.total", is(0)));
    }

    @Test
    void samePaymentCreditedTwiceProducesExactlyOneEntry() throws Exception {
        String first = com.jayway.jsonpath.JsonPath.read(
                credit("PAY-DUPDUPDUPDUP", MER_A, 50_000, false).andReturn().getResponse().getContentAsString(), "$.entry_id");
        credit("PAY-DUPDUPDUPDUP", MER_A, 50_000, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate", is(true)))
                .andExpect(jsonPath("$.entry_id", is(first)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM postings", Integer.class)).isEqualTo(2);
        mvc.perform(asMerchant(get("/api/v1/balance"), MER_A)).andExpect(jsonPath("$.available", is(50_000)));
    }

    @Test
    void concurrentDuplicateCreditsAreSafe() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                Callable<Integer> c = () -> credit("PAY-RACERACERACE", MER_A, 70_000, false).andReturn().getResponse().getStatus();
                futures.add(pool.submit(c));
            }
            for (Future<Integer> f : futures) assertThat(f.get()).isEqualTo(200);
        } finally {
            pool.shutdown();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries", Integer.class)).isEqualTo(1);
        mvc.perform(asMerchant(get("/api/v1/balance"), MER_A)).andExpect(jsonPath("$.available", is(70_000)));
    }

    @Test
    void holdThenReleaseMovesHeldToAvailable() throws Exception {
        credit("PAY-HOLDHOLDHOLD", MER_A, 25_000_000, true).andExpect(jsonPath("$.duplicate", is(false)));
        mvc.perform(asMerchant(get("/api/v1/balance"), MER_A))
                .andExpect(jsonPath("$.available", is(0)))
                .andExpect(jsonPath("$.held", is(25_000_000)));

        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-HOLDHOLDHOLD/release")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate", is(false)));
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-HOLDHOLDHOLD/release")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate", is(true)));
        mvc.perform(asMerchant(get("/api/v1/balance"), MER_A))
                .andExpect(jsonPath("$.available", is(25_000_000)))
                .andExpect(jsonPath("$.held", is(0)));
        // cannot reverse a released hold
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-HOLDHOLDHOLD/reverse")))
                .andExpect(status().isConflict());
        // release of unknown / non-held payment
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-UNKNOWNUNKNO/release"))).andExpect(status().isNotFound());
        credit("PAY-NOTHELDNOTH", MER_A, 1000, false);
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-NOTHELDNOTH/release"))).andExpect(status().isConflict());
    }

    @Test
    void holdReversalRemovesHeldFunds() throws Exception {
        credit("PAY-REVREVREVREV", MER_A, 9_000_000, true);
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-REVREVREVREV/reverse")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate", is(false)));
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-REVREVREVREV/reverse")))
                .andExpect(jsonPath("$.duplicate", is(true)));
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-REVREVREVREV/release"))).andExpect(status().isConflict());
        mvc.perform(internal(get("/internal/v1/balances/" + MER_A)))
                .andExpect(jsonPath("$.available", is(0)))
                .andExpect(jsonPath("$.held", is(0)))
                .andExpect(jsonPath("$.total_received", is(9_000_000)));
        mvc.perform(asAdmin(get("/api/v1/admin/ledger/summary")))
                .andExpect(jsonPath("$.total_reversed", is(9_000_000)))
                .andExpect(jsonPath("$.trial_balance_ok", is(true)));
    }

    @Test
    void payoutLimitedToAvailableBalance() throws Exception {
        credit("PAY-PAYOUTPAYOU", MER_A, 100_000, false);
        credit("PAY-PAYOUTHELD1", MER_A, 500_000, true); // held funds are NOT payable
        mvc.perform(asMerchant(post("/api/v1/payouts"), MER_A).content("{\"amount\":100001}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));
        mvc.perform(asMerchant(post("/api/v1/payouts"), MER_A).content("{\"amount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("validation_error")));
        mvc.perform(asMerchant(post("/api/v1/payouts"), MER_A).content("{\"amount\":60000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PAID")))
                .andExpect(jsonPath("$.amount", is(60000)));
        mvc.perform(asMerchant(get("/api/v1/balance"), MER_A))
                .andExpect(jsonPath("$.available", is(40_000)))
                .andExpect(jsonPath("$.held", is(500_000)))
                .andExpect(jsonPath("$.paid_out", is(60_000)));
        mvc.perform(asMerchant(post("/api/v1/payouts"), MER_A).content("{\"amount\":40001}")).andExpect(status().isConflict());
        mvc.perform(asMerchant(get("/api/v1/payouts"), MER_A)).andExpect(jsonPath("$.total", is(1)));
        mvc.perform(asMerchant(get("/api/v1/payouts"), MER_B)).andExpect(jsonPath("$.total", is(0)));
    }

    @Test
    void trialBalanceStaysZeroSum() throws Exception {
        credit("PAY-TB0000000001", MER_A, 120_000, false);
        credit("PAY-TB0000000002", MER_A, 330_000, true);
        credit("PAY-TB0000000003", MER_B, 777_000, true);
        credit("PAY-TB0000000003", MER_B, 777_000, true); // duplicate
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-TB0000000002/release")));
        mvc.perform(internal(post("/internal/v1/ledger/holds/PAY-TB0000000003/reverse")));
        mvc.perform(asMerchant(post("/api/v1/payouts"), MER_A).content("{\"amount\":450000}")).andExpect(status().isCreated());

        mvc.perform(asAdmin(get("/api/v1/admin/ledger/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trial_balance_ok", is(true)))
                .andExpect(jsonPath("$.total_received", is(1_227_000)))
                .andExpect(jsonPath("$.total_available", is(0)))
                .andExpect(jsonPath("$.total_held", is(0)))
                .andExpect(jsonPath("$.total_paid_out", is(450_000)))
                .andExpect(jsonPath("$.total_reversed", is(777_000)))
                .andExpect(jsonPath("$.entries", is(6)));
        assertThat(jdbc.queryForObject("SELECT SUM(balance) FROM account_balances", Long.class)).isZero();
        mvc.perform(asAdmin(get("/api/v1/admin/ledger/entries").param("merchant_id", MER_B)))
                .andExpect(jsonPath("$.total", is(2)));
        // non-admin cannot see the admin summary
        mvc.perform(asMerchant(get("/api/v1/admin/ledger/summary"), MER_A)).andExpect(status().isForbidden());
    }

    @Test
    void invalidCreditIsRejected() throws Exception {
        mvc.perform(internal(post("/internal/v1/ledger/payment-credits"))
                        .content("{\"payment_id\":\"PAY-X\",\"merchant_id\":\"MER-A\",\"amount\":100,\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(internal(post("/internal/v1/ledger/payment-credits"))
                        .content("{\"payment_id\":\"PAY-X\",\"merchant_id\":\"MER-A\",\"amount\":-5,\"currency\":\"INR\"}"))
                .andExpect(status().isBadRequest());
    }
}

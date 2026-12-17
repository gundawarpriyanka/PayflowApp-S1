package com.payflow.ledger.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "PAYFLOW_INTERNAL_TOKEN=test-internal-token-ledger",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/payflow_test",
        "spring.datasource.username=pf_ledger",
        "spring.datasource.password=pf_ledger_dev"
})
class LedgerServiceBalanceTest {

    @Autowired LedgerService ledger;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    void clean() {
        jdbc.execute("TRUNCATE postings, journal_entries, account_balances, accounts, payouts RESTART IDENTITY CASCADE");
    }

    @Test
    void unbalancedEntryIsRejectedAndNothingIsWritten() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            UUID a = ledger.account("MER-UNBALANCED", LedgerService.MERCHANT_AVAILABLE);
            UUID c = ledger.account(null, LedgerService.CUSTOMER_FUNDS_CLEARING);
            ledger.post("PAYMENT", "PAY-UNBALANCED01", "PAYMENT_CREDIT", "MER-UNBALANCED", 1000, "bad", null,
                    List.of(LedgerService.Leg.debit(c, 1000), LedgerService.Leg.credit(a, 999)));
        })).isInstanceOf(IllegalStateException.class).hasMessageContaining("Unbalanced");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries", Integer.class)).isZero();
    }

    @Test
    void platformAccountsAreSingletons() {
        UUID first = tx.execute(s -> ledger.account(null, LedgerService.CUSTOMER_FUNDS_CLEARING));
        UUID second = tx.execute(s -> ledger.account(null, LedgerService.CUSTOMER_FUNDS_CLEARING));
        assertThat(first).isEqualTo(second);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Integer.class)).isEqualTo(1);
    }
}

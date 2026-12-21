package com.payflow.ledger.service;

import com.payflow.common.util.Ids;
import com.payflow.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Double-entry ledger. Every journal entry is balanced (sum of debits == sum of credits, checked here in code
 * inside the transaction) and account balances are updated in the same transaction.
 * <p>
 * Idempotency: journal_entries has UNIQUE(source_type, source_id, entry_type). Inserts use
 * {@code INSERT ... ON CONFLICT DO NOTHING RETURNING entry_id}; when nothing is returned the entry already exists
 * and we answer {@code duplicate:true}. Using ON CONFLICT (instead of catching the exception) means the
 * surrounding PostgreSQL transaction is never aborted by the constraint.
 */
@Service
public class LedgerService {

    private static final Logger log = LoggerFactory.getLogger(LedgerService.class);

    public static final String CUSTOMER_FUNDS_CLEARING = "CUSTOMER_FUNDS_CLEARING";
    public static final String MERCHANT_AVAILABLE = "MERCHANT_AVAILABLE";
    public static final String MERCHANT_HELD = "MERCHANT_HELD";
    public static final String PAYOUT_CLEARING = "PAYOUT_CLEARING";
    public static final String REFUND_CLEARING = "REFUND_CLEARING";
    public static final String CURRENCY = "INR";

    public record PostResult(String entryId, boolean duplicate) {}

    /** One leg of a journal entry. */
    public record Leg(UUID accountId, String direction, long amount) {
        public static Leg debit(UUID account, long amount) { return new Leg(account, "DEBIT", amount); }
        public static Leg credit(UUID account, long amount) { return new Leg(account, "CREDIT", amount); }
    }

    private final JdbcTemplate jdbc;

    public LedgerService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ commands

    @Transactional
    public PostResult creditPayment(String eventId, String paymentId, String merchantId, long amount, String currency, boolean hold) {
        requirePositive(amount);
        requireInr(currency);
        UUID clearing = account(null, CUSTOMER_FUNDS_CLEARING);
        UUID target = account(merchantId, hold ? MERCHANT_HELD : MERCHANT_AVAILABLE);
        String description = "Payment " + paymentId + (hold ? " credited (held for fraud review)" : " credited");
        PostResult r = post("PAYMENT", paymentId, "PAYMENT_CREDIT", merchantId, amount, description, eventId,
                List.of(Leg.debit(clearing, amount), Leg.credit(target, amount)));
        log.info("PAYMENT_CREDIT payment={} merchant={} amount={} hold={} entry={} duplicate={}",
                paymentId, merchantId, amount, hold, r.entryId(), r.duplicate());
        return r;
    }

    @Transactional
    public PostResult releaseHold(String paymentId) {
        HeldCredit credit = lockHeldCredit(paymentId, "HOLD_REVERSAL", "released");
        if (credit.existing != null) return new PostResult(credit.existing, true);
        UUID held = account(credit.merchantId, MERCHANT_HELD);
        UUID available = account(credit.merchantId, MERCHANT_AVAILABLE);
        return post("PAYMENT", paymentId, "HOLD_RELEASE", credit.merchantId, credit.amount,
                "Hold released for payment " + paymentId, null,
                List.of(Leg.debit(held, credit.amount), Leg.credit(available, credit.amount)));
    }

    @Transactional
    public PostResult reverseHold(String paymentId) {
        HeldCredit credit = lockHeldCredit(paymentId, "HOLD_RELEASE", "reversed");
        if (credit.existing != null) return new PostResult(credit.existing, true);
        UUID held = account(credit.merchantId, MERCHANT_HELD);
        UUID refund = account(null, REFUND_CLEARING);
        return post("PAYMENT", paymentId, "HOLD_REVERSAL", credit.merchantId, credit.amount,
                "Held funds reversed for payment " + paymentId, null,
                List.of(Leg.debit(held, credit.amount), Leg.credit(refund, credit.amount)));
    }

    /** Simulated instant payout of available funds. */
    @Transactional
    public Map<String, Object> createPayout(String merchantId, long amount) {
        requirePositive(amount);
        UUID available = account(merchantId, MERCHANT_AVAILABLE);
        Long balance = jdbc.queryForObject("SELECT balance FROM account_balances WHERE account_id = ? FOR UPDATE", Long.class, available);
        if (balance == null || amount > balance) {
            throw new ApiException(HttpStatus.CONFLICT, "insufficient_balance",
                    "Payout amount exceeds the available balance (" + (balance == null ? 0 : balance) + " paise)");
        }
        String payoutId = Ids.prefixed("PO-", 12);
        jdbc.update("INSERT INTO payouts (payout_id, merchant_id, amount, currency, status) VALUES (?,?,?,?, 'PAID')",
                payoutId, merchantId, amount, CURRENCY);
        UUID clearing = account(null, PAYOUT_CLEARING);
        post("PAYOUT", payoutId, "PAYOUT", merchantId, amount, "Instant payout " + payoutId, null,
                List.of(Leg.debit(available, amount), Leg.credit(clearing, amount)));
        return payout(payoutId);
    }

    // ------------------------------------------------------------------ queries

    @Transactional(readOnly = true)
    public Map<String, Object> balance(String merchantId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("merchant_id", merchantId);
        m.put("currency", CURRENCY);
        m.put("available", accountBalance(merchantId, MERCHANT_AVAILABLE));
        m.put("held", accountBalance(merchantId, MERCHANT_HELD));
        m.put("paid_out", jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payouts WHERE merchant_id = ?", Long.class, merchantId));
        m.put("total_received", jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount),0) FROM journal_entries WHERE merchant_id = ? AND entry_type = 'PAYMENT_CREDIT'", Long.class, merchantId));
        return m;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> entries(String merchantId, int page, int size) {
        String where = merchantId == null ? "" : " WHERE merchant_id = ?";
        Object[] args = merchantId == null ? new Object[0] : new Object[]{merchantId};
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries" + where, Long.class, args);
        List<Object> pageArgs = new ArrayList<>(List.of(args));
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<Map<String, Object>> data = jdbc.query(
                "SELECT entry_id, entry_type, source_type, source_id, merchant_id, amount, currency, description, created_at FROM journal_entries"
                        + where + " ORDER BY created_at DESC, entry_id DESC LIMIT ? OFFSET ?",
                (rs, i) -> {
                    Map<String, Object> e = new LinkedHashMap<>();
                    e.put("entry_id", rs.getString("entry_id"));
                    e.put("entry_type", rs.getString("entry_type"));
                    e.put("source_type", rs.getString("source_type"));
                    e.put("source_id", rs.getString("source_id"));
                    e.put("merchant_id", rs.getString("merchant_id"));
                    e.put("amount", rs.getLong("amount"));
                    e.put("currency", rs.getString("currency"));
                    e.put("description", rs.getString("description"));
                    e.put("created_at", ts(rs, "created_at"));
                    return e;
                }, pageArgs.toArray());
        for (Map<String, Object> e : data) {
            e.put("postings", jdbc.query(
                    "SELECT a.type, p.direction, p.amount FROM postings p JOIN accounts a ON a.account_id = p.account_id WHERE p.entry_id = ? ORDER BY p.id",
                    (rs, i) -> {
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("account_type", rs.getString(1));
                        p.put("direction", rs.getString(2));
                        p.put("amount", rs.getLong(3));
                        return p;
                    }, e.get("entry_id")));
        }
        return pageOf(data, page, size, total);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> payouts(String merchantId, int page, int size) {
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM payouts WHERE merchant_id = ?", Long.class, merchantId);
        List<Map<String, Object>> data = jdbc.query(
                "SELECT * FROM payouts WHERE merchant_id = ? ORDER BY created_at DESC, payout_id DESC LIMIT ? OFFSET ?",
                (rs, i) -> payoutRow(rs), merchantId, size, (long) page * size);
        return pageOf(data, page, size, total);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> adminSummary() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("currency", CURRENCY);
        m.put("total_received", sumEntries("PAYMENT_CREDIT"));
        m.put("total_available", sumBalances(MERCHANT_AVAILABLE));
        m.put("total_held", sumBalances(MERCHANT_HELD));
        m.put("total_paid_out", sumEntries("PAYOUT"));
        m.put("total_reversed", sumEntries("HOLD_REVERSAL"));
        m.put("entries", jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries", Long.class));
        Map<String, Object> tb = jdbc.queryForMap(
                "SELECT COALESCE(SUM(CASE WHEN direction='DEBIT' THEN amount END),0) AS debits, "
                        + "COALESCE(SUM(CASE WHEN direction='CREDIT' THEN amount END),0) AS credits FROM postings");
        long debits = ((Number) tb.get("debits")).longValue();
        long credits = ((Number) tb.get("credits")).longValue();
        long balanceSum = jdbc.queryForObject("SELECT COALESCE(SUM(balance),0) FROM account_balances", Long.class);
        m.put("total_debits", debits);
        m.put("total_credits", credits);
        m.put("trial_balance_ok", debits == credits && balanceSum == 0);
        return m;
    }

    // ------------------------------------------------------------------ internals

    /** Core double-entry posting. Package-visible for tests of the balance check. */
    PostResult post(String sourceType, String sourceId, String entryType, String merchantId, long amount,
                    String description, String eventId, List<Leg> legs) {
        long debits = 0, credits = 0;
        for (Leg leg : legs) {
            if (leg.amount() <= 0) throw new IllegalStateException("Posting amounts must be positive");
            if ("DEBIT".equals(leg.direction())) debits += leg.amount();
            else if ("CREDIT".equals(leg.direction())) credits += leg.amount();
            else throw new IllegalStateException("Unknown direction " + leg.direction());
        }
        if (debits != credits || debits != amount) {
            throw new IllegalStateException("Unbalanced journal entry: debits=" + debits + " credits=" + credits + " amount=" + amount);
        }
        String entryId = Ids.prefixed("LE-", 12);
        List<String> inserted = jdbc.queryForList(
                "INSERT INTO journal_entries (entry_id, source_type, source_id, entry_type, merchant_id, amount, currency, description, event_id) "
                        + "VALUES (?,?,?,?,?,?,?,?,?) ON CONFLICT (source_type, source_id, entry_type) DO NOTHING RETURNING entry_id",
                String.class, entryId, sourceType, sourceId, entryType, merchantId, amount, CURRENCY, description, eventId);
        if (inserted.isEmpty()) {
            String existing = jdbc.queryForObject(
                    "SELECT entry_id FROM journal_entries WHERE source_type = ? AND source_id = ? AND entry_type = ?",
                    String.class, sourceType, sourceId, entryType);
            return new PostResult(existing, true);
        }
        for (Leg leg : legs) {
            jdbc.update("INSERT INTO postings (entry_id, account_id, direction, amount) VALUES (?,?,?,?)",
                    entryId, leg.accountId(), leg.direction(), leg.amount());
            long delta = "CREDIT".equals(leg.direction()) ? leg.amount() : -leg.amount();
            int n = jdbc.update("UPDATE account_balances SET balance = balance + ?, version = version + 1 WHERE account_id = ?",
                    delta, leg.accountId());
            if (n != 1) throw new IllegalStateException("Missing balance row for account " + leg.accountId());
        }
        return new PostResult(entryId, false);
    }

    /** Get-or-create an account (and its balance row) without ever aborting the transaction. */
    UUID account(String merchantId, String type) {
        jdbc.update("INSERT INTO accounts (account_id, merchant_id, type, currency) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
                UUID.randomUUID(), merchantId, type, CURRENCY);
        UUID id = jdbc.queryForObject(
                "SELECT account_id FROM accounts WHERE merchant_id IS NOT DISTINCT FROM CAST(? AS varchar) AND type = ? AND currency = ?",
                UUID.class, merchantId, type, CURRENCY);
        jdbc.update("INSERT INTO account_balances (account_id, balance, version) VALUES (?,0,0) ON CONFLICT DO NOTHING", id);
        return id;
    }

    private record HeldCredit(String merchantId, long amount, String existing) {}

    /**
     * Locks the PAYMENT_CREDIT entry of a payment (serialises release vs reverse) and checks it was held.
     * Returns {@code existing} = entry id when the requested operation already happened (idempotent).
     */
    private HeldCredit lockHeldCredit(String paymentId, String conflictingType, String verb) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT entry_id, merchant_id, amount FROM journal_entries WHERE source_type='PAYMENT' AND source_id = ? "
                        + "AND entry_type = 'PAYMENT_CREDIT' FOR UPDATE", paymentId);
        if (rows.isEmpty()) throw ApiException.notFound("No ledger credit found for payment " + paymentId);
        Map<String, Object> credit = rows.get(0);
        String creditId = (String) credit.get("entry_id");
        Integer heldLegs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM postings p JOIN accounts a ON a.account_id = p.account_id "
                        + "WHERE p.entry_id = ? AND a.type = 'MERCHANT_HELD' AND p.direction = 'CREDIT'", Integer.class, creditId);
        if (heldLegs == null || heldLegs == 0) {
            throw ApiException.conflict("conflict", "Payment " + paymentId + " was not credited on hold");
        }
        String thisType = "HOLD_RELEASE".equals(conflictingType) ? "HOLD_REVERSAL" : "HOLD_RELEASE";
        List<String> done = jdbc.queryForList("SELECT entry_id FROM journal_entries WHERE source_type='PAYMENT' AND source_id = ? AND entry_type = ?",
                String.class, paymentId, thisType);
        if (!done.isEmpty()) return new HeldCredit((String) credit.get("merchant_id"), 0, done.get(0));
        List<String> other = jdbc.queryForList("SELECT entry_id FROM journal_entries WHERE source_type='PAYMENT' AND source_id = ? AND entry_type = ?",
                String.class, paymentId, conflictingType);
        if (!other.isEmpty()) {
            throw ApiException.conflict("conflict", "Hold for payment " + paymentId + " cannot be " + verb
                    + ": it was already " + ("HOLD_RELEASE".equals(conflictingType) ? "released" : "reversed"));
        }
        return new HeldCredit((String) credit.get("merchant_id"), ((Number) credit.get("amount")).longValue(), null);
    }

    private long accountBalance(String merchantId, String type) {
        Long v = jdbc.query("SELECT b.balance FROM accounts a JOIN account_balances b ON b.account_id = a.account_id "
                        + "WHERE a.merchant_id = ? AND a.type = ? AND a.currency = ?",
                rs -> rs.next() ? rs.getLong(1) : 0L, merchantId, type, CURRENCY);
        return v == null ? 0 : v;
    }

    private long sumEntries(String entryType) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM journal_entries WHERE entry_type = ?", Long.class, entryType);
    }

    private long sumBalances(String type) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(b.balance),0) FROM accounts a JOIN account_balances b ON b.account_id = a.account_id WHERE a.type = ?",
                Long.class, type);
    }

    private Map<String, Object> payout(String payoutId) {
        return jdbc.queryForObject("SELECT * FROM payouts WHERE payout_id = ?", (rs, i) -> payoutRow(rs), payoutId);
    }

    private static Map<String, Object> payoutRow(ResultSet rs) throws SQLException {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("payout_id", rs.getString("payout_id"));
        p.put("object", "payout");
        p.put("merchant_id", rs.getString("merchant_id"));
        p.put("amount", rs.getLong("amount"));
        p.put("currency", rs.getString("currency"));
        p.put("status", rs.getString("status"));
        p.put("created_at", ts(rs, "created_at"));
        return p;
    }

    private static String ts(ResultSet rs, String col) throws SQLException {
        OffsetDateTime t = rs.getObject(col, OffsetDateTime.class);
        return t == null ? null : t.withOffsetSameInstant(ZoneOffset.UTC).toInstant().toString();
    }

    public static Map<String, Object> pageOf(List<?> data, int page, int size, long total) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("data", data);
        m.put("page", page);
        m.put("size", size);
        m.put("total", total);
        return m;
    }

    private static void requirePositive(long amount) {
        if (amount <= 0) throw ApiException.badRequest("amount must be > 0");
    }

    private static void requireInr(String currency) {
        if (!CURRENCY.equals(currency)) throw ApiException.badRequest("currency must be INR");
    }
}

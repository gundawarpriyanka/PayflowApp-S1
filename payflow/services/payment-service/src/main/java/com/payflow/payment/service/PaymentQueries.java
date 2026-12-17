package com.payflow.payment.service;

import com.payflow.common.web.ApiException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentAttemptRepository;
import com.payflow.payment.domain.PaymentRepository;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.PaymentStatusHistoryRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Read side: payment / transaction lists, details, history, attempts (merchant-scoped or admin-wide). */
@Service
@Transactional(readOnly = true)
public class PaymentQueries {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Set<String> METHODS = Set.of("UPI", "CARD", "NETBANKING");
    private static final Set<String> TXN_STATUSES = Set.of("SUCCEEDED", "FAILED", "PENDING", "CANCELLED");

    public record Filter(String merchantId, String status, String q, String from, String to, String method, int page, int size) {}

    private final PaymentRepository payments;
    private final PaymentStatusHistoryRepository history;
    private final PaymentAttemptRepository attempts;
    private final PaymentViews views;
    private final JdbcTemplate jdbc;

    public PaymentQueries(PaymentRepository payments, PaymentStatusHistoryRepository history, PaymentAttemptRepository attempts,
                          PaymentViews views, JdbcTemplate jdbc) {
        this.payments = payments;
        this.history = history;
        this.attempts = attempts;
        this.views = views;
        this.jdbc = jdbc;
    }

    /** @param merchantId null = any merchant (admin) */
    public Payment load(String paymentId, String merchantId) {
        return (merchantId == null ? payments.findById(paymentId) : payments.findByPaymentIdAndMerchantId(paymentId, merchantId))
                .orElseThrow(() -> ApiException.notFound("Payment not found"));
    }

    public Map<String, Object> payment(String paymentId, String merchantId) {
        return views.payment(load(paymentId, merchantId));
    }

    public Map<String, Object> history(String paymentId, String merchantId) {
        load(paymentId, merchantId);
        return Map.of("data", history.findByPaymentIdOrderByIdAsc(paymentId).stream().map(views::history).toList());
    }

    public Map<String, Object> attempts(String paymentId, String merchantId) {
        load(paymentId, merchantId);
        return Map.of("data", attempts.findByPaymentIdOrderByCreatedAtAsc(paymentId).stream().map(views::attempt).toList());
    }

    public Map<String, Object> adminDetail(String paymentId) {
        Map<String, Object> m = new LinkedHashMap<>(payment(paymentId, null));
        m.put("history", history.findByPaymentIdOrderByIdAsc(paymentId).stream().map(views::history).toList());
        m.put("attempts", attempts.findByPaymentIdOrderByCreatedAtAsc(paymentId).stream().map(views::attempt).toList());
        return m;
    }

    public Map<String, Object> listPayments(Filter f) {
        checkPaging(f);
        String status = upperOrNull(f.status());
        if (status != null) {
            try { PaymentStatus.valueOf(status); } catch (IllegalArgumentException e) { throw ApiException.badRequest("Unknown status " + status); }
        }
        Instant from = parseFrom(f.from());
        Instant to = parseTo(f.to());
        String q = blankToNull(f.q());
        Specification<Payment> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (f.merchantId() != null) ps.add(cb.equal(root.get("merchantId"), f.merchantId()));
            if (status != null) ps.add(cb.equal(root.get("status"), status));
            if (from != null) ps.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (to != null) ps.add(cb.lessThan(root.get("createdAt"), to));
            if (q != null) {
                String like = "%" + q.toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                ps.add(cb.or(
                        cb.like(cb.lower(root.get("paymentId")), like, '\\'),
                        cb.like(cb.lower(root.get("orderId")), like, '\\'),
                        cb.like(cb.lower(root.get("customerRef")), like, '\\')));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        Page<Payment> page = payments.findAll(spec, PageRequest.of(f.page(), f.size(),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("paymentId"))));
        return PaymentViews.page(page.getContent().stream().map(views::payment).toList(), f.page(), f.size(), page.getTotalElements());
    }

    public Map<String, Object> listTransactions(Filter f) {
        checkPaging(f);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (f.merchantId() != null) { where.append(" AND a.merchant_id = ?"); args.add(f.merchantId()); }
        String status = upperOrNull(f.status());
        if (status != null) {
            if (!TXN_STATUSES.contains(status)) throw ApiException.badRequest("Unknown status " + status);
            where.append(" AND a.status = ?"); args.add(status);
        }
        String method = upperOrNull(f.method());
        if (method != null) {
            if (!METHODS.contains(method)) throw ApiException.badRequest("method must be UPI, CARD or NETBANKING");
            where.append(" AND a.payment_method = ?"); args.add(method);
        }
        Instant from = parseFrom(f.from());
        Instant to = parseTo(f.to());
        if (from != null) { where.append(" AND a.created_at >= ?"); args.add(OffsetDateTime.ofInstant(from, ZoneOffset.UTC)); }
        if (to != null) { where.append(" AND a.created_at < ?"); args.add(OffsetDateTime.ofInstant(to, ZoneOffset.UTC)); }
        String q = blankToNull(f.q());
        if (q != null) {
            where.append(" AND (lower(a.txn_id) LIKE ? OR lower(a.payment_id) LIKE ? OR lower(p.order_id) LIKE ? OR lower(a.customer_ref) LIKE ?)");
            String like = "%" + q.toLowerCase(Locale.ROOT) + "%";
            for (int i = 0; i < 4; i++) args.add(like);
        }
        String from_ = " FROM payment_attempts a JOIN payments p ON p.payment_id = a.payment_id";
        Long total = jdbc.queryForObject("SELECT COUNT(*)" + from_ + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(f.size());
        pageArgs.add((long) f.page() * f.size());
        List<Map<String, Object>> data = jdbc.query(
                "SELECT a.*, p.order_id, p.risk_level" + from_ + where + " ORDER BY a.created_at DESC, a.txn_id DESC LIMIT ? OFFSET ?",
                (rs, i) -> txnRow(rs), pageArgs.toArray());
        return PaymentViews.page(data, f.page(), f.size(), total == null ? 0 : total);
    }

    public Map<String, Object> transaction(String txnId, String merchantId) {
        List<Map<String, Object>> rows = jdbc.query(
                "SELECT a.*, p.order_id, p.risk_level FROM payment_attempts a JOIN payments p ON p.payment_id = a.payment_id WHERE a.txn_id = ?"
                        + (merchantId == null ? "" : " AND a.merchant_id = ?"),
                (rs, i) -> txnRow(rs), merchantId == null ? new Object[]{txnId} : new Object[]{txnId, merchantId});
        if (rows.isEmpty()) throw ApiException.notFound("Transaction not found");
        return rows.get(0);
    }

    private static Map<String, Object> txnRow(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("txn_id", rs.getString("txn_id"));
        m.put("payment_id", rs.getString("payment_id"));
        m.put("merchant_id", rs.getString("merchant_id"));
        m.put("order_id", rs.getString("order_id"));
        m.put("customer_id", rs.getString("customer_ref"));
        m.put("amount", rs.getLong("amount"));
        m.put("currency", rs.getString("currency"));
        m.put("payment_method", rs.getString("payment_method"));
        m.put("method_detail", rs.getString("method_detail"));
        m.put("status", rs.getString("status"));
        m.put("failure_code", rs.getString("failure_code"));
        m.put("risk_level", rs.getString("risk_level"));
        m.put("created_at", ts(rs, "created_at"));
        m.put("completed_at", ts(rs, "completed_at"));
        return m;
    }

    private static String ts(ResultSet rs, String col) throws SQLException {
        OffsetDateTime t = rs.getObject(col, OffsetDateTime.class);
        return t == null ? null : PaymentViews.ts(t.toInstant());
    }

    private static void checkPaging(Filter f) {
        if (f.page() < 0) throw ApiException.badRequest("page must be >= 0");
        if (f.size() < 1 || f.size() > 100) throw ApiException.badRequest("size must be between 1 and 100");
    }

    /** Accepts ISO instant (2026-12-14T10:15:30Z) or a date (2026-12-14, start of day Asia/Kolkata). */
    static Instant parseFrom(String s) {
        s = blankToNull(s);
        if (s == null) return null;
        try {
            if (s.length() == 10) return LocalDate.parse(s).atStartOfDay(IST).toInstant();
            return OffsetDateTime.parse(s).toInstant();
        } catch (Exception e) {
            throw ApiException.badRequest("from must be an ISO-8601 date or timestamp");
        }
    }

    /** Exclusive upper bound; a plain date includes that whole day (Asia/Kolkata). */
    static Instant parseTo(String s) {
        s = blankToNull(s);
        if (s == null) return null;
        try {
            if (s.length() == 10) return LocalDate.parse(s).plusDays(1).atStartOfDay(IST).toInstant();
            return OffsetDateTime.parse(s).toInstant();
        } catch (Exception e) {
            throw ApiException.badRequest("to must be an ISO-8601 date or timestamp");
        }
    }

    private static String upperOrNull(String s) {
        s = blankToNull(s);
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

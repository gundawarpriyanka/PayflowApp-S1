package com.payflow.gateway.routing;

import java.util.List;
import java.util.Optional;

/** Static route table (contract §4). Pure – unit tested without Spring. */
public final class RouteTable {

    public record Route(Downstream target, AuthRule rule) {}

    private record Entry(String prefix, Downstream target, AuthRule rule) {}

    private static final List<Entry> ENTRIES = List.of(
            new Entry("/api/v1/admin/merchants", Downstream.MERCHANT, AuthRule.ADMIN),
            new Entry("/api/v1/admin/audit-logs", Downstream.MERCHANT, AuthRule.ADMIN),
            new Entry("/api/v1/admin/users", Downstream.MERCHANT, AuthRule.ADMIN),
            new Entry("/api/v1/admin/payments", Downstream.PAYMENT, AuthRule.ADMIN),
            new Entry("/api/v1/admin/transactions", Downstream.PAYMENT, AuthRule.ADMIN),
            new Entry("/api/v1/admin/ledger", Downstream.LEDGER, AuthRule.ADMIN),
            new Entry("/api/v1/admin/fraud", Downstream.FRAUD, AuthRule.ADMIN),
            new Entry("/api/v1/admin/analytics", Downstream.ANALYTICS, AuthRule.ADMIN),
            new Entry("/api/v1/auth", Downstream.MERCHANT, AuthRule.PUBLIC),
            new Entry("/api/v1/merchants", Downstream.MERCHANT, AuthRule.MERCHANT),
            new Entry("/api/v1/api-keys", Downstream.MERCHANT, AuthRule.MERCHANT),
            new Entry("/api/v1/webhook-endpoints", Downstream.MERCHANT, AuthRule.MERCHANT),
            new Entry("/api/v1/payments", Downstream.PAYMENT, AuthRule.KEY_OR_MERCHANT),
            new Entry("/api/v1/transactions", Downstream.PAYMENT, AuthRule.MERCHANT),
            new Entry("/api/v1/checkout", Downstream.PAYMENT, AuthRule.PUBLIC),
            new Entry("/api/v1/balance", Downstream.LEDGER, AuthRule.MERCHANT),
            new Entry("/api/v1/ledger", Downstream.LEDGER, AuthRule.MERCHANT),
            new Entry("/api/v1/payouts", Downstream.LEDGER, AuthRule.MERCHANT),
            new Entry("/api/v1/analytics", Downstream.ANALYTICS, AuthRule.MERCHANT));

    private RouteTable() {}

    /** @param path the raw request path (no query string) */
    public static Optional<Route> resolve(String method, String path) {
        if (path == null || !isSafePath(path)) return Optional.empty();
        String m = method == null ? "GET" : method.toUpperCase(java.util.Locale.ROOT);
        for (Entry e : ENTRIES) {
            if (path.equals(e.prefix()) || path.startsWith(e.prefix() + "/")) {
                return Optional.of(new Route(e.target(), refine(e, m, path)));
            }
        }
        return Optional.empty();
    }

    private static AuthRule refine(Entry e, String method, String path) {
        if (e.prefix().equals("/api/v1/auth")) {
            return path.equals("/api/v1/auth/me") || path.equals("/api/v1/auth/logout") ? AuthRule.SESSION : AuthRule.PUBLIC;
        }
        if (e.prefix().equals("/api/v1/payments")) {
            String rest = path.substring(e.prefix().length());              // "", "/PAY-x", "/PAY-x/cancel", "/PAY-x/history"
            if (rest.isEmpty() || rest.equals("/")) return method.equals("POST") ? AuthRule.KEY : AuthRule.MERCHANT; // create: K; list: M
            String[] seg = rest.substring(1).split("/");
            if (seg.length == 1) return AuthRule.KEY_OR_MERCHANT;            // GET /payments/{id}
            if (seg.length == 2 && seg[1].equals("cancel")) return AuthRule.KEY_OR_MERCHANT;
            return AuthRule.MERCHANT;                                        // history, attempts, ...
        }
        return e.rule();
    }

    /** Rejects traversal and ambiguous encodings before any prefix matching happens. */
    public static boolean isSafePath(String path) {
        if (!path.startsWith("/") || path.contains("//") || path.contains("\\") || path.contains(";")) return false;
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("%2e") || lower.contains("%2f") || lower.contains("%5c") || lower.contains("%00")) return false;
        for (String seg : path.split("/")) if (seg.equals("..") || seg.equals(".")) return false;
        return true;
    }
}

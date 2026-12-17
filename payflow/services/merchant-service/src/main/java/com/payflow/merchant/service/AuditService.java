package com.payflow.merchant.service;

import com.payflow.common.security.Caller;
import com.payflow.common.web.RequestIdFilter;
import com.payflow.merchant.web.Dtos;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.util.*;

/**
 * Append-only audit trail ({@code audit_log}). Written with plain JDBC so the jsonb column needs no
 * ORM JSON mapping; participates in the caller's JPA transaction (same DataSource).
 */
@Service
public class AuditService {

    public static final String MERCHANT_REGISTERED = "MERCHANT_REGISTERED";
    public static final String EMAIL_VERIFIED = "EMAIL_VERIFIED";
    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String API_KEY_CREATED = "API_KEY_CREATED";
    public static final String API_KEY_REVOKED = "API_KEY_REVOKED";
    public static final String WEBHOOK_ENDPOINT_CREATED = "WEBHOOK_ENDPOINT_CREATED";
    public static final String WEBHOOK_ENDPOINT_DELETED = "WEBHOOK_ENDPOINT_DELETED";
    public static final String MERCHANT_STATUS_CHANGED = "MERCHANT_STATUS_CHANGED";
    public static final String PROFILE_UPDATED = "PROFILE_UPDATED";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcClient jdbc;

    public AuditService(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void record(UUID actorUserId, String actorRole, String merchantId, String action, Map<String, ?> details) {
        jdbc.sql("""
                INSERT INTO audit_log (actor_user_id, actor_role, merchant_id, action, details, request_id, created_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?, now())""")
                .params(actorUserId, actorRole == null ? "ANONYMOUS" : actorRole, merchantId, action,
                        JSON.writeValueAsString(details == null ? Map.of() : details), currentRequestId())
                .update();
    }

    public void record(Caller caller, String merchantId, String action, Map<String, ?> details) {
        record(parseUuid(caller.userId()), caller.actorLabel(), merchantId, action, details);
    }

    public Dtos.PageResponse<Dtos.AuditView> search(String merchantId, String action, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (merchantId != null && !merchantId.isBlank()) { where.append(" AND merchant_id = ?"); params.add(merchantId.trim()); }
        if (action != null && !action.isBlank()) { where.append(" AND action = ?"); params.add(action.trim().toUpperCase(Locale.ROOT)); }
        long total = jdbc.sql("SELECT count(*) FROM audit_log" + where).params(params).query(Long.class).single();
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add((long) page * size);
        List<Dtos.AuditView> rows = jdbc.sql("""
                SELECT id, actor_role, actor_user_id, merchant_id, action, details::text AS details, request_id, created_at
                FROM audit_log""" + where + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?")
                .params(pageParams)
                .query((rs, i) -> new Dtos.AuditView(
                        rs.getLong("id"), rs.getString("actor_role"), (UUID) rs.getObject("actor_user_id"),
                        rs.getString("merchant_id"), rs.getString("action"), parseDetails(rs.getString("details")),
                        rs.getString("request_id"), toInstant(rs.getTimestamp("created_at"))))
                .list();
        return new Dtos.PageResponse<>(rows, page, size, total);
    }

    private static Map<String, Object> parseDetails(String json) {
        if (json == null) return Map.of();
        return JSON.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private static java.time.Instant toInstant(Timestamp ts) { return ts == null ? null : ts.toInstant(); }

    private static UUID parseUuid(String s) {
        if (s == null) return null;
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    private static String currentRequestId() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) return null;
        Object v = attrs.getAttribute(RequestIdFilter.ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return v == null ? null : v.toString();
    }
}

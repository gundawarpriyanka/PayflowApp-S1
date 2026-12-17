package com.payflow.gateway.web;

import com.payflow.common.web.GlobalExceptionHandler;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.*;

/** Security headers on every response + CORS for the PayFlow web origin (with credentials). */
public class EdgeFilter extends OncePerRequestFilter {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    static final String ALLOWED_METHODS = "GET, POST, PUT, PATCH, DELETE, OPTIONS";
    static final Set<String> ALLOWED_HEADERS = Set.of("content-type", "authorization", "x-requested-with", "idempotency-key",
            "x-request-id", "accept", "accept-language");
    static final String EXPOSED_HEADERS = "X-Request-Id, Content-Disposition, Retry-After";

    private final Set<String> allowedOrigins;

    public EdgeFilter(Collection<String> allowedOrigins) {
        this.allowedOrigins = new HashSet<>(allowedOrigins);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Referrer-Policy", "no-referrer");
        if (req.getRequestURI().startsWith("/api/")) {
            res.setHeader("Cache-Control", "no-store");
            res.setHeader("Pragma", "no-cache");
        }

        String origin = req.getHeader("Origin");
        boolean allowed = origin != null && allowedOrigins.contains(origin);
        if (origin != null) res.addHeader("Vary", "Origin");
        boolean preflight = "OPTIONS".equalsIgnoreCase(req.getMethod()) && req.getHeader("Access-Control-Request-Method") != null;

        if (preflight) {
            if (!allowed) {
                writeProblem(req, res, HttpStatus.FORBIDDEN, "forbidden", "Origin not allowed");
                return;
            }
            res.setHeader("Access-Control-Allow-Origin", origin);
            res.setHeader("Access-Control-Allow-Credentials", "true");
            res.setHeader("Access-Control-Allow-Methods", ALLOWED_METHODS);
            res.setHeader("Access-Control-Allow-Headers", allowedRequestHeaders(req.getHeader("Access-Control-Request-Headers")));
            res.setHeader("Access-Control-Max-Age", "600");
            res.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        if (allowed) {
            res.setHeader("Access-Control-Allow-Origin", origin);
            res.setHeader("Access-Control-Allow-Credentials", "true");
            res.setHeader("Access-Control-Expose-Headers", EXPOSED_HEADERS);
        }
        chain.doFilter(req, res);
    }

    static String allowedRequestHeaders(String requested) {
        if (requested == null || requested.isBlank()) return "Content-Type, Authorization, X-Requested-With, Idempotency-Key, X-Request-Id";
        List<String> out = new ArrayList<>();
        for (String h : requested.split(",")) {
            String t = h.trim();
            if (ALLOWED_HEADERS.contains(t.toLowerCase(Locale.ROOT))) out.add(t);
        }
        return String.join(", ", out);
    }

    private static void writeProblem(HttpServletRequest req, HttpServletResponse res, HttpStatus status, String code, String detail) throws IOException {
        var problem = GlobalExceptionHandler.problem(status, code, detail, req);
        res.setStatus(status.value());
        res.setContentType("application/problem+json");
        res.getWriter().write(JSON.writeValueAsString(problem.getBody()));
    }
}

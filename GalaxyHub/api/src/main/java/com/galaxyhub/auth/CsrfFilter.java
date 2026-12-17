package com.galaxyhub.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.galaxyhub.common.ErrorBody;

/**
 * CSRF rule: a state-changing request (POST/PUT/PATCH/DELETE) to /api/** that carries the gh_session cookie
 * must send "X-Requested-With: galaxyhub-web", else 403. The PayFlow webhook is exempt (signature-verified).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CsrfFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Requested-With";
    public static final String EXPECTED = "galaxyhub-web";
    private static final Set<String> UNSAFE = Set.of("POST", "PUT", "PATCH", "DELETE");

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String uri = req.getRequestURI();
        if (UNSAFE.contains(req.getMethod()) && uri.startsWith("/api/") && !uri.startsWith("/api/webhooks/")
                && SessionCookies.read(req) != null && !EXPECTED.equals(req.getHeader(HEADER))) {
            res.setStatus(HttpServletResponse.SC_FORBIDDEN);
            res.setContentType("application/json");
            res.getOutputStream().write(ErrorBody.json("csrf_rejected",
                    "Missing or invalid X-Requested-With header", MDC.get("requestId")).getBytes(StandardCharsets.UTF_8));
            return;
        }
        chain.doFilter(req, res);
    }
}

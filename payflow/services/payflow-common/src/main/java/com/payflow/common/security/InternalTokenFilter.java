package com.payflow.common.security;

import com.payflow.common.web.GlobalExceptionHandler;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Zero-trust between components: every {@code /api/**} and {@code /internal/**} request must carry the
 * shared {@code X-Internal-Token} that only the gateway and sibling services know. Health, metrics and
 * API docs stay open. (Stage III replaces this shared token with workload identity / mTLS.)
 */
public class InternalTokenFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Token";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final byte[] expected;

    public InternalTokenFilter(String expectedToken) {
        if (expectedToken == null || expectedToken.isBlank()) {
            throw new IllegalStateException("PAYFLOW_INTERNAL_TOKEN must be configured");
        }
        this.expected = expectedToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.startsWith("/api/") || uri.startsWith("/internal/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        if (provided == null || !MessageDigest.isEqual(expected, provided.getBytes(StandardCharsets.UTF_8))) {
            var problem = GlobalExceptionHandler.problem(HttpStatus.UNAUTHORIZED, "unauthorized",
                    "Missing or invalid internal service token", request);
            response.setStatus(401);
            response.setContentType("application/problem+json");
            response.getWriter().write(JSON.writeValueAsString(problem.getBody()));
            return;
        }
        chain.doFilter(request, response);
    }
}

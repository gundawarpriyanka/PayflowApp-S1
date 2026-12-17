package com.payflow.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Accepts or generates an {@code X-Request-Id}, puts it in the logging MDC, echoes it on the response
 * and writes one access-log line per request (method, path, status, duration, requestId).
 */
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = "payflow.requestId";
    private static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9._:-]{1,100}$");
    private static final Logger access = LoggerFactory.getLogger("payflow.access");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String requestId = (incoming != null && SAFE.matcher(incoming).matches()) ? incoming : UUID.randomUUID().toString();
        request.setAttribute(ATTRIBUTE, requestId);
        response.setHeader(HEADER, requestId);
        MDC.put("requestId", requestId);
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            String uri = request.getRequestURI();
            if (!uri.startsWith("/actuator")) {
                access.info("{} {} -> {} in {}ms requestId={}", request.getMethod(), uri, response.getStatus(), ms, requestId);
            }
            MDC.remove("requestId");
        }
    }

    public static String current(HttpServletRequest request) {
        Object v = request.getAttribute(ATTRIBUTE);
        return v == null ? null : v.toString();
    }
}

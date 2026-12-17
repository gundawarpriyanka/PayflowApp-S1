package com.payflow.gateway.web;

import com.payflow.common.web.ApiException;
import com.payflow.common.web.RequestIdFilter;
import com.payflow.gateway.auth.AccessPolicy;
import com.payflow.gateway.auth.ApiKeyVerifier;
import com.payflow.gateway.auth.JwtVerifier;
import com.payflow.gateway.auth.Principal;
import com.payflow.gateway.config.GatewayProperties;
import com.payflow.gateway.proxy.ProxyService;
import com.payflow.gateway.ratelimit.TokenBucketRateLimiter;
import com.payflow.gateway.routing.AuthRule;
import com.payflow.gateway.routing.RouteTable;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;

/** Single entry point for /api/**: route → authenticate → authorize → CSRF → rate limit → proxy. */
@RestController
public class GatewayController {

    private static final Logger log = LoggerFactory.getLogger(GatewayController.class);
    public static final String SESSION_COOKIE = "pf_session";

    private final ProxyService proxy;
    private final JwtVerifier jwt;
    private final ApiKeyVerifier apiKeys;
    private final TokenBucketRateLimiter generalLimiter;
    private final TokenBucketRateLimiter authLimiter;
    private final GatewayProperties props;

    public GatewayController(ProxyService proxy, JwtVerifier jwt, ApiKeyVerifier apiKeys,
                             @Qualifier("generalRateLimiter") TokenBucketRateLimiter generalLimiter,
                             @Qualifier("authRateLimiter") TokenBucketRateLimiter authLimiter,
                             GatewayProperties props) {
        this.proxy = proxy;
        this.jwt = jwt;
        this.apiKeys = apiKeys;
        this.generalLimiter = generalLimiter;
        this.authLimiter = authLimiter;
        this.props = props;
    }

    @RequestMapping("/api/**")
    public void handle(HttpServletRequest req, HttpServletResponse res) throws IOException {
        String method = req.getMethod();
        String path = req.getRequestURI();
        String requestId = RequestIdFilter.current(req);
        String ip = req.getRemoteAddr();

        RouteTable.Route route = RouteTable.resolve(method, path)
                .orElseThrow(() -> ApiException.notFound("No such endpoint"));

        if ("POST".equalsIgnoreCase(method) && (path.equals("/api/v1/auth/login") || path.equals("/api/v1/auth/register"))) {
            limit(authLimiter, "ip:" + ip, res);
        }

        Principal principal = authenticate(route.rule(), req, requestId);
        switch (AccessPolicy.decide(route.rule(), principal)) {
            case UNAUTHORIZED -> throw ApiException.unauthorized("Authentication required");
            case FORBIDDEN -> throw ApiException.forbidden("Your credentials do not allow access to this endpoint");
            case ALLOW -> { }
        }
        if (AccessPolicy.csrfViolation(method, principal, req.getHeader(AccessPolicy.CSRF_HEADER))) {
            throw ApiException.forbidden("Missing X-Requested-With header for a cookie-authenticated request (CSRF protection)");
        }
        String rateKey = principal.rateKey() != null ? principal.rateKey() : "ip:" + ip;
        limit(generalLimiter, rateKey, res);

        proxy.forward(route.target(), req, readBody(req), principal, requestId, res);
    }

    private Principal authenticate(AuthRule rule, HttpServletRequest req, String requestId) {
        if (rule == AuthRule.PUBLIC) return Principal.ANONYMOUS;
        String authz = req.getHeader("Authorization");
        if (authz != null && !authz.isBlank()) {
            if (!authz.regionMatches(true, 0, "Bearer ", 0, 7)) throw ApiException.unauthorized("Unsupported Authorization scheme (use Bearer)");
            String credential = authz.substring(7).trim();
            if (credential.startsWith("pk_")) throw ApiException.unauthorized("Publishable keys cannot authenticate API requests; use a secret key");
            if (credential.startsWith("sk_")) return authenticateApiKey(rule, credential, requestId);
            return jwt.verify(credential, false).orElseThrow(() -> ApiException.unauthorized("Invalid or expired token"));
        }
        String session = cookie(req, SESSION_COOKIE);
        if (session != null) {
            return jwt.verify(session, true).orElseThrow(() -> ApiException.unauthorized("Session expired. Please sign in again."));
        }
        return Principal.ANONYMOUS;
    }

    private Principal authenticateApiKey(AuthRule rule, String key, String requestId) {
        if (!rule.acceptsApiKey()) throw ApiException.forbidden("Secret API keys cannot access this endpoint");
        ApiKeyVerifier.KeyInfo info;
        try {
            info = apiKeys.verify(key, requestId);
        } catch (ApiKeyVerifier.VerifierUnavailableException e) {
            log.warn("API key verification unavailable: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "service_unavailable", "Unable to verify API key right now. Please retry shortly.");
        }
        if (!info.valid() || !"SECRET".equals(info.keyType())) throw ApiException.unauthorized("Invalid API key");
        if (!"ACTIVE".equals(info.merchantStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "merchant_not_active", "Merchant account is not active");
        }
        return Principal.apiKey(info.keyId(), info.merchantId());
    }

    private void limit(TokenBucketRateLimiter limiter, String key, HttpServletResponse res) {
        TokenBucketRateLimiter.Result r = limiter.tryAcquire(key);
        if (!r.allowed()) {
            res.setHeader("Retry-After", Long.toString(r.retryAfterSeconds()));
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited", "Too many requests. Retry after " + r.retryAfterSeconds() + "s.");
        }
    }

    private byte[] readBody(HttpServletRequest req) throws IOException {
        long declared = req.getContentLengthLong();
        if (declared > props.maxBodyBytes()) throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "validation_error", "Request body too large");
        try (InputStream in = req.getInputStream()) {
            byte[] body = in.readNBytes((int) props.maxBodyBytes() + 1);
            if (body.length > props.maxBodyBytes()) throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "validation_error", "Request body too large");
            return body;
        }
    }

    private static String cookie(HttpServletRequest req, String name) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) if (name.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) return c.getValue();
        return null;
    }
}

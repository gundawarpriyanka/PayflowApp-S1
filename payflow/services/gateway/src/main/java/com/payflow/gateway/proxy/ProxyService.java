package com.payflow.gateway.proxy;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;
import com.payflow.gateway.auth.Principal;
import com.payflow.gateway.config.GatewayProperties;
import com.payflow.gateway.routing.Downstream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;

/** Forwards a request to a downstream service with trusted identity headers and relays the response. */
@Service
public class ProxyService {

    private static final Logger log = LoggerFactory.getLogger(ProxyService.class);

    /** Never forwarded downstream: hop-by-hop, JDK-restricted, credentials and anything we set ourselves. */
    static final Set<String> DROP_REQUEST = Set.of("connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade", "host", "content-length", "expect",
            "authorization", "cookie", "accept-encoding", "x-internal-token", "x-request-id", "x-forwarded-for", "forwarded",
            "http2-settings");

    /** Never relayed back: hop-by-hop, framing, and headers the gateway owns. */
    static final Set<String> DROP_RESPONSE = Set.of("connection", "keep-alive", "proxy-authenticate", "proxy-connection",
            "te", "trailer", "transfer-encoding", "upgrade", "content-length", "date", "server", "x-request-id",
            "x-content-type-options", "x-frame-options", "referrer-policy", "cache-control", "pragma", "vary",
            "access-control-allow-origin", "access-control-allow-credentials", "access-control-allow-methods",
            "access-control-allow-headers", "access-control-expose-headers", "access-control-max-age");

    private final HttpClient http;
    private final GatewayProperties props;

    public ProxyService(HttpClient http, GatewayProperties props) {
        this.http = http;
        this.props = props;
    }

    public static boolean isStrippedIncoming(String headerName) {
        String h = headerName.toLowerCase(Locale.ROOT);
        return h.startsWith("x-pf-") || DROP_REQUEST.contains(h);
    }

    public void forward(Downstream target, HttpServletRequest req, byte[] body, Principal p, String requestId,
                        HttpServletResponse res) throws IOException {
        String base = props.services().get(target.key()).replaceAll("/+$", "");
        String query = req.getQueryString();
        URI uri;
        try {
            uri = URI.create(base + req.getRequestURI() + (query == null ? "" : "?" + query));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Malformed request URI");
        }

        HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(props.readTimeout());
        for (String name : Collections.list(req.getHeaderNames())) {
            if (isStrippedIncoming(name)) continue;
            for (String v : Collections.list(req.getHeaders(name))) {
                try { b.header(name, v); } catch (IllegalArgumentException ignored) { /* restricted or invalid header */ }
            }
        }
        String xff = req.getRemoteAddr();
        b.header("X-Forwarded-For", xff);
        b.header("X-Request-Id", requestId);
        b.header("X-Internal-Token", props.internalToken());
        b.header(Caller.H_AUTH_TYPE, p.type().name());
        if (p.merchantId() != null) b.header(Caller.H_MERCHANT_ID, p.merchantId());
        if (p.userId() != null) b.header(Caller.H_USER_ID, p.userId());
        if (p.role() != null) b.header(Caller.H_ROLE, p.role());
        b.method(req.getMethod(), body.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));

        HttpResponse<byte[]> r;
        try {
            r = http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            log.warn("Downstream {} unavailable for {} {}: {}", target.key(), req.getMethod(), req.getRequestURI(), e.toString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "service_unavailable",
                    "The " + target.key() + " service is temporarily unavailable. Please retry shortly.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "service_unavailable", "Request interrupted");
        }

        res.setStatus(r.statusCode());
        r.headers().map().forEach((name, values) -> {
            if (name.startsWith(":") || DROP_RESPONSE.contains(name.toLowerCase(Locale.ROOT))) return;
            for (String v : values) res.addHeader(name, v);
        });
        byte[] out = r.body();
        if (out != null && out.length > 0 && !"HEAD".equalsIgnoreCase(req.getMethod()) && r.statusCode() != 204 && r.statusCode() != 304) {
            res.setContentLength(out.length);
            res.getOutputStream().write(out);
        }
    }
}

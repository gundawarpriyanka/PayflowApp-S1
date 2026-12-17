package com.galaxyhub.support;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A tiny in-process fake of the PayFlow payments API (snake_case JSON), recording every request. */
public class StubPayFlowServer {
    public record Recorded(String method, String path, Map<String, List<String>> headers, String body) {
        public String header(String name) {
            return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name))
                    .findFirst().map(e -> e.getValue().get(0)).orElse(null);
        }
    }

    public static class Payment {
        public final String id, orderId, customerId;
        public volatile long amount;
        public volatile String status = "REQUIRES_PAYMENT_METHOD";
        Payment(String id, String orderId, long amount, String customerId) {
            this.id = id; this.orderId = orderId; this.amount = amount; this.customerId = customerId;
        }
    }

    private final HttpServer server;
    private final JsonMapper json = JsonMapper.builder().build();
    public final List<Recorded> requests = new CopyOnWriteArrayList<>();
    public final Map<String, Payment> payments = new ConcurrentHashMap<>();
    private final AtomicInteger seq = new AtomicInteger();
    /** If > 0, POST /api/v1/payments answers with this status and a problem+json body. */
    public volatile int failCreateWith = 0;

    public StubPayFlowServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    public String baseUrl() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    public void reset() {
        requests.clear();
        payments.clear();
        failCreateWith = 0;
    }

    public void setStatus(String paymentId, String status) { payments.get(paymentId).status = status; }

    public List<Recorded> requests(String method, String pathPrefix) {
        return requests.stream().filter(r -> r.method().equals(method) && r.path().startsWith(pathPrefix)).toList();
    }

    private void handle(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        requests.add(new Recorded(method, path, Map.copyOf(ex.getRequestHeaders()), body));
        try {
            if (method.equals("POST") && path.equals("/api/v1/payments")) {
                if (failCreateWith > 0) {
                    send(ex, failCreateWith, "application/problem+json", "{\"type\":\"about:blank\",\"title\":\"Error\",\"status\":"
                            + failCreateWith + ",\"code\":\"internal_error\",\"detail\":\"stub failure\"}");
                    return;
                }
                JsonNode n = json.readTree(body);
                String id = "PAY-TEST" + String.format("%04d", seq.incrementAndGet());
                Payment p = new Payment(id, n.path("order_id").asString(), n.path("amount").asLong(), n.path("customer_id").asString());
                payments.put(id, p);
                send(ex, 201, "application/json", paymentJson(p, true));
                return;
            }
            if (path.startsWith("/api/v1/payments/")) {
                String rest = path.substring("/api/v1/payments/".length());
                String id = rest.split("/")[0];
                Payment p = payments.get(id);
                if (p == null) {
                    send(ex, 404, "application/problem+json", "{\"status\":404,\"code\":\"not_found\",\"detail\":\"No such payment\"}");
                    return;
                }
                if (method.equals("POST") && rest.endsWith("/cancel")) {
                    if (!p.status.equals("REQUIRES_PAYMENT_METHOD")) {
                        send(ex, 409, "application/problem+json", "{\"status\":409,\"code\":\"invalid_state_transition\",\"detail\":\"nope\"}");
                        return;
                    }
                    p.status = "CANCELLED";
                }
                send(ex, 200, "application/json", paymentJson(p, false));
                return;
            }
            send(ex, 404, "application/problem+json", "{\"status\":404,\"code\":\"not_found\",\"detail\":\"Unknown route\"}");
        } catch (RuntimeException e) {
            send(ex, 500, "application/problem+json", "{\"status\":500,\"code\":\"internal_error\",\"detail\":\"stub error\"}");
        }
    }

    private String paymentJson(Payment p, boolean created) {
        String failure = p.status.equals("FAILED") ? "\"CARD_DECLINED\"" : "null";
        String failureMsg = p.status.equals("FAILED") ? "\"Your card was declined\"" : "null";
        String cancel = p.status.equals("CANCELLED") ? "\"CUSTOMER_CANCELLED\"" : "null";
        return "{\"payment_id\":\"" + p.id + "\",\"object\":\"payment\",\"merchant_id\":\"MER-TEST\",\"order_id\":\"" + p.orderId
                + "\",\"customer_id\":\"" + p.customerId + "\",\"amount\":" + p.amount + ",\"currency\":\"INR\",\"status\":\""
                + p.status + "\",\"failure_code\":" + failure + ",\"failure_message\":" + failureMsg
                + ",\"cancellation_reason\":" + cancel
                + (created ? ",\"checkout_url\":\"http://localhost:3100/checkout/cs_test_" + p.id + "\"" : "")
                + ",\"created_at\":\"2026-12-14T10:15:30Z\"}";
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }
}

package com.payflow.payment;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.Function;

/** Tiny real HTTP server standing in for merchant/fraud/ledger/analytics services and webhook receivers. */
public class StubServer {

    public record Recorded(String method, String path, Map<String, List<String>> headers, String body) {
        public String header(String name) {
            for (var e : headers.entrySet()) if (e.getKey().equalsIgnoreCase(name)) return e.getValue().get(0);
            return null;
        }
    }

    public record Reply(int status, String body, long delayMs) {
        public static Reply ok(String body) { return new Reply(200, body, 0); }
        public static Reply status(int status) { return new Reply(status, "{}", 0); }
    }

    private final HttpServer server;
    private final Map<String, Function<Recorded, Reply>> routes = new ConcurrentHashMap<>();
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();

    private StubServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Recorded rec = new Recorded(ex.getRequestMethod(), ex.getRequestURI().getPath(), Map.copyOf(ex.getRequestHeaders()), body);
            requests.add(rec);
            Function<Recorded, Reply> handler = null;
            String best = "";
            for (var e : routes.entrySet()) {
                if (rec.path().startsWith(e.getKey()) && e.getKey().length() > best.length()) { best = e.getKey(); handler = e.getValue(); }
            }
            Reply reply = handler == null ? new Reply(404, "{\"code\":\"not_found\"}", 0) : handler.apply(rec);
            if (reply.delayMs() > 0) {
                try { Thread.sleep(reply.delayMs()); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            try {
                ex.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
            } catch (IOException ignored) {
                // client went away (timeout test)
            }
        });
        server.start();
    }

    public static StubServer start() {
        try {
            return new StubServer();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public String url() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    public void route(String pathPrefix, Function<Recorded, Reply> handler) { routes.put(pathPrefix, handler); }

    public void reset() { routes.clear(); requests.clear(); }

    public List<Recorded> requests(String pathPrefix) {
        return requests.stream().filter(r -> r.path().startsWith(pathPrefix)).toList();
    }
}

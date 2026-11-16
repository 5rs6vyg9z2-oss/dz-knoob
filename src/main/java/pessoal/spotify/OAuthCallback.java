package pessoal.spotify;

import com.sun.net.httpserver.*;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class OAuthCallback implements HttpHandler {
    final CompletableFuture<String> code = new CompletableFuture<>();
    private final String state;
    private final AtomicBoolean consumed = new AtomicBoolean();

    OAuthCallback(String state) {
        this.state = state;
    }

    static void limits() {
        System.setProperty("jdk.httpserver.maxConnections", "16");
        System.setProperty("sun.net.httpserver.maxIdleConnections", "4");
        System.setProperty("sun.net.httpserver.maxReqHeaders", "32");
        System.setProperty("sun.net.httpserver.maxReqHeaderSize", "12288");
        System.setProperty("sun.net.httpserver.maxReqTime", "10000");
        System.setProperty("sun.net.httpserver.maxRspTime", "10000");
        System.setProperty("sun.net.httpserver.drainAmount", "0");
    }

    public void handle(HttpExchange exchange) throws java.io.IOException {
        int status = 400;
        String text = "Solicitacao invalida.";
        try {
            String host = exchange.getRequestHeaders().getFirst("Host"),
                    expected = "127.0.0.1:" + exchange.getLocalAddress().getPort();
            if (!exchange.getRemoteAddress().getAddress().isLoopbackAddress()
                    || !"GET".equals(exchange.getRequestMethod())
                    || !"/callback".equals(exchange.getRequestURI().getRawPath())
                    || !expected.equals(host)
                    || exchange.getRequestHeaders().containsKey("Transfer-Encoding")
                    || !"0"
                            .equals(
                                    exchange.getRequestHeaders().getFirst("Content-Length") == null
                                            ? "0"
                                            : exchange.getRequestHeaders()
                                                    .getFirst("Content-Length"))) {
                throw new IllegalArgumentException();
            }
            Map<String, String> query = parse(exchange.getRequestURI().getRawQuery());
            if (!MessageDigest.isEqual(
                    state.getBytes(StandardCharsets.UTF_8),
                    query.getOrDefault("state", "").getBytes(StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException();
            }
            String value = query.get("code"), error = query.get("error");
            if ((value == null) == (error == null)
                    || (value != null && (value.isBlank() || value.length() > 4096))) {
                throw new IllegalArgumentException();
            }
            if (!consumed.compareAndSet(false, true)) {
                status = 409;
                text = "Autorizacao ja recebida.";
            } else {
                status = 200;
                text = "Autorizacao recebida. Volte ao DZ KnooB.";
                if (value != null) {
                    code.complete(value);
                } else {
                    code.completeExceptionally(
                            new IllegalStateException("Login cancelado pelo provedor."));
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.getResponseHeaders().set("Connection", "close");
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, body.length);
        try (var out = exchange.getResponseBody()) {
            out.write(body);
        } finally {
            exchange.close();
        }
    }

    static Map<String, String> parse(String raw) {
        if (raw == null || raw.length() > 8192) {
            throw new IllegalArgumentException();
        }
        Map<String, String> query = new HashMap<>();
        for (String part : raw.split("&", -1)) {
            String[] pair = part.split("=", 2);
            if (pair.length != 2 || query.size() >= 12) {
                throw new IllegalArgumentException();
            }
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                    value = URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            if (key.isBlank()
                    || key.length() > 80
                    || value.codePoints().anyMatch(Character::isISOControl)
                    || query.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException();
            }
        }
        return query;
    }
}

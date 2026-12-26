package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.net.*;
import java.net.http.*;
import java.nio.channels.Selector;
import java.nio.file.*;
import java.time.Duration;

/** Rede inteiramente local; não acessa Spotify, contas ou credenciais. */
class VerifyLoopback {
    public static void main(String[] args) throws Exception {
        Path folder =
                Files.createTempDirectory(
                        args.length > 0 ? Path.of(args[0]) : Path.of("").toAbsolutePath(), "kn-");
        String previous = System.getProperty("jdk.net.unixdomain.tmpdir");
        HttpServer server = null;
        HttpClient client = null;
        try {
            Path sockets = folder.resolve("ipc");
            WindowsNetwork.prepare(sockets);
            if (!System.getProperty("jdk.net.unixdomain.tmpdir").equals(sockets.toString())) {
                throw new AssertionError("TEMP herdado continuou em uso para sockets");
            }
            try (Selector selector = Selector.open()) {
                selector.wakeup();
            }
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 1);
            server.createContext(
                    "/probe",
                    exchange -> {
                        byte[] body = "ok".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(200, body.length);
                        try (var output = exchange.getResponseBody()) {
                            output.write(body);
                        }
                    });
            server.start();
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            var response =
                    client.send(
                            HttpRequest.newBuilder(
                                            URI.create(
                                                    "http://127.0.0.1:"
                                                            + server.getAddress().getPort()
                                                            + "/probe"))
                                    .timeout(Duration.ofSeconds(3))
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || !response.body().equals("ok")) {
                throw new AssertionError("Comunicação HTTP local falhou");
            }
            Path invalid = folder.resolve("file");
            Files.writeString(invalid, "fixture");
            try {
                WindowsNetwork.prepare(invalid);
                throw new AssertionError("Arquivo aceito como diretório de sockets");
            } catch (java.io.IOException expected) {
            }
            Files.delete(invalid);
            System.out.println(
                    "LOOPBACK_OK: pasta própria, Selector, HttpClient e conexão 127.0.0.1 verificados.");
        } finally {
            if ((Object) client instanceof AutoCloseable closeable) {
                closeable.close();
            }
            if (server != null) {
                server.stop(0);
            }
            if (previous == null) {
                System.clearProperty("jdk.net.unixdomain.tmpdir");
            } else {
                System.setProperty("jdk.net.unixdomain.tmpdir", previous);
            }
            try (var paths = Files.walk(folder)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}

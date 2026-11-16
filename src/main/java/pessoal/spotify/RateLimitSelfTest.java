package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Verifica economia de pedidos, comandos independentes e pausa real sem Spotify. */
final class RateLimitSelfTest {
    static void verify() throws Exception {
        AppAccess.resume();
        AtomicInteger reads = new AtomicInteger(), all = new AtomicInteger();
        AtomicBoolean limited = new AtomicBoolean(false), slow = new AtomicBoolean(false);
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        ExecutorService serverPool = Executors.newCachedThreadPool(),
                clients = Executors.newFixedThreadPool(2);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(serverPool);
        server.createContext(
                "/",
                e -> {
                    all.incrementAndGet();
                    String path = e.getRequestURI().getPath();
                    String body = "";
                    int code = 204;
                    if (path.equals("/token")) {
                        code = 200;
                        body = "{\"access_token\":\"fake\",\"expires_in\":3600}";
                    } else if (limited.get()) {
                        code = 429;
                        body = "{\"error\":{\"reason\":\"QUOTA_EXCEEDED\"}}";
                        e.getResponseHeaders().set("Retry-After", "1");
                    } else if (path.equals("/me/player") && e.getRequestMethod().equals("GET")) {
                        reads.incrementAndGet();
                        if (slow.get()) {
                            started.countDown();
                            try {
                                release.await(3, TimeUnit.SECONDS);
                            } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                            }
                        }
                        code = 200;
                        body =
                                "{\"is_playing\":false,\"device\":{\"type\":\"Computer\",\"name\":\"TEST-PC\",\"id\":\"dev\",\"supports_volume\":true,\"volume_percent\":55}}";
                    } else if (path.equals("/me/player/devices")) {
                        code = 200;
                        body =
                                "{\"devices\":[{\"type\":\"Computer\",\"name\":\"TEST-PC\",\"id\":\"dev\",\"supports_volume\":true,\"volume_percent\":55}]}";
                    }
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    e.sendResponseHeaders(code, body.isEmpty() ? -1 : bytes.length);
                    if (!body.isEmpty()) {
                        try (var out = e.getResponseBody()) {
                            out.write(bytes);
                        }
                    }
                    e.close();
                });
        Path folder = Files.createTempDirectory("knoob-rate-test"),
                file = folder.resolve("account.properties");
        server.start();
        try {
            Properties values = new Properties();
            values.setProperty("client_id", "fixture");
            values.setProperty("refresh_token", "fixture");
            values.setProperty("device_name", "TEST-PC");
            try (var out = Files.newOutputStream(file)) {
                values.store(out, "test");
            }
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            SpotifyApi api = new SpotifyApi(file, base, base.resolve("token"));
            var a = clients.submit(() -> RequestMetrics.call(true, api::nowPlaying));
            var b = clients.submit(() -> RequestMetrics.call(true, api::volumeStatus));
            a.get(3, TimeUnit.SECONDS);
            if (b.get(3, TimeUnit.SECONDS).percent() != 55 || reads.get() != 1) {
                throw new AssertionError("Widgets não compartilharam a consulta");
            }
            if (api.metrics().summary().days().get(0).automatic() != 1
                    || api.metrics().summary().days().get(0).user() != 0) {
                throw new AssertionError("Cache contado como pedido ou origem automática perdida");
            }
            api.setVolume(60, "dev");
            api.nowPlaying();
            if (reads.get() != 2) {
                throw new AssertionError("Comando não invalidou leitura antiga");
            }
            if (api.metrics().summary().days().get(0).automatic() != 1
                    || api.metrics().summary().days().get(0).user() != 3) {
                throw new AssertionError("Ações do usuário entraram na conta automática");
            }
            api.useComputer();
            slow.set(true);
            var background = clients.submit(() -> api.nowPlaying());
            if (!started.await(2, TimeUnit.SECONDS)) {
                throw new AssertionError("Consulta não iniciou");
            }
            clients.submit(
                            () -> {
                                api.setVolume(65, "dev");
                                return true;
                            })
                    .get(1, TimeUnit.SECONDS);
            release.countDown();
            try {
                background.get(3, TimeUnit.SECONDS);
            } catch (ExecutionException expected) {
                if (!(expected.getCause() instanceof IllegalStateException)) {
                    throw expected;
                }
            }
            slow.set(false);
            api.useComputer();
            limited.set(true);
            try {
                RequestMetrics.call(true, api::nowPlaying);
                throw new AssertionError("429 ignorado");
            } catch (SpotifyApi.ApiError ex) {
                if (ex.status != 429 || !ex.getMessage().contains("segundos")) {
                    throw ex;
                }
            }
            var block = api.metrics().blocks().get(0);
            if (!block.reason().equals("QUOTA_EXCEEDED")
                    || block.retrySeconds() != 1
                    || !block.automatic()) {
                throw new AssertionError("Detalhe 429 não registrado");
            }
            int count = all.get();
            if (api.backgroundAllowed() || api.rateLimitSeconds() < 1) {
                throw new AssertionError("Pausa não aplicada");
            }
            long userBefore = api.metrics().summary().days().get(0).user();
            try {
                api.setVolume(70, "dev");
                throw new AssertionError("Comando enviado durante Retry-After");
            } catch (SpotifyApi.ApiError ex) {
                if (ex.status != 429) {
                    throw ex;
                }
            }
            if (api.metrics().summary().days().get(0).user() != userBefore
                    || api.metrics().summary().days().get(0).automaticLimited() != 1) {
                throw new AssertionError("Pedido suspenso contado ou bloqueio perdido");
            }
            if (all.get() != count) {
                throw new AssertionError("Pedidos enviados durante pausa");
            }
            Thread.sleep(1100);
            limited.set(false);
            api.nowPlaying();
            api.disconnect();
            try {
                api.nowPlaying();
                throw new AssertionError("Cache de conta encerrada foi reutilizado");
            } catch (IllegalStateException expected) {
            }
            System.out.println(
                    "Limite de pedidos: consulta compartilhada, cache invalidado, comando sem esperar leitura, pausa e logout verificados.");
        } finally {
            release.countDown();
            server.stop(0);
            serverPool.shutdownNow();
            clients.shutdownNow();
            try (var paths = Files.list(folder)) {
                for (Path path : paths.toList()) {
                    Files.deleteIfExists(path);
                }
            }
            Files.deleteIfExists(folder);
        }
    }
}

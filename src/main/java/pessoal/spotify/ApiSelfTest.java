package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Teste local com respostas simuladas; não usa conta nem altera reprodução real. */
final class ApiSelfTest {
    static void verify() throws Exception {
        List<String> requests = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean playing = new AtomicBoolean(true);
        AtomicBoolean delayPause = new AtomicBoolean(false);
        CountDownLatch pauseStarted = new CountDownLatch(1), releasePause = new CountDownLatch(1);
        ExecutorService serverThreads = Executors.newCachedThreadPool();
        ExecutorService callers = Executors.newFixedThreadPool(2);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(serverThreads);
        server.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().toString();
                    requests.add(exchange.getRequestMethod() + " " + path);
                    if (path.startsWith("/me/player/pause") && delayPause.get()) {
                        pauseStarted.countDown();
                        try {
                            releasePause.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    String body;
                    if (path.equals("/token")) {
                        body = "{\"access_token\":\"fake\",\"expires_in\":3600}";
                    } else if (path.equals("/me")) {
                        body = "{\"display_name\":\"Pessoa de teste\",\"product\":\"premium\"}";
                    } else if (path.equals("/me/player")) {
                        body =
                                "{\"is_playing\":"
                                        + playing.get()
                                        + ",\"device\":{\"type\":\"Computer\",\"name\":\"TEST-PC\",\"id\":\"test\",\"supports_volume\":true,\"volume_percent\":55}}";
                    } else if (path.equals("/me/player/devices")) {
                        body =
                                "{\"devices\":[{\"type\":\"Computer\",\"name\":\"TEST-PC\",\"id\":\"test\",\"supports_volume\":true,\"volume_percent\":55}]}";
                    } else {
                        body = "";
                    }
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    if (body.isEmpty()) {
                        exchange.sendResponseHeaders(204, -1);
                    } else {
                        exchange.sendResponseHeaders(200, bytes.length);
                        try (var out = exchange.getResponseBody()) {
                            out.write(bytes);
                        }
                    }
                    exchange.close();
                });
        Path folder = Files.createTempDirectory("spotify-api-test-");
        Path config = folder.resolve("test.properties");
        server.start();
        try {
            Properties settings = new Properties();
            settings.setProperty("client_id", "test");
            settings.setProperty("refresh_token", "fake");
            settings.setProperty("device_name", "TEST-PC");
            try (var out = Files.newOutputStream(config)) {
                settings.store(out, "test");
            }
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            SpotifyApi api = new SpotifyApi(config, base, base.resolve("token"));
            api.connectSaved();
            String profile = api.profile();
            if (!profile.contains("Pessoa de teste")
                    || !profile.contains("premium")
                    || !profile.contains("TEST-PC")) {
                throw new AssertionError("Perfil não apresentou os dados da conta");
            }
            api.volume(2);
            api.volume(2);
            if (!requests.contains("PUT /me/player/volume?volume_percent=59&device_id=test")) {
                throw new AssertionError("Passos rápidos não acumularam volume");
            }
            if (Collections.frequency(requests, "GET /me/player") != 1) {
                throw new AssertionError("Cache não eliminou a consulta repetida de volume");
            }
            api.volume(-100);
            api.volume(100);
            api.clicks(1);
            api.clicks(2);
            api.clicks(3);
            api.resume();
            int start = requests.size();
            playing.set(false);
            api.status();
            api.clicks(1);
            if (!requests.subList(start, requests.size())
                    .contains("PUT /me/player/play?device_id=test")) {
                throw new AssertionError("Clique simples não retomou a música pausada");
            }
            start = requests.size();
            playing.set(true);
            api.status();
            api.clicks(1);
            if (!requests.subList(start, requests.size())
                    .contains("PUT /me/player/pause?device_id=test")) {
                throw new AssertionError("Clique simples não pausou a música tocando");
            }
            for (String expected :
                    List.of(
                            "PUT /me/player/volume?volume_percent=57&device_id=test",
                            "PUT /me/player/volume?volume_percent=0&device_id=test",
                            "PUT /me/player/volume?volume_percent=100&device_id=test",
                            "PUT /me/player/pause?device_id=test",
                            "POST /me/player/next?device_id=test",
                            "POST /me/player/previous?device_id=test",
                            "PUT /me/player/play?device_id=test")) {
                if (!requests.contains(expected)) {
                    throw new AssertionError("Pedido ausente: " + expected);
                }
            }
            playing.set(true);
            api.status();
            delayPause.set(true);
            Future<?> pause =
                    callers.submit(
                            () -> {
                                try {
                                    api.clicks(1);
                                } catch (Exception ex) {
                                    throw new RuntimeException(ex);
                                }
                            });
            try {
                if (!pauseStarted.await(2, TimeUnit.SECONDS)) {
                    throw new AssertionError("Teste não iniciou pausa lenta");
                }
                Future<?> volume =
                        callers.submit(
                                () -> {
                                    try {
                                        api.volume(-2);
                                    } catch (Exception ex) {
                                        throw new RuntimeException(ex);
                                    }
                                });
                volume.get(2, TimeUnit.SECONDS);
                if (pause.isDone()) {
                    throw new AssertionError("Teste não manteve a reprodução bloqueada");
                }
                System.out.println(
                        "Independência verificada: volume concluído enquanto pausa estava bloqueada.");
            } finally {
                releasePause.countDown();
                pause.get(3, TimeUnit.SECONDS);
            }
            SpotifyApi.VolumeStatus volumeState = api.volumeStatus();
            if (volumeState.percent() != 55 || !volumeState.supported()) {
                throw new AssertionError("Volume atual incorreto");
            }
            api.setVolume(37, volumeState.id());
            if (!requests.contains("PUT /me/player/volume?volume_percent=37&device_id=test")) {
                throw new AssertionError("Barra não enviou volume absoluto");
            }
            int beforeInvalid = requests.size();
            for (int invalid : new int[] {-1, 101}) {
                try {
                    api.setVolume(invalid, "test");
                    throw new AssertionError("Volume inválido aceito");
                } catch (IllegalArgumentException expected) {
                }
            }
            if (requests.size() != beforeInvalid) {
                throw new AssertionError("Volume inválido fez requisição");
            }
            int beforeWrong =
                    Collections.frequency(
                            requests, "PUT /me/player/volume?volume_percent=37&device_id=test");
            try {
                api.setVolume(37, "outro-player");
                throw new AssertionError("Aparelho trocado aceito");
            } catch (IllegalStateException expected) {
            }
            if (Collections.frequency(
                            requests, "PUT /me/player/volume?volume_percent=37&device_id=test")
                    != beforeWrong) {
                throw new AssertionError("Player errado recebeu ajuste");
            }
            for (int invalid : new int[] {-1, 101}) {
                try {
                    AudioSessions.set(null, invalid, 0);
                    throw new AssertionError("Volume local inválido aceito");
                } catch (IllegalArgumentException expected) {
                }
            }
            api.disconnect();
            if (api.connected()
                    || new SpotifyApi(config, base, base.resolve("token")).connected()) {
                throw new AssertionError("Autorização persistiu após logout");
            }
            try {
                api.profile();
                throw new AssertionError("API aceitou conta desconectada");
            } catch (IllegalStateException expected) {
            }
            System.out.println(
                    "API simulada: perfil, conexão salva, volume, limites, pausa, próxima, anterior, retomar, refresh e logout verificados.");
        } finally {
            releasePause.countDown();
            server.stop(0);
            serverThreads.shutdownNow();
            callers.shutdownNow();
            Files.deleteIfExists(config.resolveSibling(config.getFileName() + ".secrets"));
            Files.deleteIfExists(config);
            Files.deleteIfExists(folder);
        }
    }
}

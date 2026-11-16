package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Spotify Connect remoto e estado do player, sem conta real nem aparelhos físicos. */
final class RemoteSelfTest {
    static void verify() throws Exception {
        AtomicBoolean available = new AtomicBoolean(true),
                supportVolume = new AtomicBoolean(true),
                session = new AtomicBoolean(true);
        AtomicReference<String> phoneId = new AtomicReference<>("phone");
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().toString(),
                            method = exchange.getRequestMethod();
                    String input =
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.UTF_8);
                    calls.add(method + " " + path + " " + input);
                    String phone =
                            "{\"id\":\""
                                    + phoneId.get()
                                    + "\",\"name\":\"TEST-PHONE\",\"type\":\"Smartphone\",\"is_active\":true,\"is_restricted\":false,\"supports_volume\":"
                                    + supportVolume.get()
                                    + ",\"volume_percent\":40}";
                    String body = "";
                    int code = 204;
                    if (path.equals("/token")) {
                        body = "{\"access_token\":\"fake\",\"expires_in\":3600}";
                        code = 200;
                    } else if (path.equals("/me/player/devices")) {
                        body =
                                "{\"devices\":"
                                        + (available.get()
                                                ? "["
                                                        + phone
                                                        + ",{\"id\":\"pc\",\"name\":\"TEST-PC\",\"type\":\"Computer\",\"supports_volume\":true,\"volume_percent\":55}]"
                                                : "[]")
                                        + "}";
                        code = 200;
                    } else if (path.equals("/me/player") && method.equals("GET") && session.get()) {
                        body =
                                "{\"is_playing\":true,\"progress_ms\":12345,\"device\":"
                                        + phone
                                        + ",\"item\":{\"name\":\"Test Track\",\"duration_ms\":180000,\"artists\":[{\"name\":\"Test Artist\"}],\"external_urls\":{\"spotify\":\"https://open.spotify.com/track/test\"},\"album\":{\"images\":[{\"url\":\"https://i.scdn.co/image/test\"}]}}}";
                        code = 200;
                    }
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(code, body.isEmpty() ? -1 : bytes.length);
                    if (!body.isEmpty()) {
                        try (var out = exchange.getResponseBody()) {
                            out.write(bytes);
                        }
                    }
                    exchange.close();
                });
        Path folder = Files.createTempDirectory("spotify-remote-test-"),
                config = folder.resolve("account.properties");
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
            api.launcher(
                    () -> {
                        throw new AssertionError("Controle remoto abriu Spotify local");
                    });
            SpotifyApi.Device phone = api.devices().get(0);
            api.selectDevice(phone);
            if (!api.remoteTarget()) {
                throw new AssertionError("Celular não virou destino remoto");
            }
            api.clicks(1);
            api.clicks(2);
            api.clicks(3);
            api.volume(2);
            for (String expected :
                    List.of(
                            "PUT /me/player/pause?device_id=phone",
                            "POST /me/player/next?device_id=phone",
                            "POST /me/player/previous?device_id=phone",
                            "PUT /me/player/volume?volume_percent=42&device_id=phone")) {
                if (calls.stream().noneMatch(c -> c.startsWith(expected))) {
                    throw new AssertionError("Comando não foi enviado ao celular: " + expected);
                }
            }
            SpotifyApi.NowPlaying playing = api.nowPlaying();
            if (!playing.title().equals("Test Track")
                    || !playing.artist().equals("Test Artist")
                    || playing.duration() != 180000
                    || playing.progress() != 12345
                    || !playing.device().equals("TEST-PHONE")
                    || playing.imageUrl().isBlank()) {
                throw new AssertionError("Estado real do player incorreto");
            }
            api.transfer(phone);
            if (calls.stream()
                    .noneMatch(
                            c ->
                                    c.startsWith("PUT /me/player ")
                                            && c.contains("phone")
                                            && c.contains("\"play\":true"))) {
                throw new AssertionError("Transferência não usou aparelho escolhido");
            }
            api = new SpotifyApi(config, base, base.resolve("token"));
            if (!api.remoteTarget() || !api.targetName().equals("TEST-PHONE")) {
                throw new AssertionError("Destino não persistiu");
            }
            phoneId.set("phone-new");
            api.resume();
            if (calls.stream()
                    .noneMatch(c -> c.startsWith("PUT /me/player/play?device_id=phone-new"))) {
                throw new AssertionError("ID alterado do celular não foi recuperado");
            }
            supportVolume.set(false);
            api = new SpotifyApi(config, base, base.resolve("token"));
            try {
                api.volume(2);
                throw new AssertionError("Volume sem suporte foi enviado");
            } catch (IllegalStateException expected) {
                if (!expected.getMessage().contains("não permite")) {
                    throw expected;
                }
            }
            available.set(false);
            session.set(false);
            api = new SpotifyApi(config, base, base.resolve("token"));
            api.launcher(
                    () -> {
                        throw new AssertionError("Celular ausente abriu PC");
                    });
            try {
                api.resume();
                throw new AssertionError("Celular indisponível não foi informado");
            } catch (IllegalStateException expected) {
                if (!expected.getMessage().contains("não está disponível")) {
                    throw expected;
                }
            }
            if (api.nowPlaying() != null) {
                throw new AssertionError("Player vazio inventou faixa");
            }
            try {
                api.selectDevice(
                        new SpotifyApi.Device(
                                "restricted", "Restrito", "Speaker", false, true, false, null));
                throw new AssertionError("Aparelho restrito foi aceito");
            } catch (IllegalStateException expected) {
            }
            api.useComputer();
            if (api.remoteTarget() || !api.targetName().equals("TEST-PC")) {
                throw new AssertionError("Não voltou ao computador");
            }
            System.out.println(
                    "Spotify Connect verificado: celular, transferência, destino persistente, ID renovado, limites de volume, aparelho offline e player ao vivo.");
        } finally {
            server.stop(0);
            Files.deleteIfExists(folder.resolve("playback.properties"));
            Files.deleteIfExists(config.resolveSibling(config.getFileName() + ".secrets"));
            Files.deleteIfExists(config);
            Files.deleteIfExists(folder);
        }
    }
}

package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Recuperação sem abrir o Spotify real nem usar a conta do usuário. */
final class RecoverySelfTest {
    static void verify() throws Exception {
        AtomicBoolean session = new AtomicBoolean(false),
                available = new AtomicBoolean(true),
                lostQueue = new AtomicBoolean(false),
                denied = new AtomicBoolean(false);
        AtomicBoolean restriction = new AtomicBoolean(false);
        AtomicInteger offers = new AtomicInteger();
        AtomicBoolean volumeNeedsSession = new AtomicBoolean(false);
        AtomicInteger launches = new AtomicInteger();
        List<String> calls = new ArrayList<>();
        String device =
                "{\"type\":\"Computer\",\"name\":\"TEST-PC\",\"id\":\"test\",\"volume_percent\":55,\"supports_volume\":true}";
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
                    int code = 204;
                    String body = "";
                    if (path.equals("/token")) {
                        code = 200;
                        body = "{\"access_token\":\"fake\",\"expires_in\":3600}";
                    } else if (path.startsWith("/me/playlists?")) {
                        code = 200;
                        body =
                                path.contains("offset=0")
                                        ? "{\"items\":[{\"uri\":\"spotify:playlist:37i9dQZF1DXcBWIGoYBM5M\",\"name\":\"Minha playlist\",\"owner\":{\"display_name\":\"DZ\"}},null,{\"uri\":\"https://attacker.example/playlist\"}],\"next\":\"https://attacker.example/steal-token\"}"
                                        : "{\"items\":[{\"uri\":\"spotify:playlist:0123456789ABCDEFGHIJKL\",\"name\":\"Outra playlist\",\"owner\":null}],\"next\":null}";
                    } else if (path.equals("/me/player") && method.equals("GET") && session.get()) {
                        code = 200;
                        body =
                                "{\"is_playing\":false,\"progress_ms\":12345,\"context\":{\"uri\":\"spotify:playlist:list\"},\"item\":{\"uri\":\"spotify:track:last\"},\"device\":"
                                        + device
                                        + "}";
                    } else if (path.equals("/me/player/devices")) {
                        code = 200;
                        body =
                                "{\"devices\":"
                                        + (available.get() ? "[" + device + "]" : "[]")
                                        + "}";
                    } else if (path.startsWith("/me/player/play?")) {
                        if (denied.get()) {
                            code = 403;
                            if (restriction.get()) {
                                body =
                                        "{\"error\":{\"status\":403,\"message\":\"Player command failed: Restriction violated\"}}";
                            }
                        } else if (lostQueue.get() && input.isBlank()) {
                            code = 404;
                        } else {
                            session.set(true);
                            lostQueue.set(false);
                        }
                    } else if (path.startsWith("/me/player/recently-played")) {
                        code = 200;
                        body = "{\"items\":[{\"track\":{\"uri\":\"spotify:track:history\"}}]}";
                    } else if (path.contains("volume_percent")
                            && volumeNeedsSession.get()
                            && !session.get()) {
                        code = 404;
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
        Path folder = Files.createTempDirectory("spotify-recovery-test-"),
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
                        launches.incrementAndGet();
                        available.set(true);
                    });
            // Ausência de sessão depois de muito tempo: retomar, sem pedir música manual.
            api.clicks(1);
            if (!session.get() || launches.get() != 0) {
                throw new AssertionError("Não retomou sessão inativa");
            }
            // Volume sem reprodução ativa não deve iniciar música.
            session.set(false);
            api.volume(2);
            if (session.get()) {
                throw new AssertionError("Volume iniciou reprodução");
            }
            volumeNeedsSession.set(true);
            calls.clear();
            api.volume(2);
            api.clicks(1);
            if (calls.stream().filter(c -> c.contains("volume_percent=59")).count() != 2) {
                throw new AssertionError("Volume pendente não foi aplicado ao retomar");
            }
            volumeNeedsSession.set(false);
            // Spotify fechado: abre uma vez e retoma quando o dispositivo surge.
            session.set(false);
            available.set(false);
            api = new SpotifyApi(config, base, base.resolve("token"));
            api.launcher(
                    () -> {
                        launches.incrementAndGet();
                        available.set(true);
                    });
            api.clicks(1);
            if (!session.get() || launches.get() != 1) {
                throw new AssertionError("Não abriu e retomou Spotify fechado");
            }
            // Memoriza faixa/posição; uma nova instância restaura após perda da fila.
            api.rememberPlayback();
            session.set(false);
            lostQueue.set(true);
            calls.clear();
            api = new SpotifyApi(config, base, base.resolve("token"));
            api.clicks(1);
            if (calls.stream()
                    .noneMatch(
                            c ->
                                    c.contains("spotify:playlist:list")
                                            && c.contains("spotify:track:last")
                                            && c.contains("12345"))) {
                throw new AssertionError("Não restaurou faixa/contexto/posição persistidos");
            }
            // Sem memória local: busca a última faixa no histórico autorizado.
            Files.delete(folder.resolve("playback.properties"));
            session.set(false);
            lostQueue.set(true);
            calls.clear();
            api = new SpotifyApi(config, base, base.resolve("token"));
            api.clicks(1);
            if (calls.stream().noneMatch(c -> c.contains("spotify:track:history"))) {
                throw new AssertionError("Histórico não restaurou última faixa");
            }
            // Erro de permissão não dispara tentativa de abrir app ou restauração.
            denied.set(true);
            session.set(false);
            calls.clear();
            api = new SpotifyApi(config, base, base.resolve("token"));
            try {
                api.clicks(1);
                throw new AssertionError("Permissão recusada foi ignorada");
            } catch (SpotifyApi.ApiError ex) {
                if (ex.status != 403) {
                    throw ex;
                }
            }
            if (calls.stream().anyMatch(c -> c.contains("recently-played"))) {
                throw new AssertionError("Falha de permissão foi tratada como perda de sessão");
            }
            api.queueUnavailable(offers::incrementAndGet);
            restriction.set(true);
            try {
                api.clicks(1);
                throw new AssertionError("Restrição ignorada");
            } catch (SpotifyApi.ApiError ex) {
                if (!ex.playbackRestriction) {
                    throw ex;
                }
            }
            if (offers.get() != 1 || calls.stream().anyMatch(c -> c.contains("context_uri"))) {
                throw new AssertionError("Playlist iniciou sem confirmação ou pergunta ausente");
            }
            String playlist = "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M";
            for (String invalid :
                    List.of(
                            "https://attacker.example/playlist/37i9dQZF1DXcBWIGoYBM5M",
                            "https://open.spotify.com.attacker.example/playlist/37i9dQZF1DXcBWIGoYBM5M",
                            "https://attacker@open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M",
                            "file:///C:/test.exe",
                            "spotify:track:37i9dQZF1DXcBWIGoYBM5M",
                            "spotify:playlist:bad",
                            "https://open.spotify.com:443/playlist/37i9dQZF1DXcBWIGoYBM5M")) {
                try {
                    SpotifyApi.playlistUri(invalid);
                    throw new AssertionError("Link perigoso aceito");
                } catch (IllegalArgumentException expected) {
                }
            }
            if (!SpotifyApi.playlistUri(
                            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=test")
                    .equals(playlist)) {
                throw new AssertionError("Link válido rejeitado");
            }
            denied.set(false);
            calls.clear();
            api.startPlaylist(playlist);
            if (!session.get()
                    || calls.stream()
                            .noneMatch(
                                    c ->
                                            c.contains("device_id=test")
                                                    && c.contains(
                                                            "\"context_uri\":\"" + playlist + "\""))
                    || !new SpotifyApi(config, base, base.resolve("token"))
                            .recoveryPlaylist()
                            .equals(playlist)) {
                throw new AssertionError(
                        "Playlist não iniciou no aparelho selecionado ou não foi lembrada");
            }
            calls.clear();
            var page = api.playlists(0);
            if (page.items().size() != 1
                    || !page.items().get(0).name().equals("Minha playlist")
                    || !page.items().get(0).owner().equals("DZ")
                    || page.nextOffset() != 50) {
                throw new AssertionError("Lista de playlists inválida");
            }
            var last = api.playlists(page.nextOffset());
            if (last.items().size() != 1
                    || last.nextOffset() != null
                    || calls.stream()
                            .noneMatch(c -> c.startsWith("GET /me/playlists?limit=50&offset=50"))) {
                throw new AssertionError("Paginação incorreta");
            }
            try {
                api.playlists(-1);
                throw new AssertionError("Página negativa aceita");
            } catch (IllegalArgumentException expected) {
            }
            try {
                api.playlists(100001);
                throw new AssertionError("Página exagerada aceita");
            } catch (IllegalArgumentException expected) {
            }
            System.out.println(
                    "Recuperação verificada: sessão inativa, volume sem tocar, app fechado, faixa/posição persistidas, histórico e erro de permissão.");
        } finally {
            server.stop(0);
            Files.deleteIfExists(folder.resolve("playback.properties"));
            Files.deleteIfExists(config.resolveSibling(config.getFileName() + ".secrets"));
            Files.deleteIfExists(config);
            Files.deleteIfExists(folder);
        }
    }
}

package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import javax.swing.*;

/** Não usa conta real nem modifica preferências do usuário. */
final class PlayerRoutingSelfTest {
    private static Object field(Object object, String name) throws Exception {
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }

    static void verify() throws Exception {
        PlayerRouting.verify();
        Path dir = Files.createTempDirectory("knoob-routing-");
        AtomicReference<String> plan = new AtomicReference<>("premium");
        java.util.List<String> calls = new CopyOnWriteArrayList<>();
        ExecutorService requests = Executors.newCachedThreadPool();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(requests);
        server.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().toString();
                    calls.add(exchange.getRequestMethod() + " " + path);
                    String body =
                            path.equals("/token")
                                    ? "{\"access_token\":\"fixture\",\"expires_in\":3600,\"scope\":\"user-read-private user-read-playback-state user-modify-playback-state\"}"
                                    : path.equals("/me")
                                            ? "{\"display_name\":\"Perfil oficial\",\"product\":\""
                                                    + plan.get()
                                                    + "\"}"
                                            : path.equals("/me/player")
                                                    ? "{\"is_playing\":true,\"device\":{\"id\":\"fixture\",\"type\":\"Computer\",\"name\":\"TEST-PC\",\"supports_volume\":true,\"volume_percent\":55}}"
                                                    : "";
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
        server.start();
        PlayersPanel[] players = {null};
        ControlPanel[] panel = {null};
        try {
            SecureFiles.privateDirectory(dir);
            Path config = dir.resolve("fixture.properties");
            Properties properties = new Properties();
            properties.setProperty("refresh_token", "fixture");
            properties.setProperty("client_id", "fixture");
            properties.setProperty("device_name", "TEST-PC");
            try (var out = Files.newOutputStream(config)) {
                properties.store(out, "fixture");
            }
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            SpotifyApi api = new SpotifyApi(config, base, base.resolve("token"));
            api.launcher(() -> {});
            AppAccess.resume();
            ControlMode.restore("Local: fixture");
            CountDownLatch premium = new CountDownLatch(1);
            AtomicInteger changes = new AtomicInteger();
            SwingUtilities.invokeAndWait(
                    () ->
                            players[0] =
                                    new PlayersPanel(
                                            api,
                                            () -> {
                                                changes.incrementAndGet();
                                                premium.countDown();
                                            },
                                            (local, account, ticket) ->
                                                    AppAccess.replace(
                                                            ticket,
                                                            () ->
                                                                    ControlMode.restore(
                                                                            ControlMode.session(
                                                                                    local,
                                                                                    account))),
                                            () -> {}));
            Method choose =
                    PlayersPanel.class.getDeclaredMethod("choose", LocalPlayers.Player.class);
            choose.setAccessible(true);
            SwingUtilities.invokeAndWait(
                    () -> {
                        try {
                            choose.invoke(players[0], PlayerProfile.spotifyPlayer());
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            if (!premium.await(8, TimeUnit.SECONDS) || ControlMode.local()) {
                throw new AssertionError("Selecionar Spotify Premium não manteve API");
            }
            ControlMode.volume(api, 2);
            if (calls.stream()
                    .noneMatch(
                            call -> call.startsWith("PUT /me/player/volume?volume_percent=57"))) {
                throw new AssertionError("Volume não chegou à API oficial");
            }
            SwingUtilities.invokeAndWait(
                    () -> {
                        try {
                            panel[0] =
                                    new ControlPanel(
                                            api, null, requests, requests, () -> {}, () -> {},
                                            v -> {}, v -> {}, () -> 2);
                            AccountProfilePanel account =
                                    (AccountProfilePanel) field(panel[0], "profilePanel");
                            account.showProfile(
                                    new SpotifyApi.Profile("Perfil oficial", "premium", "", ""),
                                    null);
                            BufferedImage photo =
                                    new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
                            String name = "Novo nome <html> & seguro";
                            PlayerProfile.saveAt(
                                    PlayerProfile.spotifyPlayer(),
                                    new PlayerProfile.Identity(name, "Meu Spotify", photo),
                                    dir.resolve("profile.properties"),
                                    dir.resolve("profile.png"));
                            panel[0].syncControls();
                            JLabel header = (JLabel) field(panel[0], "headerIdentity");
                            ProfileAvatar avatar = (ProfileAvatar) field(panel[0], "headerAvatar");
                            if (!header.getText().contains(UiKit.escape(name))
                                    || field(avatar, "photo") != photo
                                    || ControlMode.local()) {
                                throw new AssertionError(
                                        "Salvar perfil não atualizou nome/foto imediatamente, ou alterou controle da API");
                            }
                            account.showProfile(
                                    new SpotifyApi.Profile(
                                            "Perfil oficial atualizado", "premium", "", ""),
                                    new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB));
                            if (!header.getText().contains(UiKit.escape(name))
                                    || field(avatar, "photo") != photo) {
                                throw new AssertionError(
                                        "Consulta de perfil oficial apagou personalização");
                            }
                            panel[0].dispose();
                            panel[0] = null;
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            plan.set("free");
            int previous = changes.get();
            SwingUtilities.invokeAndWait(
                    () -> {
                        try {
                            choose.invoke(players[0], PlayerProfile.spotifyPlayer());
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (changes.get() == previous && System.nanoTime() < until) {
                Thread.sleep(20);
            }
            if (changes.get() == previous || !ControlMode.local()) {
                throw new AssertionError("Conta Free não usou caminho local");
            }
            long stale = AppAccess.ticket();
            AppAccess.logout();
            AtomicBoolean wrote = new AtomicBoolean();
            try {
                AppAccess.replace(stale, () -> wrote.set(true));
                throw new AssertionError("Rota alterada após logout");
            } catch (IllegalStateException expected) {
            }
            if (wrote.get()) {
                throw new AssertionError("Sessão encerrada gravou rota");
            }
            System.out.println(
                    "Roteamento integrado: seleção Premium, volume no endpoint oficial, Free local, logout e atualização imediata de nome/foto sem alterar autorização verificados.");
        } finally {
            SwingUtilities.invokeAndWait(
                    () -> {
                        if (players[0] != null) {
                            players[0].close();
                        }
                        if (panel[0] != null) {
                            panel[0].dispose();
                        }
                    });
            PlayerProfile.display(null);
            LocalPlayers.clear();
            server.stop(0);
            requests.shutdownNow();
            try (var paths = Files.list(dir)) {
                for (Path path : paths.toList()) {
                    Files.deleteIfExists(path);
                }
            }
            Files.deleteIfExists(dir);
        }
    }
}

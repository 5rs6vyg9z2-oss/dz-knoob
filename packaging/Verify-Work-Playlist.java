package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import javax.imageio.ImageIO;
import javax.swing.*;

class VerifyWorkPlaylist {
    public static void main(String[] args) throws Exception {
        if (Files.exists(Path.of("config"))) {
            throw new IllegalStateException("Pasta de teste deve estar vazia");
        }
        AppAccess.resume();
        KnobSettings.load();
        String uri = "spotify:playlist:0123456789ABCDEFGHIJKL";
        KnobSettings.workPlaylist("Night Drive", uri);
        KnobSettings.load();
        if (!uri.equals(KnobSettings.workPlaylist())) {
            throw new AssertionError("Preferência não persistiu");
        }
        for (String bad :
                new String[] {
                    "file:///C:/bad",
                    "https://evil.example/playlist/0123456789ABCDEFGHIJKL",
                    "spotify:playlist:abc;cmd",
                    "https://open.spotify.com@evil.example/playlist/0123456789ABCDEFGHIJKL"
                }) {
            try {
                KnobSettings.workPlaylist("Erro", bad);
                throw new AssertionError("Link hostil aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        if (!KnobSettings.workPlaylistName().equals("Night Drive")) {
            throw new AssertionError("Falha alterou preferência");
        }
        AtomicInteger plays = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().getPath();
                    String response;
                    if (path.endsWith("/devices")) {
                        response =
                                "{\"devices\":[{\"id\":\"fixture\",\"name\":\"Test\",\"type\":\"Computer\"}]}";
                    } else if (path.endsWith("/play")) {
                        plays.incrementAndGet();
                        body.set(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        java.nio.charset.StandardCharsets.UTF_8));
                        exchange.sendResponseHeaders(204, -1);
                        exchange.close();
                        return;
                    } else {
                        response = "{\"items\":[],\"next\":null}";
                    }
                    byte[] bytes = response.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                    exchange.close();
                });
        server.start();
        SpotifyApi api =
                new SpotifyApi(
                        Path.of("fixture.properties"),
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"),
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/token"));
        for (String key : new String[] {"access", "refreshToken", "expires"}) {
            var field = SpotifyApi.class.getDeclaredField(key);
            field.setAccessible(true);
            field.set(api, key.equals("expires") ? Long.MAX_VALUE : "fixture-token");
        }
        var preferences = SpotifyApi.class.getDeclaredField("settings");
        preferences.setAccessible(true);
        ((java.util.Properties) preferences.get(api)).setProperty("target_name", "Test");
        ((java.util.Properties) preferences.get(api)).setProperty("target_type", "Computer");
        var effective = Main.class.getDeclaredField("effectiveName");
        effective.setAccessible(true);
        effective.set(null, "Trabalho");
        SwingUtilities.invokeAndWait(() -> WorkMode.request(api));
        var wf = WorkMode.class.getDeclaredField("worker");
        wf.setAccessible(true);
        ExecutorService work = (ExecutorService) wf.get(null);
        work.submit(() -> {}).get(10, TimeUnit.SECONDS);
        if (plays.get() != 1 || !body.get().contains(uri)) {
            throw new AssertionError("Não iniciou a playlist exata");
        }
        CountDownLatch waiting = new CountDownLatch(1), release = new CountDownLatch(1);
        work.submit(
                () -> {
                    waiting.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException ignored) {
                    }
                });
        waiting.await();
        SwingUtilities.invokeAndWait(() -> WorkMode.request(api));
        effective.set(null, "Música");
        release.countDown();
        work.submit(() -> {}).get(10, TimeUnit.SECONDS);
        if (plays.get() != 1) {
            throw new AssertionError("Pedido antigo tocou após sair de Trabalho");
        }
        ExecutorService executor = Executors.newSingleThreadExecutor();
        SwingUtilities.invokeAndWait(
                () -> {
                    try {
                        ControlPanel panel =
                                new ControlPanel(
                                        api, null, executor, executor, () -> {}, () -> {}, v -> {},
                                        v -> {}, () -> 2);
                        WorkPlaylistPanel preference = new WorkPlaylistPanel(panel, api, executor);
                        preference.setSize(680, 220);
                        preference.doLayout();
                        for (Component c : preference.getComponents()) {
                            if (c instanceof Container container) {
                                container.doLayout();
                                for (Component nested : container.getComponents()) {
                                    if (nested instanceof Container box) {
                                        box.doLayout();
                                    }
                                }
                            }
                        }
                        BufferedImage image =
                                new BufferedImage(680, 220, BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = image.createGraphics();
                        g.setColor(UiKit.bg());
                        g.fillRect(0, 0, 680, 220);
                        preference.printAll(g);
                        g.dispose();
                        ImageIO.write(image, "png", Path.of("work-playlist.png").toFile());
                        panel.dispose();
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                });
        AppAccess.logout();
        effective.set(null, "Trabalho");
        SwingUtilities.invokeAndWait(() -> WorkMode.request(api));
        work.submit(() -> {}).get(10, TimeUnit.SECONDS);
        if (plays.get() != 1) {
            throw new AssertionError("Logout permitiu reprodução");
        }
        executor.shutdownNow();
        server.stop(0);
        System.out.println(
                "WORK_PLAYLIST_OK: persistência, playlist exata, cancelamento por modo, logout e links hostis verificados.");
        System.exit(0);
    }
}

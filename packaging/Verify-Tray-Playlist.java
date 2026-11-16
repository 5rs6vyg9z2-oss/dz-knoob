package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.awt.*;
import java.awt.event.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import javax.swing.*;

class VerifyTrayPlaylist {
    static Field field(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    static Component find(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof PlaylistLibrary) {
                return child;
            }
            if (child instanceof Container box) {
                var result = find(box);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    static void click(JDialog dialog) throws Exception {
        PlaylistLibrary library = (PlaylistLibrary) find(dialog);
        JList<?> list = (JList<?>) field(PlaylistLibrary.class, "list").get(library);
        Rectangle bounds = list.getCellBounds(0, 0);
        list.dispatchEvent(
                new MouseEvent(
                        list,
                        MouseEvent.MOUSE_CLICKED,
                        System.currentTimeMillis(),
                        0,
                        bounds.x + bounds.width / 2,
                        bounds.y + bounds.height / 2,
                        1,
                        false,
                        MouseEvent.BUTTON1));
    }

    public static void main(String[] args) throws Exception {
        if (Files.exists(Path.of("config"))) {
            throw new IllegalStateException("Use uma pasta vazia");
        }
        AppAccess.resume();
        AtomicInteger plays = new AtomicInteger();
        AtomicReference<String> sent = new AtomicReference<>();
        String uri = "spotify:playlist:0123456789ABCDEFGHIJKL";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().getPath();
                    String response;
                    if (path.endsWith("devices")) {
                        response =
                                "{\"devices\":[{\"id\":\"fixture\",\"name\":\"Test\",\"type\":\"Computer\"}]}";
                    } else if (path.endsWith("play")) {
                        plays.incrementAndGet();
                        sent.set(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        java.nio.charset.StandardCharsets.UTF_8));
                        exchange.sendResponseHeaders(204, -1);
                        exchange.close();
                        return;
                    } else {
                        response =
                                "{\"items\":[{\"name\":\"Night Drive\",\"owner\":{\"display_name\":\"Teste\"},\"uri\":\""
                                        + uri
                                        + "\"}],\"next\":null}";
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
            field(SpotifyApi.class, key).set(api, key.equals("expires") ? Long.MAX_VALUE : "test");
        }
        java.util.Properties settings =
                (java.util.Properties) field(SpotifyApi.class, "settings").get(api);
        settings.setProperty("target_name", "Test");
        settings.setProperty("target_type", "Computer");
        field(Main.class, "effectiveName").set(null, "Música");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        ControlPanel[] panel = new ControlPanel[1];
        PlaylistRecovery recovery = new PlaylistRecovery();
        SwingUtilities.invokeAndWait(
                () ->
                        panel[0] =
                                new ControlPanel(
                                        api, null, worker, worker, () -> {}, () -> {}, v -> {},
                                        v -> {}, () -> 2));
        for (int run = 0; run < 2; run++) {
            SwingUtilities.invokeAndWait(
                    () -> {
                        recovery.returnedToMusic(panel[0], api, worker);
                        try {
                            JDialog immediate =
                                    (JDialog) field(PlaylistRecovery.class, "dialog").get(recovery);
                            if (immediate == null || !immediate.isVisible()) {
                                throw new AssertionError(
                                        "Popup não abriu na mesma rodada da interface");
                            }
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            SwingUtilities.invokeAndWait(() -> {});
            JDialog dialog = (JDialog) field(PlaylistRecovery.class, "dialog").get(recovery);
            if (!dialog.isVisible()
                    || panel[0].isVisible()
                    || dialog.getOwner() == panel[0]
                    || !dialog.isAlwaysOnTop()) {
                throw new AssertionError("Popup depende da janela principal");
            }
            worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(
                    () -> {
                        try {
                            PlaylistLibrary library = (PlaylistLibrary) find(dialog);
                            ((JList<?>) field(PlaylistLibrary.class, "list").get(library))
                                    .setSelectedIndex(0);
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            if (plays.get() != run) {
                throw new AssertionError("Navegação disparou música");
            }
            CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
            worker.submit(
                    () -> {
                        entered.countDown();
                        try {
                            release.await();
                        } catch (InterruptedException ignored) {
                        }
                    });
            entered.await();
            SwingUtilities.invokeAndWait(
                    () -> {
                        try {
                            click(dialog);
                            if (dialog.isDisplayable() || panel[0].isVisible()) {
                                throw new AssertionError("Escolha não fechou imediatamente");
                            }
                            if (runIndex.get() == 1) {
                                recovery.profileChanged("Jogos");
                                field(Main.class, "effectiveName").set(null, "Jogos");
                            }
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            release.countDown();
            worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(() -> {});
            if (plays.get() != 1 || !sent.get().contains(uri)) {
                throw new AssertionError("Reprodução/cancelamento incorreto");
            }
            runIndex.incrementAndGet();
        }
        SwingUtilities.invokeAndWait(
                () -> {
                    for (Window window : Window.getWindows()) {
                        window.dispose();
                    }
                });
        worker.shutdownNow();
        server.stop(0);
        System.out.println(
                "TRAY_PLAYLIST_OK: popup com painel oculto, clique único, fechamento imediato, playlist exata e cancelamento de pedido antigo.");
        System.exit(0);
    }

    static AtomicInteger runIndex = new AtomicInteger();
}

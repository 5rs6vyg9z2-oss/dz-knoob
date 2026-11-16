package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.awt.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import javax.swing.*;

class VerifyDeviceMonitor {
    static void set(SpotifyApi a, String n, Object v) throws Exception {
        Field f = SpotifyApi.class.getDeclaredField(n);
        f.setAccessible(true);
        f.set(a, v);
    }

    static JDialog popup() {
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog d
                    && d.isVisible()
                    && d.getTitle().equals("Spotify em outro dispositivo")) {
                return d;
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        AppAccess.resume();
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> id = new AtomicReference<>("pc");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                e -> {
                    calls.incrementAndGet();
                    String d = id.get();
                    byte[] b =
                            ("{\"is_playing\":false,\"device\":{\"id\":\""
                                            + d
                                            + "\",\"name\":\""
                                            + (d.equals("pc")
                                                    ? System.getenv("COMPUTERNAME")
                                                    : "Celular")
                                            + "\",\"type\":\""
                                            + (d.equals("pc") ? "Computer" : "Smartphone")
                                            + "\"}}")
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    e.sendResponseHeaders(200, b.length);
                    e.getResponseBody().write(b);
                    e.close();
                });
        server.start();
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        SpotifyApi api = new SpotifyApi(Path.of("fixture.properties"), base, base.resolve("token"));
        set(api, "access", "fixture");
        set(api, "refreshToken", "fixture");
        set(api, "expires", Long.MAX_VALUE);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        ControlPanel[] panel = {null};
        SwingUtilities.invokeAndWait(
                () ->
                        panel[0] =
                                new ControlPanel(
                                        api, null, worker, worker, () -> {}, () -> {}, v -> {},
                                        v -> {}, () -> 2));
        api.deviceObserver(d -> StartupDevicePrompt.observed(panel[0], api, worker, d));
        api.observeDevice();
        SwingUtilities.invokeAndWait(() -> {});
        if (popup() != null) {
            throw new AssertionError("PC inicial");
        }
        id.set("phone");
        api.observeDevice();
        if (calls.get() != 1) {
            throw new AssertionError("Consulta redundante");
        }
        Thread.sleep(30050);
        long started = System.nanoTime();
        api.observeDevice();
        SwingUtilities.invokeAndWait(() -> {});
        JDialog d = popup();
        if (d == null || !d.isAlwaysOnTop() || panel[0].isVisible() || calls.get() != 2) {
            throw new AssertionError("Mudança não detectada");
        }
        System.out.println(
                "DEVICE_MONITOR_OK: mudança pausada detectada, cache pausado limitado a 30s, popup na bandeja; resposta até janela="
                        + (System.nanoTime() - started) / 1000000
                        + "ms");
        SwingUtilities.invokeAndWait(
                () -> {
                    for (Window w : Window.getWindows()) {
                        w.dispose();
                    }
                });
        worker.shutdownNow();
        server.stop(0);
        System.exit(0);
    }
}

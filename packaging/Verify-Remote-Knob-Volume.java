package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.atomic.*;

class VerifyRemoteKnobVolume {
    static void set(Object obj, String name, Object value) throws Exception {
        Field f = SpotifyApi.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(obj, value);
    }

    public static void main(String[] args) throws Exception {
        AppAccess.resume();
        ControlMode.restore("Premium: teste");
        AtomicInteger volume = new AtomicInteger(40), writes = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                e -> {
                    String device =
                            "{\"id\":\"remote\",\"name\":\"Celular\",\"type\":\"Smartphone\",\"is_active\":true,\"supports_volume\":true,\"volume_percent\":"
                                    + volume.get()
                                    + "}";
                    String path = e.getRequestURI().getPath();
                    if (e.getRequestMethod().equals("PUT")) {
                        String query = e.getRequestURI().getQuery();
                        if (!query.contains("device_id=remote")) {
                            throw new AssertionError("Destino errado");
                        }
                        volume.set(
                                Integer.parseInt(query.split("volume_percent=")[1].split("&")[0]));
                        writes.incrementAndGet();
                        e.sendResponseHeaders(204, -1);
                    } else {
                        String body =
                                path.endsWith("devices")
                                        ? "{\"devices\":[" + device + "]}"
                                        : "{\"device\":" + device + ",\"is_playing\":true}";
                        byte[] bytes = body.getBytes();
                        e.sendResponseHeaders(200, bytes.length);
                        e.getResponseBody().write(bytes);
                    }
                    e.close();
                });
        server.start();
        try {
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            SpotifyApi api = new SpotifyApi(Path.of("account.properties"), base, base);
            set(api, "access", "fixture");
            set(api, "refreshToken", "fixture");
            set(api, "expires", System.currentTimeMillis() + 600000);
            api.selectDevice(
                    new SpotifyApi.Device(
                            "remote", "Celular", "Smartphone", true, false, true, 40));
            var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
            VolumePanel[] widget = new VolumePanel[1];
            javax.swing.SwingUtilities.invokeAndWait(
                    () ->
                            widget[0] =
                                    new VolumePanel(
                                            api, executor, () -> 2, (message, error) -> {}));
            AtomicInteger confirmed = new AtomicInteger();
            api.volumeFeedback(
                    (status, ticket) -> {
                        if (ticket != AppAccess.generation()) {
                            throw new AssertionError("Sessão errada");
                        }
                        confirmed.set(status.percent());
                        widget[0].confirmed(status, ticket);
                    });
            ControlMode.volume(api, 2);
            ControlMode.volume(api, -1);
            if (volume.get() != 41 || writes.get() != 2 || confirmed.get() != 41) {
                throw new AssertionError("Giro incorreto");
            }
            javax.swing.SwingUtilities.invokeAndWait(() -> {});
            Field sf = VolumePanel.class.getDeclaredField("slider");
            sf.setAccessible(true);
            if (((javax.swing.JSlider) sf.get(widget[0])).getValue() != 41) {
                throw new AssertionError("Barra não acompanhou o giro");
            }
            widget[0].close();
            executor.shutdownNow();
            SpotifyApi.VolumeStatus status = api.volumeStatus();
            if (!status.id().equals("remote") || status.percent() != 41) {
                throw new AssertionError("Widget desatualizado");
            }
            System.out.println(
                    "REMOTE_KNOB_VOLUME_OK: giros +/- enviados ao celular selecionado e leitura do widget sincronizada.");
        } finally {
            server.stop(0);
        }
    }
}

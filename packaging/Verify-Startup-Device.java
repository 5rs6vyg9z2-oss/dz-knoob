package pessoal.spotify;

import java.awt.*;
import java.awt.image.*;
import java.nio.file.*;
import java.util.concurrent.*;

import javax.imageio.*;
import javax.swing.*;

class VerifyStartupDevice {
    public static void main(String[] args) throws Exception {
        AppAccess.resume();
        SpotifyApi.Device
                phone =
                        new SpotifyApi.Device(
                                "phone",
                                "Celular de teste",
                                "Smartphone",
                                true,
                                false,
                                false,
                                null),
                pc = new SpotifyApi.Device("pc", "DESKTOP", "Computer", true, false, true, 40);
        if (!StartupDevicePrompt.remote(phone, "DESKTOP")
                || StartupDevicePrompt.remote(pc, "desktop")
                || StartupDevicePrompt.remote(null, "DESKTOP")
                || !StartupDevicePrompt.remote(
                        new SpotifyApi.Device(
                                "other", "Outro PC", "Computer", true, false, true, 40),
                        "DESKTOP")) {
            throw new AssertionError("Identificação errada");
        }
        ExecutorService worker = Executors.newSingleThreadExecutor();
        SwingUtilities.invokeAndWait(
                () -> {
                    ControlPanel panel = null;
                    try {
                        SpotifyApi api = new SpotifyApi(Path.of("account.properties"));
                        panel =
                                new ControlPanel(
                                        api, null, worker, worker, () -> {}, () -> {}, v -> {},
                                        v -> {}, () -> 2);
                        StartupDevicePrompt.show(panel, api, worker, phone, AppAccess.ticket());
                        for (Window window : Window.getWindows()) {
                            if (window instanceof JDialog dialog
                                    && dialog.isVisible()
                                    && dialog.getTitle().equals("Spotify em outro dispositivo")) {
                                if (dialog.getOwner() == panel
                                        || !dialog.isAlwaysOnTop()
                                        || panel.isVisible()) {
                                    throw new AssertionError("Popup depende do painel principal");
                                }
                                dialog.validate();
                                BufferedImage image =
                                        new BufferedImage(
                                                dialog.getWidth(),
                                                dialog.getHeight(),
                                                BufferedImage.TYPE_INT_RGB);
                                Graphics2D g = image.createGraphics();
                                dialog.getContentPane().printAll(g);
                                g.dispose();
                                ImageIO.write(
                                        image,
                                        "png",
                                        Path.of("startup-device-preview.png").toFile());
                            }
                        }
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    } finally {
                        for (Window window : Window.getWindows()) {
                            window.dispose();
                        }
                        if (panel != null) {
                            panel.dispose();
                        }
                    }
                });
        worker.shutdownNow();
        System.out.println(
                "STARTUP_DEVICE_OK: mesmo PC, celular, outro PC, reprodução ausente e janela padronizada.");
        System.exit(0);
    }
}

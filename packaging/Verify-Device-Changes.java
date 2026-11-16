package pessoal.spotify;

import java.awt.*;
import java.nio.file.*;
import java.util.concurrent.*;

import javax.swing.*;

class VerifyDeviceChanges {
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

    static void drain() throws Exception {
        SwingUtilities.invokeAndWait(() -> {});
    }

    public static void main(String[] args) throws Exception {
        AppAccess.resume();
        SpotifyApi api = new SpotifyApi(Path.of("fixture.properties"));
        ExecutorService worker = Executors.newSingleThreadExecutor();
        ControlPanel[] panel = {null};
        SwingUtilities.invokeAndWait(
                () ->
                        panel[0] =
                                new ControlPanel(
                                        api, null, worker, worker, () -> {}, () -> {}, v -> {},
                                        v -> {}, () -> 2));
        var pc = new SpotifyApi.Device("pc", api.deviceName(), "Computer", true, false, true, 40);
        var phone = new SpotifyApi.Device("phone", "Celular", "Smartphone", true, false, true, 50);
        var speaker = new SpotifyApi.Device("speaker", "Sala", "Speaker", true, false, true, 60);
        StartupDevicePrompt.observed(panel[0], api, worker, pc);
        drain();
        if (popup() != null) {
            throw new AssertionError("Avisou PC inicial");
        }
        StartupDevicePrompt.observed(panel[0], api, worker, phone);
        drain();
        JDialog first = popup();
        if (first == null
                || !first.isAlwaysOnTop()
                || first.getOwner() == panel[0]
                || panel[0].isVisible()) {
            throw new AssertionError("Aviso remoto oculto");
        }
        StartupDevicePrompt.observed(panel[0], api, worker, phone);
        drain();
        if (popup() != first) {
            throw new AssertionError("Duplicou aviso");
        }
        SwingUtilities.invokeAndWait(first::dispose);
        StartupDevicePrompt.observed(panel[0], api, worker, phone);
        drain();
        if (popup() != null) {
            throw new AssertionError("Repetiu após dispensar");
        }
        StartupDevicePrompt.observed(panel[0], api, worker, speaker);
        drain();
        JDialog second = popup();
        if (second == null) {
            throw new AssertionError("Ignorou segunda mudança");
        }
        StartupDevicePrompt.observed(panel[0], api, worker, pc);
        drain();
        if (second.isDisplayable() || popup() == null) {
            throw new AssertionError("Não substituiu aviso ao voltar PC");
        }
        AppAccess.logout();
        StartupDevicePrompt.observed(panel[0], api, worker, phone);
        drain();
        Thread.sleep(650);
        drain();
        if (popup() != null) {
            throw new AssertionError("Aviso permaneceu após logout");
        }
        SwingUtilities.invokeAndWait(
                () -> {
                    for (Window w : Window.getWindows()) {
                        w.dispose();
                    }
                });
        worker.shutdownNow();
        System.out.println(
                "DEVICE_CHANGES_OK: PC/celular/caixa/PC, janela prioritária com painel oculto, sem duplicação, logout protegido.");
        System.exit(0);
    }
}

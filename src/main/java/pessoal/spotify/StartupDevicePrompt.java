package pessoal.spotify;

import java.awt.*;
import java.util.concurrent.ExecutorService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Consulta no início; escolher controle nunca transfere a reprodução. */
final class StartupDevicePrompt {
    private static long observedTicket = -1;
    private static String observedId = "";
    private static JDialog activeDialog;

    static void observed(
            ControlPanel owner, SpotifyApi api, ExecutorService worker, SpotifyApi.Device device) {
        if (!AppAccess.active() || ControlMode.local()) {
            return;
        }
        long ticket = AppAccess.ticket();
        SwingUtilities.invokeLater(
                () -> {
                    if (!AppAccess.active()
                            || AppAccess.ticket() != ticket
                            || ControlMode.local()) {
                        return;
                    }
                    if (observedTicket != ticket) {
                        observedTicket = ticket;
                        observedId = "";
                        if (activeDialog != null) {
                            activeDialog.dispose();
                        }
                    }
                    if (device == null || device.id().equals(observedId)) {
                        return;
                    }
                    boolean first = observedId.isEmpty();
                    observedId = device.id();
                    if (activeDialog != null) {
                        activeDialog.dispose();
                    }
                    if (!first || remote(device, api.deviceName())) {
                        show(owner, api, worker, device, ticket);
                    }
                });
    }

    static boolean remote(SpotifyApi.Device device, String computer) {
        return device != null
                && (!device.type().equalsIgnoreCase("Computer")
                        || !device.name().equalsIgnoreCase(computer));
    }

    static void check(ControlPanel owner, SpotifyApi api, ExecutorService worker) {
        if (!AppAccess.active() || ControlMode.local()) {
            return;
        }
        long ticket = AppAccess.ticket();
        // Chamado no worker de conexão: consultar aqui evita voltar ao fim da fila.
        RequestMetrics.system(
                () -> {
                    try {
                        AppAccess.require(ticket);
                        SpotifyApi.Device device = api.activePlayingDevice();
                        if (!remote(device, api.deviceName())) {
                            return;
                        }
                        observed(owner, api, worker, device);
                    } catch (Exception ex) {
                        if (AppAccess.active() && AppAccess.generation() == ticket) {
                            owner.message(
                                    "Não foi possível verificar o aparelho ativo do Spotify. Você pode tentar em Players e aparelhos.",
                                    false);
                        }
                    }
                });
    }

    static void show(
            ControlPanel owner,
            SpotifyApi api,
            ExecutorService worker,
            SpotifyApi.Device device,
            long ticket) {
        if (activeDialog != null) {
            activeDialog.dispose();
        }
        JDialog dialog = new JDialog((Frame) null, "Spotify em outro dispositivo", false);
        activeDialog = dialog;
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        Timer sessionGuard =
                new Timer(
                        500,
                        e -> {
                            if (!AppAccess.active()
                                    || AppAccess.generation() != ticket
                                    || ControlMode.local()) {
                                dialog.dispose();
                            }
                        });
        dialog.addWindowListener(
                new java.awt.event.WindowAdapter() {
                    public void windowClosed(java.awt.event.WindowEvent e) {
                        sessionGuard.stop();
                    }
                });
        sessionGuard.start();
        JPanel body = UiKit.clear();
        body.setLayout(new BorderLayout(0, 20));
        body.setBorder(new EmptyBorder(20, 24, 24, 24));
        JPanel card = UiKit.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.add(UiKit.label("SUA MÚSICA ESTÁ TOCANDO EM", 12, UiKit.GREEN));
        card.add(Box.createVerticalStrut(12));
        card.add(UiKit.label("<html>" + UiKit.escape(device.name()) + "</html>", 25, UiKit.WHITE));
        card.add(Box.createVerticalStrut(12));
        card.add(
                UiKit.label(
                        "<html>Quer usar os botões do DZ KnooB para controlar esse aparelho?<br>A música continuará tocando nele.</html>",
                        14,
                        UiKit.MUTED));
        card.add(Box.createVerticalStrut(12));
        JLabel notice =
                UiKit.label(
                        device.restricted()
                                ? "O Spotify não permite controlar este aparelho."
                                : device.volumeSupported()
                                        ? "Reprodução e volume disponíveis neste aparelho."
                                        : "Reprodução disponível. O volume precisa ser ajustado no aparelho.",
                        12,
                        UiKit.MUTED);
        card.add(notice);
        body.add(card, BorderLayout.CENTER);
        JPanel buttons = UiKit.clear();
        buttons.setLayout(new GridLayout(1, 2, 12, 0));
        buttons.add(UiKit.button("Agora não", false, dialog::dispose));
        JButton yes = UiKit.button("Controlar este aparelho", true, () -> {});
        yes.setEnabled(!device.restricted());
        buttons.add(yes);
        body.add(buttons, BorderLayout.SOUTH);
        yes.addActionListener(
                e -> {
                    yes.setEnabled(false);
                    notice.setText("Confirmando o aparelho ativo…");
                    worker.submit(
                            () -> {
                                try {
                                    AppAccess.require(ticket);
                                    SpotifyApi.Device current = api.activePlayingDevice();
                                    if (current == null || !current.id().equals(device.id())) {
                                        throw new IllegalStateException(
                                                "A reprodução mudou de aparelho. Atualize Players e aparelhos.");
                                    }
                                    synchronized (AppAccess.class) {
                                        AppAccess.require(ticket);
                                        if (!dialog.isDisplayable() || ControlMode.local()) {
                                            return;
                                        }
                                        api.selectDevice(current);
                                    }
                                    AppAccess.require(ticket);
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                if (AppAccess.active()
                                                        && AppAccess.generation() == ticket) {
                                                    owner.message(
                                                            "Controlando Spotify em "
                                                                    + device.name(),
                                                            false);
                                                    owner.refreshPlayer();
                                                    dialog.dispose();
                                                }
                                            });
                                } catch (Exception ex) {
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                if (dialog.isDisplayable()) {
                                                    notice.setText(
                                                            "<html>"
                                                                    + UiKit.escape(ex.getMessage())
                                                                    + "</html>");
                                                    yes.setEnabled(
                                                            AppAccess.active()
                                                                    && AppAccess.generation()
                                                                            == ticket
                                                                    && !ControlMode.local());
                                                }
                                            });
                                }
                            });
                });
        dialog.setContentPane(body);
        dialog.setSize(620, 380);
        DialogStyle.install(dialog, "Spotify em outro dispositivo", true);
        dialog.setLocationRelativeTo(null);
        dialog.setAlwaysOnTop(true);
        dialog.setVisible(true);
        WindowPresentation.show(dialog);
    }
}

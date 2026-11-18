package pessoal.spotify;

import java.awt.*;
import java.util.List;
import java.util.concurrent.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class DevicesPanel extends JPanel implements Scrollable {
    private final SpotifyApi api;
    private final Runnable changed;
    private final JLabel selected = UiKit.label("", 16, UiKit.GREEN);
    private final JLabel playback = UiKit.label("Aparelho ativo: aguardando consulta", 14, UiKit.WHITE);
    private final JLabel notice =
            UiKit.label("Abra esta seção para procurar seus aparelhos.", 13, UiKit.MUTED);
    private final JPanel list = UiKit.clear();
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "spotify-devices");
                        t.setDaemon(true);
                        return t;
                    });
    private boolean loading;
    private int generation;

    DevicesPanel(SpotifyApi api, Runnable changed) {
        this.api = api;
        this.changed = changed;
        setBackground(UiKit.bg());
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(24, 24, 24, 24));
        add(UiKit.label("SPOTIFY CONNECT", 12, UiKit.GREEN));
        add(Box.createVerticalStrut(10));
        add(UiKit.label("Onde o Spotify deve tocar?", 28, UiKit.WHITE));
        add(Box.createVerticalStrut(10));
        add(playback);
        add(Box.createVerticalStrut(5));
        add(selected);
        add(Box.createVerticalStrut(18));
        JPanel actions = UiKit.clear();
        actions.setAlignmentX(LEFT_ALIGNMENT);
        actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        actions.setLayout(new GridLayout(1, 2, 12, 0));
        actions.add(UiKit.button("Atualizar dispositivos", true, this::load));
        actions.add(
                UiKit.button(
                        "Controlar este computador",
                        false,
                        () -> action("Selecionando este computador…",
                                "KnooB configurado para controlar este computador.", api::useComputer)));
        add(actions);
        add(Box.createVerticalStrut(18));
        notice.setAlignmentX(LEFT_ALIGNMENT);
        add(notice);
        add(Box.createVerticalStrut(16));
        list.setAlignmentX(LEFT_ALIGNMENT);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        add(list);
        add(Box.createVerticalStrut(16));
        JLabel hint =
                UiKit.label(
                        "<html>Abra o Spotify no aparelho desejado com a mesma conta e clique em Atualizar dispositivos.<br>"
                                + "Transferir reprodução muda onde a música toca e direciona o KnooB para lá.<br>"
                                + "Só controlar muda o destino dos botões sem transferir a música.</html>",
                        12,
                        UiKit.MUTED);
        add(hint);
        selected.setText("Seu controle: " + api.targetName());
    }

    void load() {
        load(null);
    }

    private void load(String confirmed) {
        if (loading || !AppAccess.active()) {
            return;
        }
        loading = true;
        long ticket = AppAccess.ticket();
        int version = ++generation;
        showNotice(confirmed == null ? "Procurando dispositivos na sua conta…" : confirmed);
        worker.submit(
                () -> {
                    try {
                        AppAccess.require(ticket);
                        List<SpotifyApi.Device> devices = api.devices();
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    showDevices(devices);
                                    showNotice(confirmed != null
                                            ? confirmed
                                            : devices.isEmpty()
                                                    ? "Nenhum aparelho disponível. Abra o Spotify em um aparelho e atualize."
                                                    : "Escolha um aparelho para transferir a reprodução ou só controlar.");
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    showNotice(confirmed == null ? ex.getMessage()
                                            : confirmed + " Não foi possível atualizar a lista.");
                                });
                    }
                });
    }

    void showDevices(List<SpotifyApi.Device> devices) {
        selected.setText("Seu controle: " + api.targetName());
        String activeDevice = devices.stream().filter(SpotifyApi.Device::active)
                .map(SpotifyApi.Device::name).findFirst().orElse("nenhum informado pelo Spotify");
        playback.setText("<html>Aparelho ativo: " + UiKit.escape(activeDevice) + "</html>");
        list.removeAll();
        for (SpotifyApi.Device device : devices) {
            JPanel row = UiKit.card();
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.setLayout(new BorderLayout(16, 12));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 160));
            JLabel icon = new JLabel(deviceIcon(device.type()));
            icon.setPreferredSize(new Dimension(74, 64));
            row.add(icon, BorderLayout.WEST);
            JPanel info = UiKit.clear();
            info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
            info.add(
                    UiKit.label(
                            "<html>" + UiKit.escape(device.name()) + "</html>", 19, UiKit.WHITE));
            info.add(Box.createVerticalStrut(7));
            String type =
                    device.type().equalsIgnoreCase("Smartphone")
                            ? "Celular"
                            : device.type().equalsIgnoreCase("Computer")
                                    ? "Computador"
                                    : device.type();
            info.add(
                    UiKit.label(
                            type
                                    + "  •  "
                                    + (device.active() ? "Aparelho ativo" : "Disponível"),
                            12,
                            UiKit.MUTED));
            info.add(Box.createVerticalStrut(6));
            info.add(
                    UiKit.label(
                            device.restricted()
                                    ? "Controle indisponível"
                                    : device.volumeSupported()
                                            ? "Volume pelo app disponível"
                                            : "Volume: ajuste no próprio aparelho",
                            12,
                            UiKit.MUTED));
            row.add(info, BorderLayout.CENTER);
            JPanel buttons = UiKit.clear();
            buttons.setLayout(new GridLayout(2, 1, 0, 8));
            JButton control =
                    UiKit.button(
                            "Só controlar",
                            false,
                            () ->
                                    action(
                                            "Selecionando " + device.name() + "…",
                                            "KnooB agora controla " + device.name() + ".",
                                            () -> api.selectDevice(device)));
            JButton transfer =
                    UiKit.button(
                            "Transferir reprodução",
                            true,
                            () ->
                                    action(
                                            "Transferindo para " + device.name() + "…",
                                            "O Spotify aceitou a transferência para " + device.name() + ".",
                                            () -> api.transfer(device)));
            control.setEnabled(!device.restricted());
            transfer.setEnabled(!device.restricted());
            buttons.add(transfer);
            buttons.add(control);
            row.add(buttons, BorderLayout.EAST);
            list.add(row);
            list.add(Box.createVerticalStrut(12));
        }
        revalidate();
        repaint();
    }

    private boolean current(int version, long ticket) {
        return version == generation && AppAccess.active() && ticket == AppAccess.generation();
    }

    private void showNotice(String text) {
        notice.setText("<html>" + UiKit.escape(text == null ? "Operação indisponível." : text) + "</html>");
    }

    private void action(String pending, String confirmed, Main.Action task) {
        if (loading || !AppAccess.active()) {
            return;
        }
        loading = true;
        long ticket = AppAccess.ticket();
        int version = ++generation;
        showNotice(pending);
        worker.submit(
                () -> {
                    try {
                        AppAccess.require(ticket);
                        task.run();
                        AppAccess.require(ticket);
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    selected.setText("Seu controle: " + api.targetName());
                                    changed.run();
                                    load(confirmed);
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    showNotice(ex.getMessage());
                                });
                    }
                });
    }

    void reset() {
        generation++;
        loading = false;
        list.removeAll();
        selected.setText("Seu controle");
        playback.setText("Aparelho ativo: aguardando consulta");
        notice.setText("Conecte uma conta para procurar seus aparelhos.");
        revalidate();
        repaint();
    }

    void close() {
        generation++;
        worker.shutdownNow();
    }

    private static Icon deviceIcon(String type) {
        return new Icon() {
            public int getIconWidth() {
                return 54;
            }

            public int getIconHeight() {
                return 54;
            }

            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.translate(x, y);
                g.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiKit.accent());
                g.setStroke(new BasicStroke(2.5f));
                if (type.equalsIgnoreCase("Smartphone")) {
                    g.drawRoundRect(14, 3, 26, 46, 7, 7);
                    g.drawLine(22, 9, 32, 9);
                    g.fillOval(25, 41, 4, 4);
                } else if (type.equalsIgnoreCase("Computer")) {
                    g.drawRoundRect(3, 7, 46, 31, 5, 5);
                    g.drawLine(26, 38, 26, 46);
                    g.drawLine(15, 47, 37, 47);
                } else {
                    g.drawRoundRect(14, 4, 27, 45, 6, 6);
                    g.drawOval(22, 11, 11, 11);
                    g.drawOval(20, 28, 15, 15);
                }
                g.dispose();
            }
        };
    }

    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(850, 580);
    }

    public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
        return 24;
    }

    public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
        return Math.max(24, r.height - 48);
    }

    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}

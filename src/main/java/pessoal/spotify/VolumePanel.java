package pessoal.spotify;

import java.awt.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Consulta fora da interface; um ajuste absoluto por soltura da barra. */
final class VolumePanel extends JPanel {
    private final SpotifyApi api;
    private final ExecutorService writes;
    private final ExecutorService reads =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "knoob-volume-display");
                        t.setDaemon(true);
                        return t;
                    });
    private final JLabel percent = UiKit.label("—", 28, UiKit.WHITE);
    private final JLabel destination = UiKit.label("Sem player", 10, UiKit.MUTED);
    private final JSlider slider = new JSlider(SwingConstants.VERTICAL, 0, 100, 0);
    private final JButton minus, plus;
    private final Timer timer;
    private final BiConsumer<String, Boolean> feedback;
    private Snapshot state;
    private boolean reading, writing, syncing, closed;
    private int revision;
    private Integer pendingValue;
    private long settleUntil;

    private record Snapshot(
            long ticket,
            boolean local,
            AudioSessions.Source source,
            String id,
            String name,
            int value,
            boolean supported) {}

    VolumePanel(
            SpotifyApi api,
            ExecutorService writes,
            IntSupplier step,
            BiConsumer<String, Boolean> feedback) {
        this.api = api;
        this.writes = writes;
        this.feedback = feedback;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(18, 12, 18, 12));
        JLabel heading = UiKit.label("VOLUME", 10, UiKit.GREEN);
        heading.setIcon(speaker());
        heading.setIconTextGap(5);
        add(heading);
        add(Box.createVerticalStrut(12));
        add(percent);
        add(Box.createVerticalStrut(6));
        destination.putClientProperty("html.disable", Boolean.TRUE);
        destination.setMaximumSize(new Dimension(100, 18));
        add(destination);
        add(Box.createVerticalStrut(16));
        slider.setOpaque(false);
        slider.setForeground(UiKit.accent());
        slider.setPreferredSize(new Dimension(50, 156));
        slider.setMaximumSize(new Dimension(80, 156));
        slider.setMinimumSize(new Dimension(40, 120));
        slider.setMajorTickSpacing(50);
        slider.setPaintTicks(true);
        slider.setToolTipText("Escolha um volume de 0 a 100%");
        slider.getAccessibleContext().setAccessibleName("Volume do player em porcentagem");
        slider.setPaintTicks(false);
        slider.setBorder(new EmptyBorder(4, 4, 4, 4));
        slider.setUI(new VolumeSliderUI(slider));
        slider.addChangeListener(
                e -> {
                    slider.repaint();
                    if (syncing) {
                        return;
                    }
                    percent.setText(slider.getValue() + "%");
                    if (!slider.getValueIsAdjusting()) {
                        set(slider.getValue());
                    }
                });
        add(slider);
        add(Box.createVerticalStrut(16));
        JPanel buttons = UiKit.clear();
        buttons.setLayout(new GridLayout(1, 2, 6, 0));
        minus =
                UiKit.button(
                        "−", false, () -> set(Math.max(0, slider.getValue() - step.getAsInt())));
        plus =
                UiKit.button(
                        "+", true, () -> set(Math.min(100, slider.getValue() + step.getAsInt())));
        minus.setToolTipText("Diminuir volume");
        plus.setToolTipText("Aumentar volume");
        buttons.add(minus);
        buttons.add(plus);
        buttons.setMaximumSize(new Dimension(100, 36));
        add(buttons);
        minus.setBorder(new EmptyBorder(8, 8, 8, 8));
        plus.setBorder(new EmptyBorder(8, 8, 8, 8));
        percent.setHorizontalAlignment(SwingConstants.CENTER);
        destination.setHorizontalAlignment(SwingConstants.CENTER);
        for (Component c : getComponents()) {
            if (c instanceof JComponent j) {
                j.setAlignmentX(CENTER_ALIGNMENT);
            }
        }
        enableControls(false);
        timer = new Timer(8000, e -> refresh(true));
        timer.start();
    }

    private void enableControls(boolean on) {
        slider.setEnabled(on);
        minus.setEnabled(on);
        plus.setEnabled(on);
    }

    private static Icon speaker() {
        return new Icon() {
            public int getIconWidth() {
                return 15;
            }

            public int getIconHeight() {
                return 15;
            }

            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.translate(x, y);
                g.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiKit.accent());
                g.fillRoundRect(1, 5, 4, 5, 2, 2);
                g.fillPolygon(new int[] {4, 8, 8, 4}, new int[] {5, 2, 13, 10}, 4);
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawArc(7, 4, 5, 7, -65, 130);
                g.dispose();
            }
        };
    }

    private Snapshot read() throws Exception {
        long ticket = AppAccess.ticket();
        String profile = Main.activeAudioTarget();
        if (!profile.isBlank()) {
            AudioSessions.Source source = AudioSessions.application(profile);
            return new Snapshot(
                    ticket,
                    true,
                    source,
                    "profile:" + profile,
                    source.name(),
                    source.percent(),
                    true);
        }
        boolean local = ControlMode.localTransport();
        if (local) {
            if (!ControlMode.local() && api.remoteTarget()) {
                throw new IllegalStateException("Aparelho remoto sem conexão");
            }
            LocalPlayers.Player p =
                    ControlMode.local() ? LocalPlayers.target() : LocalPlayers.spotifyTarget();
            if (p.audio() == null) {
                throw new IllegalStateException("Player sem sessão de áudio");
            }
            AppAccess.require(ticket);
            return new Snapshot(
                    ticket,
                    true,
                    p.audio(),
                    "",
                    p.name() + (p.audio().muted() ? " • silenciado" : ""),
                    p.audio().percent(),
                    true);
        }
        if (!api.playbackAuthorized()) {
            throw new IllegalStateException("Conecte a API oficial Spotify");
        }
        SpotifyApi.VolumeStatus s = api.volumeStatus();
        AppAccess.require(ticket);
        return new Snapshot(
                ticket,
                false,
                null,
                s.id(),
                s.name(),
                s.percent() == null ? 0 : s.percent(),
                s.supported() && s.percent() != null);
    }

    void confirmed(SpotifyApi.VolumeStatus value, long ticket) {
        SwingUtilities.invokeLater(
                () -> {
                    if (closed
                            || !AppAccess.active()
                            || ticket != AppAccess.generation()
                            || ControlMode.local()
                            || !Main.activeAudioTarget().isBlank()
                            || writing
                            || slider.getValueIsAdjusting()) {
                        return;
                    }
                    revision++;
                    state =
                            new Snapshot(
                                    ticket,
                                    false,
                                    null,
                                    value.id(),
                                    value.name(),
                                    value.percent(),
                                    value.supported());
                    syncing = true;
                    slider.setValue(value.percent());
                    percent.setText(value.percent() + "%");
                    destination.setText(
                            value.name().length() > 12
                                    ? value.name().substring(0, 11) + "…"
                                    : value.name());
                    destination.setToolTipText(value.name());
                    enableControls(value.supported());
                    syncing = false;
                    settleUntil =
                            System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
                });
    }

    void refresh() {
        refresh(false);
    }

    private void refresh(boolean automatic) {
        if (Main.activeAudioTarget().isBlank()
                && !ControlMode.localTransport()
                && !api.backgroundAllowed()) {
            return;
        }
        if (closed
                || reading
                || writing
                || System.nanoTime() < settleUntil
                || slider.getValueIsAdjusting()
                || !isShowing()
                || !AppAccess.active()) {
            return;
        }
        reading = true;
        int version = revision;
        long ticket = AppAccess.generation();
        reads.submit(
                () -> {
                    Snapshot result = null;
                    String error = null;
                    try {
                        result = RequestMetrics.call(automatic, this::read);
                    } catch (Exception ex) {
                        error = ex.getMessage();
                    }
                    Snapshot ready = result;
                    String issue = error;
                    SwingUtilities.invokeLater(
                            () -> {
                                reading = false;
                                if (closed
                                        || version != revision
                                        || writing
                                        || slider.getValueIsAdjusting()
                                        || ticket != AppAccess.generation()) {
                                    return;
                                }
                                state = ready;
                                syncing = true;
                                if (ready != null) {
                                    slider.setValue(ready.value());
                                    percent.setText(ready.value() + "%");
                                    destination.setText(
                                            ready.name().length() > 12
                                                    ? ready.name().substring(0, 11) + "…"
                                                    : ready.name());
                                    destination.setToolTipText(
                                            ready.name()
                                                    + (ready.supported()
                                                            ? ""
                                                            : " • volume indisponível"));
                                    enableControls(ready.supported());
                                } else {
                                    percent.setText("—");
                                    destination.setText("Indisponível");
                                    destination.setToolTipText(
                                            issue == null ? "Volume indisponível" : issue);
                                    enableControls(false);
                                }
                                syncing = false;
                                revalidate();
                            });
                });
    }

    private void set(int value) {
        Snapshot target = state;
        if (closed || target == null || !target.supported()) {
            return;
        }
        syncing = true;
        slider.setValue(value);
        percent.setText(value + "%");
        syncing = false;
        revision++;
        if (writing) {
            pendingValue = value;
            return;
        }
        writing = true;
        writes.submit(
                () -> {
                    String error = null;
                    try {
                        AppAccess.require(target.ticket());
                        if (target.id().startsWith("profile:")) {
                            if (!target.id().equals("profile:" + Main.activeAudioTarget())) {
                                throw new IllegalStateException("Perfil mudou. Atualize o volume.");
                            }
                            AudioSessions.set(target.source(), value, target.ticket());
                        } else {
                            if (target.local() != ControlMode.localTransport()) {
                                throw new IllegalStateException("Modo de controle mudou");
                            }
                            if (target.local()) {
                                LocalPlayers.Player current =
                                        ControlMode.local()
                                                ? LocalPlayers.target()
                                                : LocalPlayers.spotifyTarget();
                                if (!AudioSessions.same(target.source(), current.audio())) {
                                    throw new IllegalStateException(
                                            "Player mudou. Atualize o volume.");
                                }
                                AudioSessions.set(target.source(), value, target.ticket());
                            } else {
                                api.setVolume(value, target.id());
                            }
                        }
                    } catch (Exception ex) {
                        error = ex.getMessage();
                    }
                    String issue = error;
                    SwingUtilities.invokeLater(
                            () -> {
                                writing = false;
                                if (closed) {
                                    return;
                                }
                                if (target.ticket() != AppAccess.generation()
                                        || !AppAccess.active()) {
                                    state = null;
                                    pendingValue = null;
                                    enableControls(false);
                                    refresh();
                                    return;
                                }
                                if (issue != null) {
                                    state = null;
                                    pendingValue = null;
                                    enableControls(false);
                                    feedback.accept(issue, true);
                                    refresh();
                                    return;
                                }
                                state =
                                        new Snapshot(
                                                target.ticket(),
                                                target.local(),
                                                target.source(),
                                                target.id(),
                                                target.name(),
                                                value,
                                                target.supported());
                                if (pendingValue != null) {
                                    int next = pendingValue;
                                    pendingValue = null;
                                    set(next);
                                    return;
                                }
                                settleUntil = System.nanoTime() + 1_500_000_000L;
                                enableControls(true);
                                feedback.accept("Volume ajustado para " + value + "%", false);
                            });
                });
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        return new Dimension(124, Math.max(320, size.height));
    }

    @Override
    public void doLayout() {
        int available = Math.max(1, getWidth() - getInsets().left - getInsets().right);
        for (Component child : getComponents()) {
            if (child instanceof JLabel label) {
                Font base = (Font) label.getClientProperty("appearance.font");
                if (base == null) {
                    base = label.getFont();
                    label.putClientProperty("appearance.font", base);
                }
                Font fitted = base.deriveFont(base.getSize2D() * KnobSettings.fontScale() / 100f);
                int icon =
                        label.getIcon() == null
                                ? 0
                                : label.getIcon().getIconWidth() + label.getIconTextGap();
                while (fitted.getSize2D() > 9
                        && label.getFontMetrics(fitted).stringWidth(label.getText()) + icon
                                > available) {
                    fitted = fitted.deriveFont(fitted.getSize2D() - 1);
                }
                if (!label.getFont().equals(fitted)) {
                    label.setFont(fitted);
                }
            }
        }
        super.doLayout();
    }

    void close() {
        closed = true;
        revision++;
        timer.stop();
        reads.shutdownNow();
    }

    void verifyLayout() {
        if (slider.getOrientation() != SwingConstants.VERTICAL) {
            throw new AssertionError("Volume não está vertical");
        }
        if (getWidth() > 124
                || slider.getHeight() < 100
                || percent.getHeight() < percent.getPreferredSize().height) {
            throw new AssertionError("Widget de volume cortado ou largo demais");
        }
    }
}

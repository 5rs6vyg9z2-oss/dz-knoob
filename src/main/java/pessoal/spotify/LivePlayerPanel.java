package pessoal.spotify;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.concurrent.*;

import javax.swing.*;

/** Estado real consultado em segundo plano; o relógio da barra é interpolado localmente. */
final class LivePlayerPanel extends JPanel {
    private final SpotifyApi api;
    private final WrappingLabel title = new WrappingLabel("Seu Spotify, ao vivo.", 22, UiKit.WHITE),
            artist = new WrappingLabel("A música atual aparecerá aqui.", 13, UiKit.MUTED),
            device = new WrappingLabel("", 12, UiKit.GREEN);
    private final JLabel time = UiKit.label("0:00 / 0:00", 12, UiKit.MUTED);
    private final JProgressBar progress = new JProgressBar();
    private final ExecutorService network =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "spotify-live-player");
                        t.setDaemon(true);
                        return t;
                    });
    private final ExecutorService images =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "spotify-cover");
                        t.setDaemon(true);
                        return t;
                    });
    private final Timer polling, clock, animation;
    private final VinylView vinyl = new VinylView();

    private final WrappingLabel rgbStatus =
            new WrappingLabel("RGB • iluminação decorativa", 11, UiKit.MUTED);
    private long animationTime = System.nanoTime();
    private boolean loading, closed;
    private int refreshGeneration;
    private SpotifyApi.NowPlaying state;
    private BufferedImage artwork;
    private String imageUrl = "";
    private final JPanel cover =
            new JPanel() {
                protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setColor(UiKit.bg());
                    g.fillRect(0, 0, getWidth(), getHeight());
                    if (artwork != null) {
                        double scale =
                                Math.min(
                                        (double) getWidth() / artwork.getWidth(),
                                        (double) getHeight() / artwork.getHeight());
                        int width = (int) (artwork.getWidth() * scale),
                                height = (int) (artwork.getHeight() * scale);
                        g.setRenderingHint(
                                RenderingHints.KEY_INTERPOLATION,
                                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.drawImage(
                                artwork,
                                (getWidth() - width) / 2,
                                (getHeight() - height) / 2,
                                width,
                                height,
                                null);
                    } else {
                        g.scale(getWidth() / 150.0, getHeight() / 150.0);
                        g.setColor(UiKit.accent());
                        g.setStroke(new BasicStroke(5));
                        g.drawLine(63, 57, 63, 102);
                        g.drawLine(91, 48, 91, 93);
                        g.drawLine(63, 57, 91, 48);
                        g.fillOval(44, 94, 20, 14);
                        g.fillOval(72, 85, 20, 14);
                    }
                    g.dispose();
                }
            };

    LivePlayerPanel(SpotifyApi api) {
        this.api = api;
        setOpaque(false);
        setLayout(new BorderLayout(20, 0));
        setAlignmentX(LEFT_ALIGNMENT);
        add(vinyl, BorderLayout.WEST);
        cover.setPreferredSize(new Dimension(44, 44));
        JPanel info = UiKit.clear();
        info.setLayout(new PlayerTextLayout());
        info.add(UiKit.label("TOCANDO AGORA • SPOTIFY", 11, UiKit.GREEN));
        info.add(Box.createVerticalStrut(10));
        info.add(title);
        info.add(Box.createVerticalStrut(6));
        info.add(artist);
        info.add(Box.createVerticalStrut(10));
        info.add(device);
        info.add(Box.createVerticalStrut(12));
        progress.setAlignmentX(LEFT_ALIGNMENT);
        progress.setBorderPainted(false);
        progress.setForeground(UiKit.accent());
        progress.setBackground(new Color(45, 45, 45));
        progress.setPreferredSize(new Dimension(300, 6));
        progress.setMaximumSize(new Dimension(Integer.MAX_VALUE, 6));
        info.add(progress);
        info.add(Box.createVerticalStrut(7));
        JPanel bottom =
                new JPanel() {
                    public Dimension getMaximumSize() {
                        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
                    }

                    public Dimension getMinimumSize() {
                        return new Dimension(0, getPreferredSize().height);
                    }
                };
        bottom.setOpaque(false);
        bottom.setAlignmentX(LEFT_ALIGNMENT);
        bottom.setLayout(new BorderLayout(10, 0));
        JPanel stamps = UiKit.clear();
        stamps.setLayout(new PlayerTextLayout());
        stamps.add(time);
        stamps.add(rgbStatus);
        bottom.add(stamps, BorderLayout.CENTER);
        JButton link = UiKit.button("Abrir faixa no Spotify", false, this::openTrack);
        bottom.add(link, BorderLayout.EAST);
        info.add(bottom);
        add(info, BorderLayout.CENTER);
        clock = new Timer(250, e -> updateClock());
        polling = new Timer(8000, e -> refresh());

        animation =
                new Timer(
                        33,
                        e -> {
                            long now = System.nanoTime();
                            double elapsed = Math.min(.1, (now - animationTime) / 1e9);
                            animationTime = now;
                            if (!isShowing() || state == null || !state.playing()) {
                                syncAnimation();
                                return;
                            }
                            vinyl.angle =
                                    (vinyl.angle + elapsed * Math.PI * 2 * 33.333 / 60)
                                            % (Math.PI * 2);
                            vinyl.repaint();
                            if (reactive()
                                    && getParent() != null
                                    && getParent().getParent() != null) {
                                getParent().getParent().repaint();
                            }
                        });
        addHierarchyListener(
                e -> {
                    if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                        syncAnimation();
                    }
                });
    }

    private void syncAnimation() {
        if (!closed && isShowing()) {
            clock.start();
            polling.start();
        } else {
            clock.stop();
            polling.stop();
        }
        if (!closed && isShowing() && state != null && state.playing()) {
            if (!animation.isRunning()) {
                animationTime = System.nanoTime();
                animation.start();
            }
        } else {
            animation.stop();
        }
    }

    void refreshSpectrumLabel() {
        rgbStatus.setText(
                KnobSettings.rgb() ? "RGB decorativo • sem captura de áudio" : "RGB desativado");
    }

    void responsiveSize(int width) {
        double scale = Math.max(1, Math.min(1.8, width / 820.0));
        int size = (int) (200 * scale);
        if (vinyl.getPreferredSize().width != size) {
            vinyl.setPreferredSize(new Dimension(size, size));
            revalidate();
        }
        int infoWidth = Math.max(160, width - size - 24);
        title.wrapWidth(infoWidth);
        artist.wrapWidth(infoWidth);
        device.wrapWidth(infoWidth);
        rgbStatus.wrapWidth(Math.max(120, infoWidth - 200));
        double textScale = scale * KnobSettings.fontScale() / 100.0;
        title.setFont(new Font("Segoe UI", Font.BOLD, (int) (22 * textScale)));
        artist.setFont(new Font("Segoe UI", Font.PLAIN, (int) (13 * textScale)));
        device.setFont(new Font("Segoe UI", Font.PLAIN, (int) (12 * textScale)));
        time.setFont(new Font("Segoe UI", Font.PLAIN, (int) (12 * textScale)));
        rgbStatus.setFont(new Font("Segoe UI", Font.PLAIN, (int) (11 * textScale)));
        int height = (int) (7 * scale);
        progress.setPreferredSize(new Dimension(300, height));
        progress.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
    }

    void refresh() {
        refresh(false);
    }

    void refresh(boolean userAction) {
        if (closed
                || api.rateLimitSeconds() > 0
                || (!userAction && !api.backgroundAllowed())
                || ControlMode.local()
                || !isShowing()
                || loading
                || !AppAccess.active()
                || !api.connected()) {
            return;
        }
        loading = true;
        long ticket = AppAccess.generation();
        int version = ++refreshGeneration;
        network.submit(
                () -> {
                    try {
                        SpotifyApi.NowPlaying playing =
                                RequestMetrics.call(!userAction, api::nowPlaying);
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!finishRefresh(version, ticket)) {
                                        return;
                                    }
                                    showState(playing);
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!finishRefresh(version, ticket)) {
                                        return;
                                    }
                                    device.setText(
                                            ex instanceof SpotifyApi.ApiError error
                                                            && error.status == 429
                                                    ? ex.getMessage()
                                                    : "Atualização indisponível. Tentando novamente…");
                                });
                    }
                });
    }

    private boolean finishRefresh(int version, long ticket) {
        if (closed || version != refreshGeneration) {
            return false;
        }
        // A resposta antiga não deve atualizar a conta nova, mas deve liberar a próxima consulta.
        loading = false;
        return ticket == AppAccess.generation() && AppAccess.active();
    }

    void showState(SpotifyApi.NowPlaying playing) {
        if (closed) {
            return;
        }
        state = playing;
        syncAnimation();
        refreshSpectrumLabel();
        repaint();
        if (playing == null) {
            refreshGeneration++;
            loading = false;
            title.setText("Spotify sem reprodução ativa");
            artist.setText("Escolha um aparelho em Dispositivos ou retome sua música.");
            device.setText("Seu controle: " + api.targetName());
            artwork = null;
            vinyl.artwork = null;
            imageUrl = "";
            cover.repaint();
            updateClock();
            return;
        }
        title.setText("<html>" + UiKit.escape(playing.title()) + "</html>");
        artist.setText("<html>" + UiKit.escape(playing.artist()) + "</html>");
        device.setText(
                "<html>"
                        + (playing.playing() ? "Reproduzindo" : "Pausado")
                        + " em "
                        + UiKit.escape(playing.device())
                        + " • Controle: "
                        + UiKit.escape(api.targetName())
                        + "</html>");
        progress.setForeground(UiKit.accent());
        if (!imageUrl.equals(playing.imageUrl())) {
            imageUrl = playing.imageUrl();
            artwork = null;
            vinyl.artwork = null;
            cover.repaint();
            String url = imageUrl;
            long ticket = AppAccess.generation();
            images.submit(
                    () -> {
                        BufferedImage image = null;
                        try {
                            image = MediaImages.load(url);
                        } catch (Exception ignored) {
                        }
                        BufferedImage ready = image;
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!closed
                                            && ticket == AppAccess.generation()
                                            && imageUrl.equals(url)) {
                                        artwork = ready;
                                        vinyl.artwork = ready;
                                        vinyl.repaint();
                                        cover.repaint();
                                    }
                                });
                    });
        }
        updateClock();
    }

    private void updateClock() {
        int duration = state == null ? 0 : state.duration();
        long elapsed =
                state != null && state.playing()
                        ? Math.max(0, (System.nanoTime() - state.observedNanos()) / 1_000_000)
                        : 0;
        int position =
                state == null
                        ? 0
                        : (int) Math.min(duration, Math.max(0, (long) state.progress() + elapsed));
        progress.setMaximum(Math.max(1, duration));
        progress.setValue(position);
        time.setText(format(position) + " / " + format(duration));
    }

    private static String format(int ms) {
        int seconds = Math.max(0, ms) / 1000;
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    private void openTrack() {
        if (state == null || state.url().isBlank()) {
            return;
        }
        try {
            URI uri = URI.create(state.url());
            if ("https".equals(uri.getScheme())
                    && "open.spotify.com".equalsIgnoreCase(uri.getHost())) {
                Desktop.getDesktop().browse(uri);
            }
        } catch (Exception ignored) {
        }
    }

    boolean reactive() {
        return isShowing() && KnobSettings.rgb() && state != null && state.playing();
    }

    double decorativePulse() {
        return reactive()
                ? (KnobSettings.spectrumMotion()
                        ? .3
                                + .15
                                        * Math.sin(
                                                System.nanoTime()
                                                        / 1e9
                                                        * .8
                                                        * KnobSettings.spectrumSpeed()
                                                        / 100.0)
                        : .3)
                : 0;
    }

    void close() {
        closed = true;
        loading = false;
        refreshGeneration++;
        state = null;
        clock.stop();
        polling.stop();
        animation.stop();
        network.shutdownNow();
        images.shutdownNow();
    }

    static void verifyLayout() throws Exception {
        java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("knoob-player-layout");
        try {
            SwingUtilities.invokeAndWait(
                    () -> {
                        LivePlayerPanel player = null;
                        try {
                            player =
                                    new LivePlayerPanel(
                                            new SpotifyApi(folder.resolve("account.properties")));
                            if (player.clock.isRunning() || player.polling.isRunning()) {
                                throw new AssertionError(
                                        "Painel oculto iniciou timers desnecessários");
                            }
                            player.loading = true;
                            player.refreshGeneration = 2;
                            player.finishRefresh(1, -1);
                            if (!player.loading) {
                                throw new AssertionError(
                                        "Resposta antiga liberou consulta mais recente");
                            }
                            if (player.finishRefresh(2, -1) || player.loading) {
                                throw new AssertionError(
                                        "Troca de sessão bloqueou consultas futuras");
                            }
                            player.showState(
                                    new SpotifyApi.NowPlaying(
                                            "Uma música com título muito longo para verificar que todas as palavras aparecem corretamente quando a janela fica maximizada",
                                            "Artista principal, participação especial e outro artista com um nome bastante longo",
                                            "",
                                            "",
                                            "Um dispositivo com nome longo",
                                            true,
                                            75000,
                                            210000,
                                            55,
                                            true,
                                            System.nanoTime()));
                            for (int width : new int[] {760, 1440, 1920, 2560}) {
                                player.responsiveSize(width - 100);
                                Dimension preferred = player.getPreferredSize();
                                player.setSize(width - 44, preferred.height);
                                layoutTree(player);
                                for (JLabel label :
                                        new JLabel[] {
                                            player.title,
                                            player.artist,
                                            player.device,
                                            player.time,
                                            player.rgbStatus
                                        }) {
                                    if (label.getHeight() < label.getPreferredSize().height) {
                                        throw new AssertionError(
                                                "Texto cortado em "
                                                        + width
                                                        + "px: "
                                                        + label.getText());
                                    }
                                }
                                if (width == 1440) {
                                    java.awt.image.BufferedImage image =
                                            new java.awt.image.BufferedImage(
                                                    player.getWidth(),
                                                    player.getHeight(),
                                                    java.awt.image.BufferedImage.TYPE_INT_RGB);
                                    Graphics2D g = image.createGraphics();
                                    g.setColor(UiKit.bg());
                                    g.fillRect(0, 0, image.getWidth(), image.getHeight());
                                    player.printAll(g);
                                    g.dispose();
                                    javax.imageio.ImageIO.write(
                                            image,
                                            "png",
                                            java.nio.file.Path.of("ui-preview-player-long.png")
                                                    .toFile());
                                }
                            }
                            System.out.println(
                                    "Player verificado com textos longos em larguras de 760, 1440, 1920 e 2560 pixels.");
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        } finally {
                            if (player != null) {
                                player.close();
                            }
                        }
                    });
        } finally {
            java.nio.file.Files.delete(folder);
        }
    }

    private static void layoutTree(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                layoutTree(container);
            }
        }
    }
}

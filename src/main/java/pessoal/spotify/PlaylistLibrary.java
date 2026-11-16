package pessoal.spotify;

import java.awt.*;
import java.util.concurrent.ExecutorService;
import java.util.function.*;

import javax.swing.*;

/** Biblioteca paginada: pedidos fixos à API, sem seguir URLs retornadas pelo servidor. */
final class PlaylistLibrary extends JPanel {
    private final DefaultListModel<SpotifyApi.Playlist> model = new DefaultListModel<>();
    private final JList<SpotifyApi.Playlist> list = new JList<>(model);
    private final WrappingLabel status =
            new WrappingLabel("Buscando playlists da sua conta…", 12, UiKit.MUTED);
    private final JButton refresh, more;
    private final SpotifyApi api;
    private final ExecutorService worker;
    private final BooleanSupplier valid;
    private final java.util.Map<String, java.awt.image.BufferedImage> covers =
            new java.util.LinkedHashMap<>(48, .75f, true) {
                protected boolean removeEldestEntry(
                        java.util.Map.Entry<String, java.awt.image.BufferedImage> entry) {
                    return size() > 48;
                }
            };
    private final java.util.Set<String> pending = new java.util.HashSet<>(),
            failed = new java.util.HashSet<>();
    private final java.util.concurrent.ThreadPoolExecutor artwork =
            new java.util.concurrent.ThreadPoolExecutor(
                    2,
                    2,
                    0,
                    java.util.concurrent.TimeUnit.MILLISECONDS,
                    new java.util.concurrent.ArrayBlockingQueue<>(64),
                    r -> {
                        Thread thread = new Thread(r, "playlist-artwork");
                        thread.setDaemon(true);
                        return thread;
                    });

    private java.awt.image.BufferedImage cover(SpotifyApi.Playlist playlist) {
        String url = playlist.image();
        var cached = covers.get(url);
        if (cached != null
                || url.isBlank()
                || failed.contains(url)
                || pending.contains(url)
                || pending.size() >= 64
                || artwork.isShutdown()
                || !valid.getAsBoolean()) {
            return cached;
        }
        try {
            if (!MediaImages.allowed(java.net.URI.create(url))) {
                return null;
            }
        } catch (IllegalArgumentException ex) {
            return null;
        }
        pending.add(url);
        try {
            artwork.execute(
                    () -> {
                        java.awt.image.BufferedImage result = null;
                        try {
                            if (valid.getAsBoolean()) {
                                var source = MediaImages.load(url);
                                if (source != null) {
                                    int side = 256;
                                    result =
                                            new java.awt.image.BufferedImage(
                                                    side,
                                                    side,
                                                    java.awt.image.BufferedImage.TYPE_INT_RGB);
                                    Graphics2D g = result.createGraphics();
                                    g.setRenderingHint(
                                            RenderingHints.KEY_INTERPOLATION,
                                            RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                                    double scale =
                                            Math.max(
                                                    (double) side / source.getWidth(),
                                                    (double) side / source.getHeight());
                                    int w = (int) Math.ceil(source.getWidth() * scale),
                                            h = (int) Math.ceil(source.getHeight() * scale);
                                    g.drawImage(source, (side - w) / 2, (side - h) / 2, w, h, null);
                                    g.dispose();
                                }
                            }
                        } catch (Exception ignored) {
                        }
                        var image = result;
                        SwingUtilities.invokeLater(
                                () -> {
                                    pending.remove(url);
                                    if (!valid.getAsBoolean()) {
                                        return;
                                    }
                                    if (image != null) {
                                        covers.put(url, image);
                                    } else if (failed.size() < 128) {
                                        failed.add(url);
                                    }
                                    list.repaint();
                                });
                    });
        } catch (java.util.concurrent.RejectedExecutionException ex) {
            pending.remove(url);
        }
        return null;
    }

    public void removeNotify() {
        artwork.shutdownNow();
        covers.clear();
        pending.clear();
        failed.clear();
        super.removeNotify();
    }

    private Integer next;
    private boolean loading;
    private int hovered = -1;

    PlaylistLibrary(
            SpotifyApi api,
            ExecutorService worker,
            BooleanSupplier valid,
            Consumer<String> selected,
            Runnable authorize) {
        this.api = api;
        this.worker = worker;
        this.valid = valid;
        setOpaque(false);
        setLayout(new BorderLayout(0, 8));
        JPanel heading = UiKit.clear();
        heading.setLayout(new BorderLayout(0, 8));
        heading.add(
                UiKit.label("SUA BIBLIOTECA · ESCOLHA UMA PLAYLIST", 11, UiKit.GREEN),
                BorderLayout.NORTH);
        JPanel actions = UiKit.clear();
        actions.setLayout(new FlowLayout(FlowLayout.LEFT, 6, 0));
        refresh = UiKit.button("Atualizar", false, () -> load(0));
        more =
                UiKit.button(
                        "Ver mais",
                        false,
                        () -> {
                            if (next != null) {
                                load(next);
                            }
                        });
        more.setEnabled(false);
        actions.add(refresh);
        actions.add(more);
        actions.add(UiKit.button("Autorizar playlists", false, authorize));
        heading.add(actions, BorderLayout.CENTER);
        add(heading, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setOpaque(false);
        list.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        list.setVisibleRowCount(-1);
        list.setFixedCellWidth(210);
        list.setFixedCellHeight(280);
        list.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        list.addMouseMotionListener(
                new java.awt.event.MouseMotionAdapter() {
                    public void mouseMoved(java.awt.event.MouseEvent e) {
                        int index = list.locationToIndex(e.getPoint());
                        if (index >= 0
                                && !list.getCellBounds(index, index).contains(e.getPoint())) {
                            index = -1;
                        }
                        if (hovered != index) {
                            hovered = index;
                            list.repaint();
                        }
                        list.setToolTipText(
                                index >= 0
                                                && list.getCellBounds(index, index)
                                                        .contains(e.getPoint())
                                        ? model.get(index).name()
                                        : null);
                    }
                });
        list.addMouseListener(
                new java.awt.event.MouseAdapter() {
                    public void mouseExited(java.awt.event.MouseEvent e) {
                        hovered = -1;
                        list.repaint();
                    }
                });
        list.getAccessibleContext().setAccessibleName("Playlists da conta Spotify");
        list.setCellRenderer(
                (source, value, index, chosen, focus) ->
                        PlaylistUi.row(value, chosen, focus || index == hovered, cover(value)));
        list.addListSelectionListener(
                e -> {
                    if (!e.getValueIsAdjusting() && list.getSelectedValue() != null) {
                        selected.accept(list.getSelectedValue().uri());
                    }
                });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport()
                .addComponentListener(
                        new java.awt.event.ComponentAdapter() {
                            public void componentResized(java.awt.event.ComponentEvent e) {
                                int width = scroll.getViewport().getWidth();
                                int desired = Math.max(190, 210 * KnobSettings.widgetScale() / 100);
                                int columns = Math.max(1, width / desired);
                                int cell = Math.max(150, width / columns);
                                list.setFixedCellWidth(cell);
                                list.setFixedCellHeight(
                                        cell + 70 + Math.max(0, KnobSettings.fontScale() - 100));
                            }
                        });
        scroll.setPreferredSize(new Dimension(800, 310));
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        JPanel frame = UiKit.card();
        frame.setLayout(new BorderLayout());
        frame.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        frame.add(scroll);
        add(frame, BorderLayout.CENTER);
        status.wrapWidth(510);
        add(status, BorderLayout.SOUTH);
        addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        status.wrapWidth(Math.max(240, getWidth() - 8));
                    }
                });
    }

    void activate(Consumer<SpotifyApi.Playlist> action) {
        list.addMouseListener(
                new java.awt.event.MouseAdapter() {
                    public void mouseClicked(java.awt.event.MouseEvent e) {
                        if (!SwingUtilities.isLeftMouseButton(e)) {
                            return;
                        }
                        int index = list.locationToIndex(e.getPoint());
                        if (index >= 0 && list.getCellBounds(index, index).contains(e.getPoint())) {
                            action.accept(model.get(index));
                        }
                    }
                });
        list.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke("ENTER"), "play-chosen");
        list.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke("SPACE"), "play-chosen");
        list.getActionMap()
                .put(
                        "play-chosen",
                        new AbstractAction() {
                            public void actionPerformed(java.awt.event.ActionEvent e) {
                                var chosen = list.getSelectedValue();
                                if (chosen != null) {
                                    action.accept(chosen);
                                }
                            }
                        });
    }

    SpotifyApi.Playlist selection() {
        return list.getSelectedValue();
    }

    void load(int offset) {
        if (loading || !valid.getAsBoolean()) {
            return;
        }
        loading = true;
        refresh.setEnabled(false);
        more.setEnabled(false);
        status.setText("Buscando playlists da sua conta…");
        worker.submit(
                () -> {
                    try {
                        var page = api.playlists(offset);
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!valid.getAsBoolean()) {
                                        return;
                                    }
                                    loading = false;
                                    refresh.setEnabled(true);
                                    if (offset == 0) {
                                        model.clear();
                                    }
                                    for (var playlist : page.items()) {
                                        if (model.size() < 5000) {
                                            model.addElement(playlist);
                                        }
                                    }
                                    next = model.size() < 5000 ? page.nextOffset() : null;
                                    more.setEnabled(next != null);
                                    status.setText(
                                            model.isEmpty()
                                                    ? "Nenhuma playlist disponível. Você também pode colar um link abaixo."
                                                    : model.size()
                                                            + " playlists carregadas. Selecione uma e confirme para tocar."
                                                            + (!api.playlistScope()
                                                                    ? " Autorize playlists para incluir as privadas."
                                                                    : ""));
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!valid.getAsBoolean()) {
                                        return;
                                    }
                                    loading = false;
                                    refresh.setEnabled(true);
                                    more.setEnabled(next != null);
                                    status.setText(
                                            ex instanceof java.io.IOException
                                                    ? "Sem conexão com o Spotify. Reconecte a internet e clique em Atualizar."
                                                    : ex instanceof SpotifyApi.ApiError error
                                                                    && error.status == 403
                                                            ? "Spotify não autorizou a leitura. Clique em Autorizar playlists; o campo de link continua disponível."
                                                            : "Não foi possível carregar as playlists. Tente Atualizar ou use um link.");
                                });
                    }
                });
    }
}

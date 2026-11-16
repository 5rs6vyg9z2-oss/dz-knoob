package pessoal.spotify;

import java.awt.*;
import java.util.concurrent.ExecutorService;

import javax.swing.*;

/** Recuperação explícita: nenhum link é aberto ou executado como comando. */
final class PlaylistRecovery {
    private JDialog dialog;
    private boolean automatic;
    private final java.util.concurrent.atomic.AtomicLong returnRevision =
            new java.util.concurrent.atomic.AtomicLong();

    void profileChanged(String name) {
        if (!name.equals("Música")) {
            returnRevision.incrementAndGet();
            if (automatic && dialog != null) {
                dialog.dispose();
            }
        }
    }

    void returnedToMusic(ControlPanel owner, SpotifyApi api, ExecutorService worker) {
        if (ControlMode.local() || !api.connected()) {
            offerLocal(owner);
        } else {
            offer(owner, api, worker, false, true);
        }
    }

    void offer(ControlPanel owner, SpotifyApi api, ExecutorService worker) {
        offer(owner, api, worker, true);
    }

    void offer(ControlPanel owner, SpotifyApi api, ExecutorService worker, boolean recovery) {
        offer(owner, api, worker, recovery, false);
    }

    private void offer(
            ControlPanel owner,
            SpotifyApi api,
            ExecutorService worker,
            boolean recovery,
            boolean returning) {
        long ticket = AppAccess.ticket();
        long revision = returnRevision.get();
        onUi(
                () -> {
                    if (!AppAccess.active()
                            || ticket != AppAccess.generation()
                            || ControlMode.local()
                            || returning
                                    && (revision != returnRevision.get()
                                            || !Main.activeControlProfile().equals("Música"))) {
                        return;
                    }
                    if (dialog != null && dialog.isDisplayable()) {
                        if (returning && !automatic) {
                            dialog.dispose();
                        } else {
                            dialog.toFront();
                            return;
                        }
                    }
                    if (!returning) {
                        owner.open();
                    }
                    JDialog current =
                            new JDialog(returning ? null : owner, "Iniciar uma playlist", false);
                    dialog = current;
                    automatic = returning;
                    current.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
                    JPanel body = UiKit.card();
                    body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
                    body.add(
                            UiKit.label(
                                    returning
                                            ? "De volta à sua música"
                                            : "Qual será a próxima playlist?",
                                    25,
                                    UiKit.WHITE));
                    body.add(Box.createVerticalStrut(12));
                    WrappingLabel explanation =
                            new WrappingLabel(
                                    recovery
                                            ? "O Spotify está aberto, mas não foi possível retomar uma lista de reprodução. Deseja iniciar uma playlist?"
                                            : returning
                                                    ? "Clique na playlist que quer ouvir. Este convite fecha assim que você escolhe."
                                                    : "Escolha uma playlist da sua conta para iniciar no aparelho Spotify selecionado.",
                                    15,
                                    UiKit.WHITE);
                    explanation.wrapWidth(830);
                    body.add(explanation);
                    body.add(Box.createVerticalStrut(16));
                    WrappingLabel help =
                            new WrappingLabel(
                                    "Escolha uma playlist da conta para começar. O Spotify não informa quais estão baixadas. Para iniciar por este painel, mantenha a conexão com a internet.",
                                    12,
                                    UiKit.MUTED);
                    help.wrapWidth(830);
                    body.add(help);
                    body.add(Box.createVerticalStrut(16));
                    JTextField link = PlaylistUi.link(api.recoveryPlaylist());
                    link.getAccessibleContext().setAccessibleName("Link da playlist do Spotify");
                    body.add(link);
                    body.add(Box.createVerticalStrut(12));
                    body.remove(link);
                    body.remove(body.getComponentCount() - 1);
                    java.util.concurrent.atomic.AtomicBoolean chosen =
                            new java.util.concurrent.atomic.AtomicBoolean();
                    java.util.function.BooleanSupplier context =
                            () ->
                                    AppAccess.active()
                                            && ticket == AppAccess.generation()
                                            && !ControlMode.local()
                                            && (!returning
                                                    || revision == returnRevision.get()
                                                            && Main.activeControlProfile()
                                                                    .equals("Música"));
                    java.util.function.BooleanSupplier valid =
                            () -> current.isDisplayable() && context.getAsBoolean();
                    PlaylistLibrary library =
                            new PlaylistLibrary(
                                    api,
                                    worker,
                                    valid,
                                    link::setText,
                                    () -> {
                                        current.dispose();
                                        owner.reauthorizeSpotify();
                                    });
                    body.add(library);
                    body.add(Box.createVerticalStrut(16));
                    body.add(
                            UiKit.label(
                                    "PLAYLIST ESCOLHIDA OU LINK · ALTERNATIVA MANUAL",
                                    10,
                                    UiKit.MUTED));
                    body.add(Box.createVerticalStrut(7));
                    body.add(link);
                    body.add(Box.createVerticalStrut(12));
                    WrappingLabel status =
                            new WrappingLabel(
                                    "A playlist será lembrada depois que iniciar com sucesso.",
                                    12,
                                    UiKit.MUTED);
                    status.wrapWidth(510);
                    body.add(status);
                    body.add(Box.createVerticalStrut(16));
                    JPanel actions = UiKit.clear();
                    actions.setLayout(new FlowLayout(FlowLayout.RIGHT, 8, 0));
                    JButton[] start = {null};
                    JButton button =
                            UiKit.button(
                                    "Tocar playlist",
                                    true,
                                    () -> {
                                        if (!valid.getAsBoolean()) {
                                            current.dispose();
                                            return;
                                        }
                                        final String uri;
                                        try {
                                            uri = SpotifyApi.playlistUri(link.getText());
                                        } catch (IllegalArgumentException ex) {
                                            status.setText(ex.getMessage());
                                            return;
                                        }
                                        if (!chosen.compareAndSet(false, true)) {
                                            return;
                                        }
                                        start[0].setEnabled(false);
                                        link.setEnabled(false);
                                        status.setText(
                                                "Iniciando a playlist no aparelho Spotify selecionado…");
                                        worker.submit(
                                                () -> {
                                                    try {
                                                        AppAccess.require(ticket);
                                                        if (!(returning ? context : valid)
                                                                .getAsBoolean()) {
                                                            throw new IllegalStateException(
                                                                    "A seleção de playlist foi encerrada.");
                                                        }
                                                        api.startPlaylist(uri);
                                                        SwingUtilities.invokeLater(
                                                                () -> {
                                                                    if (AppAccess.active()
                                                                            && ticket
                                                                                    == AppAccess
                                                                                            .generation()) {
                                                                        owner.message(
                                                                                "Playlist iniciada no Spotify.",
                                                                                false);
                                                                        owner.refreshPlayer();
                                                                    }
                                                                    current.dispose();
                                                                });
                                                    } catch (Exception ex) {
                                                        SwingUtilities.invokeLater(
                                                                () -> {
                                                                    if (!context.getAsBoolean()) {
                                                                        current.dispose();
                                                                        return;
                                                                    }
                                                                    if (returning) {
                                                                        Main.notifyPlaylist(
                                                                                "Não foi possível iniciar a playlist: "
                                                                                        + (ex
                                                                                                                .getMessage()
                                                                                                        == null
                                                                                                ? "tente novamente no Spotify."
                                                                                                : ex
                                                                                                        .getMessage()),
                                                                                true);
                                                                        return;
                                                                    }
                                                                    chosen.set(false);
                                                                    start[0].setEnabled(true);
                                                                    link.setEnabled(true);
                                                                    status.setText(
                                                                            ex.getMessage() == null
                                                                                    ? "Não foi possível iniciar. Tente reproduzir a playlist no Spotify."
                                                                                    : ex
                                                                                            .getMessage());
                                                                });
                                                    }
                                                });
                                        if (returning) {
                                            current.dispose();
                                        }
                                    });
                    start[0] = button;
                    if (returning) {
                        library.activate(
                                playlist -> {
                                    link.setText(playlist.uri());
                                    button.doClick(0);
                                });
                    }
                    actions.add(UiKit.button("Agora não", false, current::dispose));
                    actions.add(button);
                    body.add(actions);
                    for (Component child : body.getComponents()) {
                        if (child instanceof JComponent component) {
                            component.setAlignmentX(Component.LEFT_ALIGNMENT);
                        }
                    }
                    current.setContentPane(new JScrollPane(body));
                    current.setSize(940, 850);
                    current.setMinimumSize(new Dimension(700, 560));
                    PlaylistUi.finish(current, "Sua biblioteca de música");
                    current.addComponentListener(
                            new java.awt.event.ComponentAdapter() {
                                public void componentResized(java.awt.event.ComponentEvent e) {
                                    int width = Math.max(250, body.getWidth() - 44);
                                    explanation.wrapWidth(width);
                                    help.wrapWidth(width);
                                    status.wrapWidth(width);
                                }
                            });
                    current.setLocationRelativeTo(returning ? null : owner);
                    if (returning) {
                        current.setAlwaysOnTop(true);
                    }
                    current.getRootPane().setDefaultButton(button);
                    current.setVisible(true);
                    if (returning) {
                        current.toFront();
                        current.requestFocus();
                    }
                    library.load(0);
                });
    }

    private static void onUi(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
        } else {
            SwingUtilities.invokeLater(action);
        }
    }

    private void offerLocal(ControlPanel owner) {
        long ticket = AppAccess.ticket();
        long revision = returnRevision.get();
        onUi(
                () -> {
                    if (!AppAccess.active()
                            || AppAccess.ticket() != ticket
                            || !Main.activeControlProfile().equals("Música")) {
                        return;
                    }
                    if (dialog != null && dialog.isDisplayable()) {
                        if (!automatic) {
                            dialog.dispose();
                        } else {
                            dialog.toFront();
                            return;
                        }
                    }
                    String service = WorkMode.service();
                    JDialog current = new JDialog((Frame) null, "De volta à música", false);
                    dialog = current;
                    automatic = true;
                    JPanel body = UiKit.card();
                    body.setLayout(new BorderLayout(0, 16));
                    body.add(
                            UiKit.label("Escolha sua próxima playlist", 22, UiKit.WHITE),
                            BorderLayout.NORTH);
                    WrappingLabel help =
                            new WrappingLabel(
                                    "Você voltou para Música. Neste modo, escolha a playlist dentro do "
                                            + service
                                            + "; a integração atual não lê sua biblioteca por aqui.",
                                    14,
                                    UiKit.MUTED);
                    help.wrapWidth(480);
                    body.add(help);
                    JPanel actions = UiKit.clear();
                    actions.setLayout(new FlowLayout(FlowLayout.RIGHT));
                    actions.add(UiKit.button("Agora não", false, current::dispose));
                    actions.add(
                            UiKit.button(
                                    "Abrir meu player",
                                    true,
                                    () -> {
                                        try {
                                            AppAccess.require(ticket);
                                            if (!Main.activeControlProfile().equals("Música")) {
                                                current.dispose();
                                                return;
                                            }
                                            if (service.equalsIgnoreCase("Spotify")) {
                                                SpotifyClient.open();
                                            } else {
                                                var selected =
                                                        MusicServices.ALL.stream()
                                                                .filter(
                                                                        s ->
                                                                                s.name()
                                                                                        .equalsIgnoreCase(
                                                                                                service))
                                                                .findFirst()
                                                                .orElseThrow(
                                                                        () ->
                                                                                new IllegalStateException(
                                                                                        "Abra o player escolhido para selecionar sua playlist."));
                                                MusicServices.open(selected);
                                            }
                                            current.dispose();
                                        } catch (Exception ex) {
                                            help.setText(ex.getMessage());
                                        }
                                    }));
                    body.add(actions, BorderLayout.SOUTH);
                    current.setContentPane(body);
                    current.setSize(570, 350);
                    PlaylistUi.finish(current, "De volta à música");
                    current.setLocationRelativeTo(null);
                    current.setAlwaysOnTop(true);
                    current.setVisible(true);
                    current.toFront();
                });
    }
}

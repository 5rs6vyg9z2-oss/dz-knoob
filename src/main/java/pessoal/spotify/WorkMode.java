package pessoal.spotify;

import com.sun.jna.platform.win32.Shell32;

import java.awt.*;
import java.util.*;
import java.util.concurrent.*;

import javax.swing.*;

/** Convite explícito, sem pesquisa ou reprodução até o usuário aceitar. */
final class WorkMode {
    private static final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "work-focus");
                        t.setDaemon(true);
                        return t;
                    });
    private static JDialog popup;

    static String service() {
        LocalPlayers.Player player = LocalPlayers.chosen();
        if (player == null) {
            player = PlayerProfile.displayed();
        }
        if (player == null || !ControlMode.local() && PlayerRouting.spotify(player)) {
            return "Spotify";
        }
        try {
            var identity = PlayerProfile.get(player);
            if (identity != null
                    && MusicServices.ALL.stream()
                            .anyMatch(s -> s.name().equalsIgnoreCase(identity.service()))) {
                return identity.service();
            }
        } catch (Exception ignored) {
        }
        String name = player.name().toLowerCase(Locale.ROOT);
        if (name.contains("spotify")) {
            return "Spotify";
        }
        if (name.contains("tidal")) {
            return "TIDAL";
        }
        if (name.contains("deezer")) {
            return "Deezer";
        }
        if (name.contains("amazon")) {
            return "Amazon Music";
        }
        if (name.contains("apple")) {
            return "Apple Music";
        }
        return player.name();
    }

    private static final ExecutorService focusWorker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "work-dnd");
                        t.setDaemon(true);
                        return t;
                    });
    private static final java.util.concurrent.atomic.AtomicLong focusRevision =
            new java.util.concurrent.atomic.AtomicLong();
    private static volatile boolean ownsDnd;
    private static volatile boolean focusWanted;

    static {
        Runtime.getRuntime()
                .addShutdownHook(
                        new Thread(
                                () -> {
                                    if (ownsDnd) {
                                        try {
                                            WindowsDnd.set(false);
                                        } catch (Exception ignored) {
                                        }
                                    }
                                },
                                "restore-work-dnd"));
    }

    static void modeChanged(String before, String after) {
        if (before.equals("Trabalho") && !after.equals("Trabalho")) {
            leave();
        } else if (!before.equals("Trabalho") && after.equals("Trabalho")) {
            focus(true);
        }
    }

    static void leave() {
        focus(false);
        SwingUtilities.invokeLater(
                () -> {
                    if (popup != null) {
                        popup.dispose();
                    }
                });
    }

    static void verifyNativeLifecycle() throws Exception {
        String before = WindowsDnd.profile();
        try {
            AppAccess.resume();
            modeChanged("Música", "Trabalho");
            focusWorker.submit(() -> {}).get(10, TimeUnit.SECONDS);
            if (!WindowsDnd.profile().endsWith(".PriorityOnly")) {
                throw new AssertionError("Entrada em Trabalho não ativou Não perturbe");
            }
            modeChanged("Trabalho", "Jogos");
            focusWorker.submit(() -> {}).get(10, TimeUnit.SECONDS);
            if (!WindowsDnd.profile().endsWith(".Unrestricted")) {
                throw new AssertionError("Saída de Trabalho não desativou Não perturbe");
            }
            System.out.println(
                    "WORK_DND_LIFECYCLE_OK: entrada em Trabalho ativa; saída para Jogos desativa automaticamente, sem abrir Configurações.");
        } finally {
            AppAccess.logout();
            WindowsDnd.restoreTestState(before);
        }
    }

    private static void focus(boolean enabled) {
        focusWanted = enabled;
        long version = focusRevision.incrementAndGet();
        long ticket = AppAccess.ticket();
        focusWorker.submit(
                () -> {
                    String status;
                    try {
                        if (enabled) {
                            if (version != focusRevision.get()
                                    || !AppAccess.active()
                                    || AppAccess.ticket() != ticket) {
                                return;
                            }
                            WindowsDnd.set(true);
                            ownsDnd = true;
                            if (version != focusRevision.get()
                                    || !focusWanted
                                    || !AppAccess.active()
                                    || AppAccess.ticket() != ticket) {
                                WindowsDnd.set(false);
                                ownsDnd = false;
                                return;
                            }
                            status = "Não perturbe ativado automaticamente.";
                        } else {
                            if (ownsDnd) {
                                WindowsDnd.set(false);
                                ownsDnd = false;
                            }
                            status = "Não perturbe desativado ao sair de Trabalho.";
                        }
                    } catch (Exception ex) {
                        status = "Não foi possível alterar o Não perturbe: " + ex.getMessage();
                    }
                    String result = status;
                    SwingUtilities.invokeLater(
                            () -> {
                                if (version != focusRevision.get()) {
                                    return;
                                }
                                Main.gameMessage(result);
                                if (popup != null && popup.isDisplayable()) {
                                    Object label =
                                            popup.getRootPane().getClientProperty("focus.status");
                                    if (label instanceof WrappingLabel text) {
                                        text.setText(result);
                                    }
                                }
                            });
                });
    }

    static void request(SpotifyApi api) {
        if (!AppAccess.active() || !Main.activeControlProfile().equals("Trabalho")) {
            return;
        }
        if (popup != null && popup.isDisplayable()) {
            popup.toFront();
            return;
        }
        long ticket = AppAccess.ticket();
        String chosen = service();
        if (!KnobSettings.workPlaylist().isBlank()
                && chosen.equalsIgnoreCase("Spotify")
                && !ControlMode.local()
                && api.playbackAuthorized()) {
            String uri = KnobSettings.workPlaylist();
            worker.submit(
                    () -> {
                        try {
                            AppAccess.require(ticket);
                            if (!valid(ticket) || !service().equalsIgnoreCase(chosen)) {
                                return;
                            }
                            api.startPlaylist(uri);
                            SwingUtilities.invokeLater(
                                    () -> {
                                        if (valid(ticket)) {
                                            Main.gameMessage(
                                                    "Trilha de Trabalho: "
                                                            + KnobSettings.workPlaylistName());
                                        }
                                    });
                        } catch (Exception ex) {
                            SwingUtilities.invokeLater(
                                    () -> {
                                        if (valid(ticket)) {
                                            show(api, ticket, chosen);
                                            Main.gameMessage(
                                                    "Não foi possível iniciar sua playlist: "
                                                            + ex.getMessage());
                                        }
                                    });
                        }
                    });
            return;
        }
        show(api, ticket, chosen);
        if (ownsDnd) {
            Object label = popup.getRootPane().getClientProperty("focus.status");
            if (label instanceof WrappingLabel text) {
                text.setText("Não perturbe ativado automaticamente.");
            }
        }
    }

    private static boolean valid(long ticket) {
        return AppAccess.active()
                && AppAccess.ticket() == ticket
                && Main.activeControlProfile().equals("Trabalho");
    }

    private static void show(SpotifyApi api, long ticket, String service) {
        JDialog dialog = new JDialog((Frame) null, "Modo Trabalho", false);
        popup = dialog;
        dialog.setFocusableWindowState(false);
        JPanel root = UiKit.card();
        root.setLayout(new BorderLayout(0, 14));
        WrappingLabel heading =
                new WrappingLabel(
                        "Sua trilha de Trabalho: " + KnobSettings.workPlaylistName(),
                        18,
                        UiKit.WHITE);
        heading.wrapWidth(360);
        root.add(heading, BorderLayout.NORTH);
        WrappingLabel status =
                new WrappingLabel(
                        ownsDnd
                                ? "Não perturbe ativado. Sua playlist está pronta."
                                : "Ativando o Não perturbe do Windows…",
                        12,
                        UiKit.MUTED);
        status.wrapWidth(360);
        root.add(status, BorderLayout.CENTER);
        dialog.getRootPane().putClientProperty("focus.status", status);
        JPanel actions = UiKit.clear();
        actions.setLayout(new GridLayout(1, 2, 10, 0));
        JButton yes =
                UiKit.button(
                        KnobSettings.workPlaylist().isBlank()
                                ? "Escolher playlist"
                                : "Reproduzir playlist",
                        true,
                        () -> {});
        yes.addActionListener(
                e -> {
                    if (!valid(ticket) || !service.equalsIgnoreCase(service())) {
                        status.setText("O perfil ou player mudou. Abra novamente a sugestão.");
                        return;
                    }
                    String uri = KnobSettings.workPlaylist();
                    if (uri.isBlank()
                            && service.equalsIgnoreCase("Spotify")
                            && !ControlMode.local()
                            && api.playbackAuthorized()) {
                        dialog.dispose();
                        Main.chooseWorkPlaylist();
                        return;
                    }
                    yes.setEnabled(false);
                    worker.submit(
                            () -> {
                                try {
                                    AppAccess.require(ticket);
                                    if (!valid(ticket) || !service.equalsIgnoreCase(service())) {
                                        throw new IllegalStateException(
                                                "O perfil ou player mudou.");
                                    }
                                    String result;
                                    if (!uri.isBlank() && service.equalsIgnoreCase("Spotify")) {
                                        if (!ControlMode.local() && api.playbackAuthorized()) {
                                            api.startPlaylist(uri);
                                            result =
                                                    "Playlist iniciada: "
                                                            + KnobSettings.workPlaylistName();
                                        } else {
                                            openPlaylist(uri);
                                            result =
                                                    "Sua playlist foi aberta no Spotify. Dê play nele; o modo gratuito não inicia playlists pela API.";
                                        }
                                    } else {
                                        openSearch(searchUri(service));
                                        result =
                                                "Pesquisa lo-fi aberta no "
                                                        + service
                                                        + ". Escolha uma playlist e dê play; esse player não permite iniciar pela integração atual.";
                                    }
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                if (valid(ticket) && dialog.isDisplayable()) {
                                                    status.setText(result);
                                                    Main.gameMessage(result);
                                                    yes.setEnabled(true);
                                                }
                                            });
                                } catch (Exception ex) {
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                if (valid(ticket) && dialog.isDisplayable()) {
                                                    status.setText(
                                                            "Não foi possível iniciar: "
                                                                    + ex.getMessage());
                                                    yes.setEnabled(true);
                                                }
                                            });
                                }
                            });
                });
        actions.add(yes);
        actions.add(UiKit.button("Agora não", false, dialog::dispose));
        root.add(actions, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(450, 300);
        PlaylistUi.finish(dialog, "Sua trilha de Trabalho");
        Rectangle screen =
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        dialog.setLocation(
                screen.x + screen.width - dialog.getWidth() - 18,
                screen.y + screen.height - dialog.getHeight() - 18);
        dialog.setAlwaysOnTop(true);
        dialog.setVisible(true);
    }

    private static void openPlaylist(String uri) {
        String checked = SpotifyApi.playlistUri(uri);
        var result = Shell32.INSTANCE.ShellExecute(null, "open", checked, null, null, 1);
        if (result == null || result.longValue() <= 32) {
            throw new IllegalStateException("Não foi possível abrir sua playlist no Spotify.");
        }
    }

    static String searchUri(String service) {
        return switch (service.toLowerCase(Locale.ROOT)) {
            case "spotify" -> "spotify:search:lo-fi";
            case "youtube music" -> "https://music.youtube.com/search?q=lo-fi";
            case "youtube" -> "https://www.youtube.com/results?search_query=lo-fi+playlist";
            case "soundcloud" -> "https://soundcloud.com/search/sets?q=lo-fi";
            case "deezer" -> "https://www.deezer.com/search/lo-fi/playlist";
            case "tidal" -> "https://listen.tidal.com/search?q=lo-fi";
            case "apple music" -> "https://music.apple.com/us/search?term=lo-fi";
            case "amazon music" -> "https://music.amazon.com/search/lo-fi";
            default ->
                    throw new IllegalStateException(
                            "O player escolhido não oferece pesquisa externa. Pesquise lo-fi dentro dele.");
        };
    }

    private static void openSearch(String uri) {
        if (!Set.of(
                        "Spotify",
                        "YouTube Music",
                        "YouTube",
                        "SoundCloud",
                        "Deezer",
                        "TIDAL",
                        "Apple Music",
                        "Amazon Music")
                .stream()
                .anyMatch(s -> searchUri(s).equals(uri))) {
            throw new IllegalArgumentException("Pesquisa inválida.");
        }
        var result = Shell32.INSTANCE.ShellExecute(null, "open", uri, null, null, 1);
        if (result == null || result.longValue() <= 32) {
            throw new IllegalStateException("Não foi possível abrir o serviço de música.");
        }
    }

    static void verify() {
        if (!Main.holdAction("Trabalho", "Jogos").equals("Trabalho")
                || !Main.holdAction("Música", "Trabalho").equals("Trabalho")
                || !Main.holdAction("Música", "").isEmpty()
                || !Main.holdAction("Jogos", "Trabalho").equals("Música")) {
            throw new AssertionError("Trabalho abriu seleção de jogos");
        }
        for (String bad : java.util.List.of("cmd.exe", "https://evil.example", "Spotify;whoami")) {
            try {
                searchUri(bad);
                throw new AssertionError("Serviço externo aceito");
            } catch (IllegalStateException expected) {
            }
        }
        var result =
                HttpJson.object(
                        "{\"playlists\":{\"items\":[null,{\"uri\":\"file:///bad\"},{\"name\":\"Lo-fi\",\"uri\":\"spotify:playlist:1234567890123456789012\"}]}}");
        if (!SpotifyApi.lofiResult(result).name().equals("Lo-fi")) {
            throw new AssertionError();
        }
        System.out.println(
                "WORK_OK: Trabalho/Música/Jogos separados, pesquisa limitada ao serviço escolhido e playlists validadas.");
    }
}

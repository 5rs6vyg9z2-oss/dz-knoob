package pessoal.spotify;

import com.sun.jna.platform.win32.Shell32;

import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;

import javax.swing.*;

/** Troca explícita por pressão longa; executa somente protocolos conhecidos dos launchers. */
final class GameSwitch {
    private static final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "game-switch");
                        t.setDaemon(true);
                        return t;
                    });
    private static boolean busy;
    private static long generation;
    private static JDialog dialog;

    static void toggle() {
        enter();
    }

    static void cancel() {
        generation++;
        busy = false;
        if (dialog != null) {
            dialog.dispose();
        }
    }

    static void enter() {
        if (!AppAccess.active()) {
            return;
        }
        cancel();
        try {
            Main.forceProfile("Jogos");
        } catch (Exception ex) {
            message(ex.getMessage());
            return;
        }
        long expected = ++generation;
        busy = true;
        long ticket = AppAccess.ticket();
        worker.submit(
                () -> {
                    try {
                        List<InstalledGames.Game> games = InstalledGames.refresh();
                        Set<String> running = new HashSet<>();
                        try (var processes = ProcessHandle.allProcesses()) {
                            processes.forEach(
                                    p ->
                                            p.info()
                                                    .command()
                                                    .ifPresent(
                                                            command -> {
                                                                try {
                                                                    String exe =
                                                                            Path.of(command)
                                                                                    .getFileName()
                                                                                    .toString();
                                                                    if (!exe.equalsIgnoreCase(
                                                                                    "javaw.exe")
                                                                            || AudioSessions
                                                                                    .minecraftJava(
                                                                                            (int)
                                                                                                    p
                                                                                                            .pid())) {
                                                                        running.add(
                                                                                exe.toLowerCase(
                                                                                        Locale
                                                                                                .ROOT));
                                                                    }
                                                                } catch (Exception ignored) {
                                                                }
                                                            }));
                        }
                        List<InstalledGames.Game> open =
                                games.stream()
                                        .filter(
                                                g ->
                                                        g.executables().stream()
                                                                .anyMatch(
                                                                        exe ->
                                                                                running.contains(
                                                                                        exe
                                                                                                .toLowerCase(
                                                                                                        Locale
                                                                                                                .ROOT))))
                                        .toList();
                        String foreground = ForegroundApp.executable();
                        List<InstalledGames.Game> focused =
                                open.stream()
                                        .filter(
                                                g ->
                                                        g.executables().stream()
                                                                .anyMatch(
                                                                        foreground
                                                                                ::equalsIgnoreCase))
                                        .toList();
                        InstalledGames.Game target =
                                focused.size() == 1
                                        ? focused.get(0)
                                        : open.size() == 1 ? open.get(0) : null;
                        String exe =
                                target == null
                                        ? null
                                        : target.executables().stream()
                                                .filter(e -> e.equalsIgnoreCase(foreground))
                                                .findFirst()
                                                .orElseGet(
                                                        () ->
                                                                target.executables().stream()
                                                                        .filter(
                                                                                e ->
                                                                                        running
                                                                                                .contains(
                                                                                                        e
                                                                                                                .toLowerCase(
                                                                                                                        Locale
                                                                                                                                .ROOT)))
                                                                        .findFirst()
                                                                        .orElse(
                                                                                target.executables()
                                                                                        .get(0)));
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (expected != generation) {
                                        return;
                                    }
                                    busy = false;
                                    if (!valid(ticket)) {
                                        return;
                                    }
                                    if (target != null) {
                                        activate(target, exe, ticket);
                                    } else {
                                        choose(
                                                open.isEmpty() ? games : open,
                                                open.isEmpty(),
                                                ticket);
                                    }
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (expected != generation) {
                                        return;
                                    }
                                    busy = false;
                                    if (valid(ticket)) {
                                        message(ex.getMessage());
                                    }
                                });
                    }
                });
    }

    private static boolean valid(long ticket) {
        return AppAccess.active()
                && AppAccess.ticket() == ticket
                && ControlProfiles.active().equals("Jogos");
    }

    private static void activate(InstalledGames.Game game, String exe, long ticket) {
        try {
            AppAccess.require(ticket);
            var previous = ControlProfiles.profile("Jogos");
            ControlProfiles.save(
                    "Jogos",
                    new ControlProfiles.Profile(
                            Main.activeBindings(),
                            previous.step(),
                            previous.interval(),
                            exe,
                            ControlProfiles.Behavior.APP_AUDIO),
                    ControlProfiles.automatic());
            Main.forceProfile("Jogos");
            message(
                    "Modo Jogos: "
                            + game.name()
                            + ". O giro controla somente o áudio do jogo. Continue segurando até 2,4 s para Trabalho.");
        } catch (Exception ex) {
            message(ex.getMessage());
        }
    }

    private static void choose(List<InstalledGames.Game> games, boolean launch, long ticket) {
        if (dialog != null && dialog.isDisplayable()) {
            dialog.toFront();
            return;
        }
        dialog = new JDialog((Frame) null, "Modo Jogos", false);
        JDialog current = dialog;
        JPanel root = UiKit.card();
        root.setLayout(new BorderLayout(0, 16));
        WrappingLabel hint =
                new WrappingLabel(
                        launch
                                ? "Nenhum jogo foi identificado em execução. Qual jogo você quer abrir e controlar?"
                                : "Há mais de um jogo em execução. Qual deles você quer controlar?",
                        14,
                        UiKit.MUTED);
        hint.wrapWidth(480);
        root.add(hint, BorderLayout.NORTH);
        JComboBox<InstalledGames.Game> options =
                new JComboBox<>(games.toArray(InstalledGames.Game[]::new));
        options.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        options.setBackground(UiKit.bg());
        options.setForeground(UiKit.text());
        options.setRenderer(
                new DefaultListCellRenderer() {
                    public Component getListCellRendererComponent(
                            JList<?> list,
                            Object value,
                            int index,
                            boolean selected,
                            boolean focus) {
                        JLabel label =
                                (JLabel)
                                        super.getListCellRendererComponent(
                                                list, value, index, selected, focus);
                        label.putClientProperty("html.disable", true);
                        return label;
                    }
                });
        root.add(options, BorderLayout.CENTER);
        JButton confirm =
                UiKit.button(
                        launch ? "Abrir e controlar" : "Controlar este jogo",
                        true,
                        () -> {
                            InstalledGames.Game game =
                                    (InstalledGames.Game) options.getSelectedItem();
                            if (game == null) {
                                return;
                            }
                            try {
                                AppAccess.require(ticket);
                                if (!valid(ticket)) {
                                    throw new IllegalStateException(
                                            "O modo mudou. Esta seleção de jogos foi cancelada.");
                                }
                                if (launch) {
                                    open(game.launch());
                                }
                                activate(game, game.executables().get(0), ticket);
                                current.dispose();
                            } catch (Exception ex) {
                                hint.setText(ex.getMessage());
                            }
                        });
        confirm.setEnabled(!games.isEmpty());
        root.add(confirm, BorderLayout.SOUTH);
        if (games.isEmpty()) {
            hint.setText(
                    "Nenhum jogo detectado. Abra-o manualmente ou associe seu .exe em Perfis de controles.");
        }
        current.setContentPane(root);
        current.setSize(560, 330);
        DialogStyle.install(current, "Escolha seu jogo", true);
        current.setLocationRelativeTo(null);
        current.setAlwaysOnTop(true);
        current.setVisible(true);
    }

    static boolean allowedLaunch(String uri) {
        return uri != null
                && (uri.matches("steam://rungameid/[0-9]{1,12}")
                        || uri.matches(
                                "com\\.epicgames\\.launcher://apps/[A-Za-z0-9_%+.-]{1,500}\\?action=launch&silent=true"));
    }

    private static void open(String uri) {
        if (!allowedLaunch(uri)) {
            throw new IllegalStateException(
                    "Este jogo ainda não tem abertura automática pelo launcher. Abra-o manualmente e segure o knob novamente.");
        }
        var result = Shell32.INSTANCE.ShellExecute(null, "open", uri, null, null, 1);
        if (result == null || result.longValue() <= 32) {
            throw new IllegalStateException(
                    "O Windows não conseguiu abrir o launcher desse jogo. Confira a instalação.");
        }
    }

    private static void message(String text) {
        Main.gameMessage(text);
    }

    static void verify() {
        KeyRouter.verify();
        for (String uri :
                List.of(
                        "steam://rungameid/123",
                        "com.epicgames.launcher://apps/abc? action=launch&silent=true"
                                .replace("? ", "?"))) {
            if (!allowedLaunch(uri)) {
                throw new AssertionError("Launcher válido recusado");
            }
        }
        for (String uri :
                List.of(
                        "cmd.exe",
                        "file:///C:/test.exe",
                        "steam://rungameid/123&exec=cmd",
                        "com.epicgames.launcher://apps/../bad?bad=true",
                        "")) {
            if (allowedLaunch(uri)) {
                throw new AssertionError("Launcher hostil aceito");
            }
        }
        System.out.println(
                "GAME_SWITCH_OK: pressão longa única, cliques curtos preservados e abertura limitada aos protocolos Steam/Epic.");
    }
}

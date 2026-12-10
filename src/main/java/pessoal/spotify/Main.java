package pessoal.spotify;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.PrintStream;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;

import javax.swing.JOptionPane;

public final class Main {
    private static FileChannel openLock() throws Exception {
        Path path = AppPaths.lock();
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(path)
                    || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("Arquivo de instância inválido.");
            }
        } else {
            SecureFiles.write(path, new byte[0]);
        }
        return FileChannel.open(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
    }

    private static volatile int step = 2;
    private static volatile long controlRevision;

    static int controlStep() {
        return step;
    }

    private static volatile ControlProfiles.Profile effectiveProfile;
    private static volatile String effectiveName = "Música";

    static String activeControlProfile() {
        return effectiveName;
    }

    static KeyBindings activeBindings() {
        var current = effectiveProfile;
        return current == null ? KnobSettings.bindings() : current.keys();
    }

    private static volatile String forcedProfile;
    private static final HoldCycle holdCycle = new HoldCycle();
    private static volatile String holdSelection = "";

    static void selectHoldMode(String name) {
        if (name.equals("Jogos") || name.equals("Trabalho")) {
            holdSelection = name;
        }
    }

    static String holdAction(String active, String selected) {
        return active.equals("Trabalho")
                ? "Trabalho"
                : active.equals("Jogos")
                        ? "Música"
                        : selected.equals("Trabalho") || selected.equals("Jogos") ? selected : "";
    }

    static void chooseWorkPlaylist() {
        if (panel != null) {
            panel.chooseWorkPlaylist();
        }
    }

    private static void holdMode(SpotifyApi api, int stage) {
        if (!AppAccess.active()) {
            return;
        }
        try {
            String target = holdCycle.next(activeControlProfile(), stage);
            if (target.equals("Jogos")) {
                GameSwitch.enter();
            } else {
                GameSwitch.cancel();
                forceProfile(target);
            }
            ProfileNotice.show(target);
        } catch (Exception ex) {
            gameMessage(ex.getMessage());
        }
    }

    static void forceProfile(String name) throws Exception {
        String before = effectiveName;
        ControlProfiles.select(name);
        forcedProfile = name;
        effectiveName = name;
        effectiveProfile = ControlProfiles.configured(name) ? ControlProfiles.profile(name) : null;
        selectHoldMode(name);
        WorkMode.modeChanged(before, name);
        if (panel != null) {
            panel.profileSelection(name);
            if (!before.equals("Trabalho") && name.equals("Trabalho")) {
                panel.workEntered();
            }
            if (!before.equals("Música") && name.equals("Música")) {
                panel.musicReturned();
            }
        }
    }

    static void notifyPlaylist(String text, boolean error) {
        if (panel != null) {
            panel.message(text, error);
        }
        if (SystemTray.isSupported()) {
            for (TrayIcon icon : SystemTray.getSystemTray().getTrayIcons()) {
                icon.displayMessage(
                        "DZ KnooB",
                        text,
                        error ? TrayIcon.MessageType.WARNING : TrayIcon.MessageType.INFO);
            }
        }
    }

    static void gameMessage(String text) {
        if (panel != null) {
            javax.swing.SwingUtilities.invokeLater(() -> panel.message(text, false));
        }
    }

    static String activeAudioTarget() {
        var profile = effectiveProfile;
        return profile != null && profile.behavior() == ControlProfiles.Behavior.APP_AUDIO
                ? profile.executable()
                : "";
    }

    private static void profileVolume(SpotifyApi api, int delta) throws Exception {
        var p = effectiveProfile;
        if (p != null && p.behavior() == ControlProfiles.Behavior.APP_AUDIO) {
            AudioSessions.adjust(
                    AudioSessions.application(p.executable()), delta, AppAccess.ticket());
            return;
        }
        if (p == null || p.behavior() == ControlProfiles.Behavior.MUSIC) {
            ControlMode.volume(api, delta);
            return;
        }
        if (delta == 0) {
            return;
        }
        LocalControl.INSTANCE.foreground(
                p.behavior() == ControlProfiles.Behavior.ZOOM
                        ? (delta > 0
                                ? LocalControl.Shortcut.ZOOM_IN
                                : LocalControl.Shortcut.ZOOM_OUT)
                        : (delta > 0
                                ? LocalControl.Shortcut.PAGE_UP
                                : LocalControl.Shortcut.PAGE_DOWN),
                Math.max(1, Math.min(20, Math.abs(delta) / p.step())),
                p.executable());
    }

    private static void profileClicks(SpotifyApi api, int clicks) throws Exception {
        var p = effectiveProfile;
        if (p != null && p.behavior() == ControlProfiles.Behavior.APP_AUDIO) {
            LocalPlayers.applicationClicks(p.executable(), clicks);
            return;
        }
        if (p == null || p.behavior() == ControlProfiles.Behavior.MUSIC) {
            ControlMode.clicks(api, clicks);
            return;
        }
        LocalControl.INSTANCE.foreground(
                clicks == 1 ? LocalControl.Shortcut.TAB_NEXT : LocalControl.Shortcut.TAB_PREVIOUS,
                1,
                p.executable());
    }

    private static volatile ControlPanel panel;

    interface Action {
        void run() throws Exception;
    }

    public static void main(String[] args) {
        try {
            start(args);
        } catch (Exception ex) {
            ex.printStackTrace();
            if (args.length == 0) {
                JOptionPane.showMessageDialog(
                        null, ex.getMessage(), "Controle Spotify", JOptionPane.ERROR_MESSAGE);
            }
            AppLifecycle.exit(1);
        }
    }

    private static void start(String[] args) throws Exception {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            throw new IllegalStateException("Requer Windows.");
        }
        WindowsSupport.require();
        if (args.length > 0) {
            if (args[0].equals("--dnd-native-test")) {
                WindowsDnd.verify();
                WorkMode.verifyNativeLifecycle();
                return;
            }
            if (args[0].equals("--continuous-hold-test")) {
                try (KeyboardHook hook = new KeyboardHook(new ArrayBlockingQueue<>(20), false)) {
                    if (!hook.verifyHoldBindings()) {
                        throw new IllegalStateException("Pressão contínua nativa não reconhecida.");
                    }
                    System.out.println(
                            "CONTINUOUS_HOLD_OK: uma pressão nativa passou por Jogos e Trabalho, mesmo com troca de perfil, sem clique curto ao soltar.");
                }
                return;
            }
            if (args[0].equals("--work-mode-test")) {
                WorkMode.verify();
                HoldCycle.verify();
                return;
            }
            if (args[0].equals("--game-switch-test")) {
                GameSwitch.verify();
                return;
            }
            if (args[0].equals("--executable-picker-test")) {
                ExecutablePicker.verify();
                return;
            }
            if (args[0].equals("--games-test")) {
                InstalledGamesSelfTest.verify();
                return;
            }
            if (args[0].equals("--games-diagnose")) {
                for (var game : InstalledGames.refresh()) {
                    System.out.println(game.name() + ": " + String.join(", ", game.executables()));
                }
                return;
            }
            if (args[0].equals("--request-metrics-test")) {
                RequestMetricsSelfTest.verify();
                return;
            }
            if (args[0].equals("--rate-limit-test")) {
                RateLimitSelfTest.verify();
                return;
            }
            if (args[0].equals("--profiles-test")) {
                ControlProfiles.verify();
                return;
            }
            if (args[0].equals("--compatibility-test")) {
                WindowsSupport.verify();
                return;
            }
            if (args[0].equals("--recovery-security-test")) {
                RecoverySecuritySelfTest.verify();
                return;
            }
            if (args[0].equals("--offline-test")) {
                OfflineSelfTest.verify();
                return;
            }
            if (args[0].equals("--local-input-test")) {
                LocalInputSelfTest.verify();
                return;
            }
            if (args[0].equals("--hook-recovery-test")) {
                KeyboardHook.verifyRecovery();
                return;
            }
            if (args[0].equals("--update-test")) {
                UpdateSelfTest.verify();
                return;
            }
            if (args[0].equals("--mouse-test")) {
                MouseSelfTest.verify();
                return;
            }
            if (args[0].equals("--routing-test")) {
                PlayerRoutingSelfTest.verify();
                return;
            }
            if (args[0].equals("--players-diagnose")) {
                try {
                    for (var player : LocalPlayers.list()) {
                        System.out.println(
                                player.name()
                                        + " • áudio="
                                        + (player.audio() != null)
                                        + " • controles="
                                        + (player.media() != null));
                    }
                } finally {
                    MediaBridge.close();
                }
                return;
            }
            if (args[0].equals("--players-volume-verify")) {
                AudioSessions.verifySpotifyVolume();
                return;
            }
            if (args[0].equals("--players-test")) {
                PlayerRouting.verify();
                PlayerProfile.verify();
                AudioSessions.verify();
                MusicServices.verify();
                MediaBridge.verify();
                return;
            }
            if (args[0].equals("--local-test")) {
                LocalControl.verify();
                return;
            }
            if (args[0].equals("--distribution-test")) {
                DistributionSelfTest.verify();
                return;
            }
            if (args[0].equals("--open-spotify")) {
                SpotifyClient.open();
                for (int attempt = 0; attempt < 20 && !SpotifyClient.hasWindow(); attempt++) {
                    Thread.sleep(500);
                }
                if (!SpotifyClient.hasWindow()) {
                    throw new IllegalStateException(
                            "O comando de abertura foi aceito, mas a janela Spotify ainda não apareceu.");
                }
                System.out.println("Janela do Spotify aberta e verificada.");
                return;
            }
            if (args[0].equals("--security-test")) {
                SecuritySelfTest.verify();
                return;
            }
            if (args[0].equals("--player-layout-verify")) {
                KnobSettings.load();
                LivePlayerPanel.verifyLayout();
                return;
            }
            if (args[0].equals("--session-verify")) {
                LoginDialog.verifyProtection();
                return;
            }
            if (args[0].equals("--dialog-verify")) {
                DialogStyle.verify();
                return;
            }
            if (args[0].equals("--login-preview")) {
                KnobSettings.load();
                LoginDialog.preview();
                return;
            }
            if (args[0].equals("--ui-preview")) {
                ControlPanel.preview();
                return;
            }
            if (args[0].equals("--test")) {
                LocalAccounts.verify();
                AppAccess.resume();
                KeyRouter.verify();
                ClickSequence.verify();
                CoalescedVolume.verify();
                ApiSelfTest.verify();
                RecoverySelfTest.verify();
                RemoteSelfTest.verify();
                return;
            }
            if (args[0].equals("--verify")) {
                try (KeyboardHook hook = new KeyboardHook(new ArrayBlockingQueue<>(10), false)) {
                    if (!hook.verifyCallback()) {
                        throw new IllegalStateException(
                                "Hook não recebeu evento de teste. Execute fora do sandbox.");
                    }
                    if (!hook.verifyBindings()) {
                        throw new IllegalStateException(
                                "Hook não recebeu as teclas personalizadas ou a captura.");
                    }
                    if (!hook.verifyMouseBindings()) {
                        throw new IllegalStateException(
                                "Callback do mouse não encaminhou os botões.");
                    }
                    System.out.println(
                            "Hooks de teclado/mouse instalados; teclado nativo e callbacks simulados de mouse verificados.");
                }
                return;
            }
            if (args[0].equals("--diagnose")) {
                System.out.println(new SpotifyApi(AppPaths.config("spotify.properties")).status());
                return;
            }
            throw new IllegalArgumentException("Opção desconhecida.");
        }
        AppPaths.prepare();
        KnobSettings.load();
        ControlProfiles.load();
        step = KnobSettings.step();
        ClickSequence.setIntervalMs(KnobSettings.interval());
        if (!SystemTray.isSupported()) {
            throw new IllegalStateException("Bandeja indisponível.");
        }
        FileChannel channel = openLock();
        FileLock lock = channel.tryLock();
        if (lock == null) {
            channel.close();
            SecureFiles.write(AppPaths.config("open.request"), new byte[] {1});
            return;
        }
        Files.deleteIfExists(AppPaths.config("open.request"));
        SecureFiles.write(AppPaths.log(), new byte[0]);
        PrintStream log =
                new PrintStream(
                        Files.newOutputStream(AppPaths.log(), LinkOption.NOFOLLOW_LINKS),
                        true,
                        StandardCharsets.UTF_8);
        System.setOut(log);
        System.setErr(log);
        System.out.println("DZ KnooB API: " + java.time.LocalDateTime.now());
        SpotifyApi api = new SpotifyApi(AppPaths.config("spotify.properties"));
        api.metrics().start();
        ScheduledExecutorService reopen =
                Executors.newSingleThreadScheduledExecutor(
                        r -> {
                            Thread t = new Thread(r, "knoob-reopen");
                            t.setDaemon(true);
                            return t;
                        });
        reopen.scheduleWithFixedDelay(
                () -> {
                    try {
                        if (ReopenRequest.take(AppPaths.config("open.request"))) {
                            EventQueue.invokeLater(
                                    () -> {
                                        if (panel != null && AppAccess.active()) {
                                            panel.open();
                                        } else {
                                            openExistingPanel();
                                        }
                                    });
                        }
                    } catch (Exception ex) {
                        System.err.println("Reabertura: " + ex.getMessage());
                    }
                },
                250,
                250,
                TimeUnit.MILLISECONDS);
        if (!LoginDialog.authenticate(api)) {
            lock.release();
            channel.close();
            return;
        }
        BlockingQueue<Integer> commands = new ArrayBlockingQueue<>(200);
        KeyboardHook hook = new KeyboardHook(commands, ControlMode.ready(api));
        final String[] appliedProfile = {""};
        final long[] appliedRevision = {-1};
        ExecutorService requests =
                Executors.newSingleThreadExecutor(
                        r -> {
                            Thread t = new Thread(r, "spotify-api");
                            t.setDaemon(true);
                            return t;
                        });
        ExecutorService volumeRequests =
                Executors.newSingleThreadExecutor(
                        r -> {
                            Thread t = new Thread(r, "spotify-volume-api");
                            t.setDaemon(true);
                            return t;
                        });
        ExecutorService dispatcher =
                Executors.newSingleThreadExecutor(
                        r -> {
                            Thread t = new Thread(r, "knob-clicks");
                            t.setDaemon(true);
                            return t;
                        });
        ScheduledExecutorService observer =
                Executors.newSingleThreadScheduledExecutor(
                        r -> {
                            Thread t = new Thread(r, "spotify-playback-memory");
                            t.setDaemon(true);
                            return t;
                        });
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(30, 215, 96));
        g.fillOval(1, 1, 30, 30);
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 21));
        g.drawString("K", 7, 24);
        g.dispose();
        PopupMenu menu = new PopupMenu();
        TrayIcon tray =
                new TrayIcon(
                        image,
                        api.connected() ? "Spotify: controle ativo" : "Spotify: conecte sua conta",
                        menu);
        tray.setImageAutoSize(true);
        CheckboxMenuItem active = new CheckboxMenuItem("Controle ativo", ControlMode.ready(api));
        active.addItemListener(
                e -> {
                    if (active.getState() && !ControlMode.ready(api)) {
                        active.setState(false);
                        JOptionPane.showMessageDialog(null, "Conecte sua conta primeiro.");
                    }
                    hook.setEnabled(active.getState());
                    tray.setToolTip(
                            active.getState()
                                    ? "Spotify: controle ativo"
                                    : "Spotify: controle desativado");
                });
        menu.add(active);
        MenuItem connect =
                new MenuItem(
                        api.connected()
                                ? "Refazer autorização Spotify"
                                : "Conectar Spotify (Client ID)");
        menu.add(connect);
        connect.addActionListener(
                e -> {
                    if (!AppAccess.active()) {
                        return;
                    }
                    long ticket = AppAccess.ticket();
                    String configured = api.clientId();
                    final String id =
                            configured.isBlank()
                                    ? JOptionPane.showInputDialog(
                                            null,
                                            "Cole o Client ID do aplicativo Spotify.\nRedirect URI: "
                                                    + SpotifyApi.REDIRECT)
                                    : configured;
                    if (id == null || id.isBlank()) {
                        return;
                    }
                    hook.setEnabled(false);
                    active.setState(false);
                    requests.submit(
                            () ->
                                    perform(
                                            tray,
                                            () -> {
                                                AppAccess.require(ticket);
                                                if (ControlMode.local()) {
                                                    api.loginProfile(id.strip());
                                                } else {
                                                    api.login(id.strip());
                                                }
                                                AppAccess.require(ticket);
                                                EventQueue.invokeLater(
                                                        () -> {
                                                            if (!AppAccess.active()
                                                                    || ticket
                                                                            != AppAccess
                                                                                    .generation()) {
                                                                return;
                                                            }
                                                            panel.refreshProfile();
                                                            active.setState(true);
                                                            hook.setEnabled(true);
                                                            connect.setLabel(
                                                                    "Refazer autorização Spotify");
                                                            tray.displayMessage(
                                                                    "Spotify conectado",
                                                                    "Toque uma música neste computador e use o botão.",
                                                                    TrayIcon.MessageType.INFO);
                                                        });
                                            }));
                });
        MenuItem device = new MenuItem("Players e aparelhos");
        menu.add(device);
        device.addActionListener(
                e -> {
                    if (panel != null) {
                        panel.openDevices();
                    }
                });
        Menu steps = new Menu("Passo do volume interno");
        for (int value : new int[] {1, 2, 5, 10}) {
            MenuItem item = new MenuItem(value + "%");
            item.addActionListener(e -> updateStep(value, tray));
            steps.add(item);
        }
        menu.add(steps);
        add(menu, "Pausar / retomar (1 clique)", requests, tray, () -> ControlMode.clicks(api, 1));
        add(menu, "Próxima (2 cliques)", requests, tray, () -> ControlMode.clicks(api, 2));
        add(menu, "Anterior (3 cliques)", requests, tray, () -> ControlMode.clicks(api, 3));
        add(
                menu,
                "Retomar música",
                requests,
                tray,
                () -> {
                    if (ControlMode.local()) {
                        ControlMode.clicks(api, 1);
                    } else {
                        api.resume();
                    }
                });
        add(
                menu,
                "Testar conexão",
                requests,
                tray,
                () -> {
                    String status =
                            ControlMode.local()
                                    ? "Modo local disponível sem Spotify ou internet."
                                    : api.status();
                    EventQueue.invokeLater(
                            () ->
                                    tray.displayMessage(
                                            "DZ KnooB", status, TrayIcon.MessageType.INFO));
                });
        MenuItem exit = new MenuItem("Sair");
        exit.addActionListener(e -> AppLifecycle.exit(0));
        menu.add(exit);
        Runtime.getRuntime()
                .addShutdownHook(
                        new Thread(
                                () -> {
                                    reopen.shutdownNow();
                                    dispatcher.shutdownNow();
                                    observer.shutdownNow();
                                    requests.shutdownNow();
                                    volumeRequests.shutdownNow();
                                    hook.close();
                                    MediaBridge.close();
                                    EventQueue.invokeLater(
                                            () -> SystemTray.getSystemTray().remove(tray));
                                    try {
                                        if (lock.isValid()) {
                                            lock.release();
                                        }
                                        channel.close();
                                    } catch (Exception ignored) {
                                    }
                                }));
        SystemTray.getSystemTray().add(tray);
        EventQueue.invokeAndWait(
                () -> {
                    panel =
                            new ControlPanel(
                                    api,
                                    hook,
                                    requests,
                                    volumeRequests,
                                    () -> activate(connect),
                                    () -> activate(device),
                                    value -> {
                                        if (value && !ControlMode.ready(api)) {
                                            JOptionPane.showMessageDialog(
                                                    panel, "Conecte sua conta primeiro.");
                                            return;
                                        }
                                        active.setState(value);
                                        hook.setEnabled(value);
                                    },
                                    value -> updateStep(value, tray),
                                    () -> step);
                    MenuItem open = new MenuItem("Abrir painel");
                    open.addActionListener(e -> panel.open());
                    menu.insert(open, 0);
                    tray.addActionListener(e -> panel.open());
                    panel.open();
                    panel.openKnobSetup(true);
                    UpdatePanel.notifyIfAvailable(panel);
                });
        CoalescedVolume volume =
                new CoalescedVolume(
                        volumeRequests,
                        (change, ticket) -> {
                            if (hook.isEnabled()) {
                                perform(
                                        tray,
                                        () -> {
                                            AppAccess.require(ticket);
                                            profileVolume(api, change);
                                        });
                            }
                        },
                        AppAccess::generation,
                        () -> controlRevision);
        api.feedback(text -> panel.message(text, false));
        api.queueUnavailable(panel::recoverPlaylist);
        api.deviceObserver(
                activeDevice -> StartupDevicePrompt.observed(panel, api, requests, activeDevice));
        EventQueue.invokeLater(
                () -> {
                    javax.swing.Timer visibility =
                            new javax.swing.Timer(
                                    500,
                                    e ->
                                            api.panelVisible(
                                                    panel.isShowing()
                                                            && (panel.getExtendedState()
                                                                            & Frame.ICONIFIED)
                                                                    == 0));
                    visibility.start();
                    api.panelVisible(
                            panel.isShowing() && (panel.getExtendedState() & Frame.ICONIFIED) == 0);
                });
        System.out.println(
                "DEVICE_MONITOR_V3: consultas compartilhadas 5s/painel, 10s/bandeja, 30s/pausado; comandos sem atraso adicional.");
        observer.scheduleWithFixedDelay(
                () -> RequestMetrics.system(() -> observe(api)), 1, 1, TimeUnit.SECONDS);
        reopen.scheduleWithFixedDelay(
                () -> {
                    try {
                        if (!AppAccess.active() || hook.isCapturing()) {
                            return;
                        }
                        if (forcedProfile != null
                                && !ControlProfiles.active().equals(forcedProfile)) {
                            forcedProfile = null;
                        }
                        String name =
                                forcedProfile != null
                                        ? forcedProfile
                                        : ControlProfiles.resolve(
                                                ControlProfiles.automatic()
                                                        ? ForegroundApp.forProfilePolling()
                                                        : "");
                        long revision = ControlProfiles.revision();
                        if (!name.equals(appliedProfile[0]) || revision != appliedRevision[0]) {
                            if (ControlProfiles.configured(name)) {
                                var profile = ControlProfiles.profile(name);
                                effectiveProfile = profile;
                                hook.bindings(profile.keys());
                                step = profile.step();
                                ClickSequence.setIntervalMs(profile.interval());
                            } else {
                                effectiveProfile = null;
                                hook.bindings(KnobSettings.bindings());
                                step = KnobSettings.step();
                                ClickSequence.setIntervalMs(KnobSettings.interval());
                            }
                            controlRevision++;
                            boolean selectionChanged = !effectiveName.equals(name);
                            String previousMode = effectiveName;
                            effectiveName = name;
                            if (selectionChanged) {
                                WorkMode.modeChanged(previousMode, name);
                            }
                            if (selectionChanged && panel != null) {
                                panel.profileSelection(name);
                                if (name.equals("Trabalho")) {
                                    panel.workEntered();
                                }
                                if (name.equals("Música")) {
                                    panel.musicReturned();
                                }
                            }
                            selectHoldMode(name);
                            appliedProfile[0] = name;
                            appliedRevision[0] = revision;
                        }
                    } catch (Exception ex) {
                        System.err.println("Perfil: " + ex.getMessage());
                    }
                },
                0,
                250,
                TimeUnit.MILLISECONDS);
        if (api.connected() && !ControlMode.local()) {
            requests.submit(
                    () -> {
                        long ticket = AppAccess.generation();
                        panel.message("Conectando com sua conta salva…", false);
                        try {
                            api.connectSaved();
                            panel.message(
                                    "Conta conectada automaticamente. Pronto para usar.", false);
                            StartupDevicePrompt.check(panel, api, requests);
                        } catch (java.io.IOException ex) {
                            ControlMode.networkLost(ticket);
                            if (!AppAccess.active() || AppAccess.generation() != ticket) {
                                return;
                            }
                            panel.message(
                                    "Sem conexão com Spotify. O controle permanece pela API oficial; aguardando reconexão.",
                                    false);
                        } catch (Exception ex) {
                            panel.message(
                                    "Não foi possível conectar automaticamente: " + ex.getMessage(),
                                    true);
                        }
                    });
        }
        dispatcher.submit(
                () -> {
                    ClickSequence clicks = new ClickSequence();
                    long revision = controlRevision;
                    while (!Thread.currentThread().isInterrupted()) {
                        try {
                            hook.checkHold();
                            Integer command =
                                    commands.poll(
                                            Math.min(
                                                    clicks.remaining(System.nanoTime()),
                                                    20_000_000L),
                                            TimeUnit.NANOSECONDS);
                            if (revision != controlRevision) {
                                revision = controlRevision;
                                commands.removeIf(value -> value == 0 || value == 1 || value == -1);
                                clicks.clear();
                                volume.clear();
                                if (command == null || (command != 2 && command != 3)) {
                                    continue;
                                }
                            }
                            if (!AppAccess.active() || !hook.isEnabled() || hook.isCapturing()) {
                                commands.clear();
                                clicks.clear();
                                volume.clear();
                                continue;
                            }
                            if (command != null && (command == 2 || command == 3)) {
                                clicks.clear();
                                volume.clear();
                                int stage = command;
                                long holdTicket = AppAccess.ticket();
                                javax.swing.SwingUtilities.invokeLater(
                                        () -> {
                                            if (AppAccess.active()
                                                    && AppAccess.ticket() == holdTicket
                                                    && hook.isEnabled()) {
                                                holdMode(api, stage);
                                            }
                                        });
                                continue;
                            }
                            int ready = clicks.take(System.nanoTime());
                            if (ready > 0) {
                                System.out.println(
                                        "Sequência reconhecida: " + ready + " clique(s)");
                                long ticket = AppAccess.ticket(),
                                        expectedRevision = controlRevision;
                                requests.submit(
                                        () -> {
                                            if (hook.isEnabled()
                                                    && expectedRevision == controlRevision) {
                                                perform(
                                                        tray,
                                                        () -> {
                                                            AppAccess.require(ticket);
                                                            profileClicks(api, ready);
                                                        });
                                            }
                                        });
                            }
                            if (command == null) {
                                continue;
                            }
                            if (command == 0) {
                                clicks.click(System.nanoTime());
                            } else {
                                int delta = command * step;
                                // Sem espera artificial: agrupa apenas eventos que já chegaram.
                                while (commands.peek() != null
                                        && (commands.peek() == 1 || commands.peek() == -1)) {
                                    Integer next = commands.poll();
                                    if (next != null) {
                                        delta += next * step;
                                    }
                                }
                                volume.add(delta);
                            }
                        } catch (IllegalStateException ex) {
                            commands.clear();
                            clicks.clear();
                            volume.clear();
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                    }
                });
        tray.displayMessage(
                "DZ KnooB",
                ControlMode.local()
                        ? "Modo gratuito ativo. Escolha suas ações em Controles locais."
                        : api.connected()
                                ? "Giro: volume do Spotify. 1 clique: pausa/retoma; 2: próxima; 3: anterior."
                                : "Clique com o botão direito no K verde e escolha Conectar Spotify.",
                TrayIcon.MessageType.INFO);
    }

    private static void observe(SpotifyApi api) {
        long ticket = AppAccess.generation();
        try {
            AppAccess.require(ticket);
            if (!ControlMode.local() && api.connected()) {
                api.observeDevice();
                if (api.backgroundAllowed()) {
                    api.rememberPlayback();
                }
                ControlMode.networkRestored(ticket);
            }
        } catch (java.io.IOException ex) {
            ControlMode.networkLost(ticket);
        } catch (Exception ex) {
            if (AppAccess.active() && AppAccess.generation() == ticket) {
                System.err.println("Observação da reprodução: " + ex.getMessage());
            }
        }
    }

    private static void add(
            PopupMenu menu, String title, ExecutorService worker, TrayIcon tray, Action action) {
        MenuItem item = new MenuItem(title);
        item.addActionListener(
                e -> {
                    if (!AppAccess.active()) {
                        return;
                    }
                    long ticket = AppAccess.ticket();
                    worker.submit(
                            () ->
                                    perform(
                                            tray,
                                            () -> {
                                                AppAccess.require(ticket);
                                                action.run();
                                            }));
                });
        menu.add(item);
    }

    private static void activate(MenuItem item) {
        for (java.awt.event.ActionListener listener : item.getActionListeners()) {
            listener.actionPerformed(
                    new java.awt.event.ActionEvent(
                            item, java.awt.event.ActionEvent.ACTION_PERFORMED, item.getLabel()));
        }
    }

    private static void updateStep(int value, TrayIcon tray) {
        try {
            KnobSettings.save(value, ClickSequence.intervalMs());
            step = value;
        } catch (Exception ex) {
            report(tray, ex);
        }
    }

    private static boolean openExistingPanel() {
        for (Window window : Window.getWindows()) {
            if (window instanceof LoginDialog && window.isDisplayable()) {
                WindowPresentation.show(window);
                return true;
            }
        }
        return false;
    }

    private static void perform(TrayIcon tray, Action action) {
        try {
            action.run();
            EventQueue.invokeLater(
                    () -> {
                        tray.setToolTip(
                                ControlMode.localTransport()
                                        ? "DZ KnooB: comando local enviado"
                                        : "Spotify: comando enviado");
                        if (panel != null) {
                            panel.message(
                                    ControlMode.localTransport()
                                            ? "Comando local enviado ao player deste computador."
                                            : "Comando enviado ao Spotify",
                                    false);
                            panel.refreshPlayer();
                        }
                    });
        } catch (Exception ex) {
            report(tray, ex);
        }
    }

    private static volatile long lastError;

    private static void report(TrayIcon tray, Exception error) {
        System.err.println(error.getClass().getSimpleName() + ": " + error.getMessage());
        EventQueue.invokeLater(
                () -> {
                    if (panel != null) {
                        panel.message(error.getMessage(), true);
                    }
                    tray.setToolTip("Spotify: " + error.getMessage());
                    if (System.currentTimeMillis() - lastError > 5000) {
                        lastError = System.currentTimeMillis();
                        tray.displayMessage(
                                "Controle Spotify",
                                error.getMessage(),
                                TrayIcon.MessageType.WARNING);
                    }
                });
    }
}

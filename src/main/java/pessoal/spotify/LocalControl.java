package pessoal.spotify;

import com.sun.jna.*;
import com.sun.jna.platform.win32.*;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;

import java.nio.file.*;
import java.util.*;

/** Somente atalhos definidos pelo produto: sem shell, scripts, rede ou execução de arquivos. */
final class LocalControl {
    static final LocalControl INSTANCE =
            new LocalControl(AppPaths.config("local-control.properties"));

    enum Shortcut {
        AUDIO_UP("Áudio do player +"),
        AUDIO_DOWN("Áudio do player −"),
        TARGET_PLAY("Player escolhido: pausar / retomar"),
        TARGET_NEXT("Player escolhido: próxima"),
        TARGET_PREVIOUS("Player escolhido: anterior"),
        NOTHING("Não fazer nada"),
        VOLUME_UP("Volume do Windows +", 0xAF),
        VOLUME_DOWN("Volume do Windows −", 0xAE),
        PLAY("Mídia: pausar / retomar", 0xB3),
        NEXT("Mídia: próxima", 0xB0),
        PREVIOUS("Mídia: anterior", 0xB1),
        SPACE("Espaço (reprodução em muitos players)", 0x20),
        SPOTIFY_UP("Spotify: volume interno +", 0x11, 0x26),
        SPOTIFY_DOWN("Spotify: volume interno −", 0x11, 0x28),
        ZOOM_IN("Zoom + (Ctrl + tecla +)", 0x11, 0xBB),
        ZOOM_OUT("Zoom − (Ctrl + tecla −)", 0x11, 0xBD),
        TAB_NEXT("Próxima aba (Ctrl + Tab)", 0x11, 0x09),
        TAB_PREVIOUS("Aba anterior (Ctrl + Shift + Tab)", 0x11, 0x10, 0x09),
        PAGE_DOWN("Página para baixo", 0x22),
        PAGE_UP("Página para cima", 0x21),
        RIGHT("Seta direita", 0x27),
        LEFT("Seta esquerda", 0x25);
        final String label;
        final int[] keys;

        Shortcut(String label, int... keys) {
            this.label = label;
            this.keys = keys;
        }

        public String toString() {
            return label;
        }

        boolean global() {
            return this == VOLUME_UP
                    || this == VOLUME_DOWN
                    || this == PLAY
                    || this == NEXT
                    || this == PREVIOUS;
        }
    }

    record Window(HWND handle, int pid, String title) {
        public String toString() {
            return title;
        }
    }

    private interface InputApi extends StdCallLibrary {
        InputApi INSTANCE = Native.load("user32", InputApi.class);

        void keybd_event(byte key, byte scan, int flags, BaseTSD.ULONG_PTR info);
    }

    static final long INPUT_TAG = 0x4B4E4F42L;
    private final Path file;
    private volatile Window target;
    private volatile Shortcut[] mapping = defaults();

    private static Shortcut[] defaults() {
        return new Shortcut[] {
            Shortcut.AUDIO_UP,
            Shortcut.AUDIO_DOWN,
            Shortcut.TARGET_PLAY,
            Shortcut.TARGET_NEXT,
            Shortcut.TARGET_PREVIOUS
        };
    }

    LocalControl(Path file) {
        this.file = file;
        try {
            if (Files.exists(file)) {
                Properties p = new Properties();
                try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(file, 16384))) {
                    p.load(in);
                }
                mapping = readMapping(p);
            }
        } catch (Exception ex) {
            System.err.println("Preferências locais inválidas; usando controles padrão.");
        }
    }

    static Shortcut[] readMapping(Properties p) {
        Shortcut[] result = defaults();
        for (int i = 0; i < 5; i++) {
            if (p.containsKey("gesture_" + i)) {
                result[i] = Shortcut.valueOf(p.getProperty("gesture_" + i));
            }
        }
        if (result[0] == Shortcut.VOLUME_UP || result[0] == Shortcut.SPOTIFY_UP) {
            result[0] = Shortcut.AUDIO_UP;
            result[1] = Shortcut.AUDIO_DOWN;
            result[2] = Shortcut.TARGET_PLAY;
            result[3] = Shortcut.TARGET_NEXT;
            result[4] = Shortcut.TARGET_PREVIOUS;
        }
        return result;
    }

    void audioPreset() throws Exception {
        save(defaults());
    }

    Shortcut[] mapping() {
        return mapping.clone();
    }

    synchronized void save(Shortcut[] chosen) throws Exception {
        if (chosen == null
                || chosen.length != 5
                || Arrays.stream(chosen).anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Escolha as cinco ações.");
        }
        Properties p = new Properties();
        for (int i = 0; i < 5; i++) {
            p.setProperty("gesture_" + i, chosen[i].name());
        }
        try (var out = new java.io.ByteArrayOutputStream()) {
            p.store(out, "Ações locais DZ KnooB - somente atalhos permitidos");
            SecureFiles.write(file, out.toByteArray());
        }
        mapping = chosen.clone();
    }

    void target(Window window) {
        target = window;
    }

    Window target() {
        return target;
    }

    static List<Window> windows() {
        List<Window> result = new ArrayList<>();
        User32.INSTANCE.EnumWindows(
                (h, d) -> {
                    if (User32.INSTANCE.IsWindowVisible(h)) {
                        char[] title = new char[512];
                        User32.INSTANCE.GetWindowText(h, title, title.length);
                        String name = Native.toString(title);
                        IntByReference pid = new IntByReference();
                        User32.INSTANCE.GetWindowThreadProcessId(h, pid);
                        if (!name.isBlank()
                                && !name.startsWith("DZ KnooB")
                                && pid.getValue() != ProcessHandle.current().pid()) {
                            result.add(new Window(h, pid.getValue(), name));
                        }
                    }
                    return true;
                },
                null);
        return result;
    }

    void clicks(int count) throws Exception {
        if (count < 1 || count > 3) {
            throw new IllegalArgumentException("Sequência inválida.");
        }
        send(mapping[count + 1], 1);
    }

    void volume(int change) throws Exception {
        if (Math.abs((long) change) > 2000) {
            throw new IllegalArgumentException("Passo excessivo.");
        }
        Shortcut action = mapping[change >= 0 ? 0 : 1];
        if (change != 0 && (action == Shortcut.AUDIO_UP || action == Shortcut.AUDIO_DOWN)) {
            if (!ControlMode.local()) {
                throw new IllegalStateException("Escolha um player local para controlar o áudio.");
            }
            LocalPlayers.volume(change);
            return;
        }
        int repeats =
                action == Shortcut.VOLUME_UP || action == Shortcut.VOLUME_DOWN
                        ? Math.max(1, Math.min(50, (Math.abs(change) + 1) / 2))
                        : Math.max(
                                1,
                                Math.min(20, Math.abs(change) / Math.max(1, KnobSettings.step())));
        if (change != 0) {
            send(action, repeats);
        }
    }

    synchronized void foreground(Shortcut action, int repeats, String executable) throws Exception {
        if (!java.util.Set.of(
                                Shortcut.PAGE_UP,
                                Shortcut.PAGE_DOWN,
                                Shortcut.ZOOM_IN,
                                Shortcut.ZOOM_OUT,
                                Shortcut.TAB_NEXT,
                                Shortcut.TAB_PREVIOUS)
                        .contains(action)
                || repeats < 1
                || repeats > 20
                || !ControlProfiles.validExecutable(executable)
                || executable.isBlank()) {
            throw new IllegalArgumentException("Atalho de perfil inválido.");
        }
        var handle = User32.INSTANCE.GetForegroundWindow();
        IntByReference pid = new IntByReference();
        User32.INSTANCE.GetWindowThreadProcessId(handle, pid);
        if (!ForegroundApp.executable().equalsIgnoreCase(executable)) {
            throw new IllegalStateException("O aplicativo associado não está em foco.");
        }
        if (!sameWindow(handle, User32.INSTANCE.GetForegroundWindow())) {
            throw new IllegalStateException("O aplicativo perdeu o foco; comando cancelado.");
        }
        Window before = target;
        try {
            target = new Window(handle, pid.getValue(), executable);
            send(action, repeats, true);
        } finally {
            target = before;
        }
    }

    private synchronized void send(Shortcut action, int repeats) throws Exception {
        send(action, repeats, false);
    }

    private synchronized void send(Shortcut action, int repeats, boolean foregroundOnly)
            throws Exception {
        if (!ControlMode.local()) {
            throw new IllegalStateException("Ative o modo gratuito para enviar atalhos locais.");
        }
        long ticket = AppAccess.ticket();
        if (action == Shortcut.TARGET_PLAY
                || action == Shortcut.TARGET_NEXT
                || action == Shortcut.TARGET_PREVIOUS) {
            LocalPlayers.clicks(
                    action == Shortcut.TARGET_PLAY ? 1 : action == Shortcut.TARGET_NEXT ? 2 : 3);
            return;
        }
        if (action == Shortcut.NOTHING) {
            return;
        }
        Window window = target;
        if (!action.global()) {
            if (window == null) {
                throw new IllegalStateException(
                        "Escolha um aplicativo aberto em Controles locais antes de usar este atalho.");
            }
            checkWindow(window);
            if (!foregroundOnly) {
                User32.INSTANCE.ShowWindow(window.handle(), 9);
                User32.INSTANCE.SetForegroundWindow(window.handle());
            }
            if (!sameWindow(window.handle(), User32.INSTANCE.GetForegroundWindow())) {
                throw new IllegalStateException(
                        "O Windows não permitiu ativar o aplicativo. Clique nele e tente novamente.");
            }
        }
        // Não digitar atalhos enquanto a pessoa segura Ctrl, Alt, Shift ou Windows.
        for (int key : new int[] {0x10, 0x11, 0x12, 0x5B, 0x5C}) {
            if ((User32.INSTANCE.GetAsyncKeyState(key) & 0x8000) != 0) {
                throw new IllegalStateException(
                        "Solte Ctrl, Alt, Shift e Windows antes de usar o controle.");
            }
        }
        for (int n = 0; n < repeats; n++) {
            AppAccess.require(ticket);
            if (!ControlMode.local()) {
                throw new IllegalStateException("O modo foi alterado.");
            }
            if (!action.global()) {
                checkWindow(window);
                if (!sameWindow(window.handle(), User32.INSTANCE.GetForegroundWindow())) {
                    throw new IllegalStateException(
                            "O aplicativo perdeu o foco; comando cancelado.");
                }
            }
            int pressed = 0;
            try {
                for (int key : action.keys) {
                    InputApi.INSTANCE.keybd_event(
                            (byte) key, (byte) 0, extended(key), new BaseTSD.ULONG_PTR(INPUT_TAG));
                    pressed++;
                }
            } finally {
                for (int k = pressed - 1; k >= 0; k--) {
                    InputApi.INSTANCE.keybd_event(
                            (byte) action.keys[k],
                            (byte) 0,
                            2 | extended(action.keys[k]),
                            new BaseTSD.ULONG_PTR(INPUT_TAG));
                }
            }
        }
    }

    private static boolean sameWindow(HWND a, HWND b) {
        return a != null
                && b != null
                && Pointer.nativeValue(a.getPointer()) == Pointer.nativeValue(b.getPointer());
    }

    private static int extended(int key) {
        return key >= 0x21 && key <= 0x2E ? 1 : 0;
    }

    private static void checkWindow(Window w) {
        IntByReference pid = new IntByReference();
        User32.INSTANCE.GetWindowThreadProcessId(w.handle(), pid);
        if (!User32.INSTANCE.IsWindow(w.handle()) || pid.getValue() != w.pid()) {
            throw new IllegalStateException(
                    "O aplicativo escolhido foi fechado. Escolha-o novamente na lista.");
        }
    }

    static void verify() throws Exception {
        Path folder = Files.createTempDirectory("knoob-local-test"),
                file = folder.resolve("local.properties");
        try {
            LocalControl control = new LocalControl(file);
            Shortcut[] choices = control.mapping();
            choices[0] = Shortcut.ZOOM_IN;
            control.save(choices);
            choices[0] = Shortcut.NOTHING;
            if (control.mapping()[0] != Shortcut.ZOOM_IN
                    || new LocalControl(file).mapping()[0] != Shortcut.ZOOM_IN) {
                throw new AssertionError(
                        "Preferências alteradas por referência ou não persistidas");
            }
            for (String attack :
                    List.of(
                            "cmd.exe /c whoami",
                            "../secret",
                            "javascript:alert(1)",
                            "VOLUME_UP\nPLAY",
                            "UNKNOWN")) {
                Properties p = new Properties();
                p.setProperty("gesture_0", attack);
                try {
                    readMapping(p);
                    throw new AssertionError("Ação hostil aceita");
                } catch (IllegalArgumentException expected) {
                }
            }
            for (int count : new int[] {-1, 0, 4, Integer.MAX_VALUE}) {
                try {
                    control.clicks(count);
                    throw new AssertionError("Cliques fora dos limites");
                } catch (IllegalArgumentException expected) {
                }
            }
            try {
                control.volume(Integer.MIN_VALUE);
                throw new AssertionError("Overflow no giro");
            } catch (IllegalArgumentException expected) {
            }
            if (!ControlMode.free("free")
                    || ControlMode.free("premium")
                    || ControlMode.free("unknown")) {
                throw new AssertionError("Plano incorreto");
            }
            boolean previous = ControlMode.local();
            ControlMode.restore("Local: teste");
            try {
                try {
                    ControlMode.remoteAllowed();
                    throw new AssertionError("Celular permitido em modo local");
                } catch (IllegalStateException expected) {
                }
                SpotifyApi api = new SpotifyApi(folder.resolve("no-account.properties"));
                for (Main.Action forbidden :
                        new Main.Action[] {
                            () -> api.volume(2),
                            () -> api.clicks(1),
                            api::resume,
                            () -> api.devices(),
                            () ->
                                    api.selectDevice(
                                            new SpotifyApi.Device(
                                                    "phone",
                                                    "Celular",
                                                    "Smartphone",
                                                    false,
                                                    false,
                                                    true,
                                                    50)),
                            () ->
                                    api.transfer(
                                            new SpotifyApi.Device(
                                                    "phone",
                                                    "Celular",
                                                    "Smartphone",
                                                    false,
                                                    false,
                                                    true,
                                                    50))
                        }) {
                    try {
                        forbidden.run();
                        throw new AssertionError("API permitida em modo local");
                    } catch (IllegalStateException expected) {
                        if (!expected.getMessage().contains("exclusivos")) {
                            throw expected;
                        }
                    }
                }
                RememberedLogin session = new RememberedLogin(folder.resolve("session.bin"));
                try {
                    session.save(ControlMode.session(true, "Este computador"));
                    ControlMode.restore(
                            new RememberedLogin(folder.resolve("session.bin")).account());
                    if (!ControlMode.local()) {
                        throw new AssertionError("Modo gratuito não persistiu");
                    }
                } finally {
                    session.clear();
                }
            } finally {
                ControlMode.restore(previous ? "Local: teste" : "Premium: teste");
            }
        } finally {
            Files.deleteIfExists(file);
            Files.delete(folder);
        }
        System.out.println(
                "Modo local: ações hostis, limites, persistência, cópias defensivas e bloqueio de dispositivos remotos verificados.");
    }
}

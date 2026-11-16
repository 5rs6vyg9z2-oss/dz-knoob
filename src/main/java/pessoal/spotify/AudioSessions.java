package pessoal.spotify;

import com.sun.jna.*;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.*;

import java.util.*;

/** Volume de uma sessão de aplicativo; nunca consulta ou escreve o volume do dispositivo. */
final class AudioSessions {
    record Source(String key, int pid, String executable, int state, int percent, boolean muted) {
        String name() {
            return executable.replaceFirst("(?i)\\.exe$", "");
        }

        boolean browser() {
            return Set.of(
                            "chrome.exe",
                            "msedge.exe",
                            "firefox.exe",
                            "opera.exe",
                            "brave.exe",
                            "vivaldi.exe")
                    .contains(executable.toLowerCase(Locale.ROOT));
        }
    }

    private static Guid.GUID guid(String id) {
        return new Guid.GUID(id);
    }

    private static int call(Pointer p, int slot, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = p;
        System.arraycopy(args, 0, all, 1, args.length);
        return Function.getFunction(
                        p.getPointer(0).getPointer((long) slot * Native.POINTER_SIZE),
                        Function.ALT_CONVENTION)
                .invokeInt(all);
    }

    private static void check(int hr) {
        if (hr < 0) {
            throw new IllegalStateException(
                    "Áudio do Windows indisponível (" + Integer.toHexString(hr) + ").");
        }
    }

    private static void release(Pointer p) {
        if (p != null) {
            call(p, 2);
        }
    }

    private static Pointer query(Pointer p, String id) {
        PointerByReference out = new PointerByReference();
        check(call(p, 0, guid(id), out));
        return out.getValue();
    }

    private static String string(Pointer p, int slot) {
        PointerByReference value = new PointerByReference();
        check(call(p, slot, value));
        Pointer text = value.getValue();
        try {
            return text == null ? "" : text.getWideString(0);
        } finally {
            if (text != null) {
                Ole32.INSTANCE.CoTaskMemFree(text);
            }
        }
    }

    private static Map<Integer, String> processes() {
        Map<Integer, String> result = new HashMap<>();
        WinNT.HANDLE h =
                Kernel32.INSTANCE.CreateToolhelp32Snapshot(
                        Tlhelp32.TH32CS_SNAPPROCESS, new WinDef.DWORD(0));
        if (WinBase.INVALID_HANDLE_VALUE.equals(h)) {
            throw new IllegalStateException("Não foi possível detectar os players.");
        }
        try {
            Tlhelp32.PROCESSENTRY32 entry = new Tlhelp32.PROCESSENTRY32();
            if (Kernel32.INSTANCE.Process32First(h, entry)) {
                do {
                    result.put(entry.th32ProcessID.intValue(), Native.toString(entry.szExeFile));
                } while (Kernel32.INSTANCE.Process32Next(h, entry));
            }
        } finally {
            Kernel32.INSTANCE.CloseHandle(h);
        }
        return result;
    }

    interface Visitor {
        void accept(Source source, Pointer volume) throws Exception;
    }

    private static void visit(Visitor visitor) throws Exception {
        Map<Integer, String> names = processes();
        check(Ole32.INSTANCE.CoInitializeEx(null, 0).intValue());
        Pointer root = null, devices = null;
        try {
            PointerByReference out = new PointerByReference();
            check(
                    Ole32.INSTANCE
                            .CoCreateInstance(
                                    guid("{BCDE0395-E52F-467C-8E3D-C4579291692E}"),
                                    null,
                                    23,
                                    guid("{A95664D2-9614-4F35-A746-DE8DB63617E6}"),
                                    out)
                            .intValue());
            root = out.getValue();
            check(call(root, 3, 0, 1, out));
            devices = out.getValue();
            IntByReference count = new IntByReference();
            check(call(devices, 3, count));
            for (int d = 0; d < Math.min(64, count.getValue()); d++) {
                Pointer device = null, manager = null, sessions = null;
                try {
                    check(call(devices, 4, d, out));
                    device = out.getValue();
                    String endpoint = string(device, 5);
                    check(
                            call(
                                    device,
                                    3,
                                    guid("{77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F}"),
                                    23,
                                    null,
                                    out));
                    manager = out.getValue();
                    check(call(manager, 5, out));
                    sessions = out.getValue();
                    IntByReference size = new IntByReference();
                    check(call(sessions, 3, size));
                    for (int i = 0; i < Math.min(512, size.getValue()); i++) {
                        Pointer session = null, control = null, volume = null;
                        try {
                            check(call(sessions, 4, i, out));
                            session = out.getValue();
                            control = query(session, "{BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D}");
                            IntByReference pid = new IntByReference(),
                                    state = new IntByReference(),
                                    mute = new IntByReference();
                            check(call(control, 14, pid));
                            check(call(control, 3, state));
                            if (pid.getValue() == 0
                                    || state.getValue() == 2
                                    || !names.containsKey(pid.getValue())) {
                                continue;
                            }
                            String exe = names.get(pid.getValue());
                            if ((exe.equalsIgnoreCase("javaw.exe")
                                            && !minecraftJava(pid.getValue()))
                                    || exe.equalsIgnoreCase("java.exe")
                                    || exe.equalsIgnoreCase("powershell.exe")) {
                                continue;
                            }
                            String key = endpoint + "|" + string(control, 13);
                            if (key.length() > 8192) {
                                continue;
                            }
                            volume = query(session, "{87CE5498-68D6-44E5-9215-6DA47EF883D8}");
                            FloatByReference level = new FloatByReference();
                            check(call(volume, 4, level));
                            check(call(volume, 6, mute));
                            visitor.accept(
                                    new Source(
                                            key,
                                            pid.getValue(),
                                            exe,
                                            state.getValue(),
                                            Math.round(level.getValue() * 100),
                                            mute.getValue() != 0),
                                    volume);
                        } finally {
                            release(volume);
                            release(control);
                            release(session);
                        }
                    }
                } finally {
                    release(sessions);
                    release(manager);
                    release(device);
                }
            }
        } finally {
            release(devices);
            release(root);
            Ole32.INSTANCE.CoUninitialize();
        }
    }

    static List<Source> list() throws Exception {
        List<Source> result = new ArrayList<>();
        visit((s, v) -> result.add(s));
        return List.copyOf(result);
    }

    static Source application(String executable) throws Exception {
        if (!ControlProfiles.validExecutable(executable) || executable.isBlank()) {
            throw new IllegalArgumentException("Aplicativo inválido.");
        }
        List<Source> choices =
                list().stream().filter(s -> s.executable().equalsIgnoreCase(executable)).toList();
        if (choices.size() != 1) {
            throw new IllegalStateException(
                    "Abra "
                            + executable
                            + " e ative seu áudio. Se houver várias sessões, escolha uma em Players e aparelhos.");
        }
        return choices.get(0);
    }

    static void toggleMute(Source chosen, long ticket) throws Exception {
        int[] found = {0};
        visit(
                (source, volume) -> {
                    if (same(source, chosen)) {
                        synchronized (AppAccess.class) {
                            AppAccess.require(ticket);
                            check(call(volume, 5, source.muted() ? 0 : 1, null));
                            found[0]++;
                        }
                    }
                });
        if (found[0] != 1) {
            throw new IllegalStateException(
                    "A sessão de áudio mudou. Atualize o aplicativo escolhido.");
        }
    }

    static boolean minecraftJava(int pid) {
        WinNT.HANDLE handle = Kernel32.INSTANCE.OpenProcess(0x1000, false, pid);
        if (handle == null) {
            return false;
        }
        try {
            char[] path = new char[32768];
            IntByReference size = new IntByReference(path.length);
            if (!Kernel32.INSTANCE.QueryFullProcessImageName(handle, 0, path, size)) {
                return false;
            }
            String value = new String(path, 0, size.getValue()).toLowerCase(Locale.ROOT);
            return value.contains("\\.minecraft\\")
                    || value.contains("\\packages\\microsoft.4297127d64ec6_");
        } finally {
            Kernel32.INSTANCE.CloseHandle(handle);
        }
    }

    static float clamped(float value, int delta) {
        if (!Float.isFinite(value) || delta < -2000 || delta > 2000) {
            throw new IllegalArgumentException("Volume inválido.");
        }
        return Math.max(0, Math.min(1, value + delta / 100f));
    }

    static boolean same(Source a, Source b) {
        return a != null
                && b != null
                && a.key().equals(b.key())
                && a.pid() == b.pid()
                && a.executable().equalsIgnoreCase(b.executable());
    }

    static int adjust(Source chosen, int delta, long ticket) throws Exception {
        return writeVolume(chosen, delta, null, ticket);
    }

    static int set(Source chosen, int percent, long ticket) throws Exception {
        if (percent < 0 || percent > 100) {
            throw new IllegalArgumentException("Volume inválido.");
        }
        return writeVolume(chosen, 0, percent, ticket);
    }

    private static int writeVolume(Source chosen, int delta, Integer absolute, long ticket)
            throws Exception {
        if (chosen == null) {
            throw new IllegalStateException("Escolha uma fonte de áudio em Players e aparelhos.");
        }
        clamped(0, delta);
        int[] found = {0}, percent = {0};
        visit(
                (s, v) -> {
                    if (!same(chosen, s)) {
                        return;
                    }
                    ControlMode.requireLocalAudio(s, ticket);
                    FloatByReference level = new FloatByReference();
                    check(call(v, 4, level));
                    float wanted =
                            absolute == null ? clamped(level.getValue(), delta) : absolute / 100f;
                    synchronized (AppAccess.class) {
                        ControlMode.requireLocalAudio(s, ticket);
                        check(call(v, 3, wanted, null));
                    }
                    FloatByReference read = new FloatByReference();
                    check(call(v, 4, read));
                    if (Math.abs(read.getValue() - wanted) > .002f) {
                        throw new IllegalStateException(
                                "O player não confirmou o volume solicitado.");
                    }
                    percent[0] = Math.round(read.getValue() * 100);
                    found[0]++;
                });
        if (found[0] != 1) {
            throw new IllegalStateException(
                    "A sessão do player foi encerrada. Atualize Players e aparelhos e escolha-o novamente.");
        }
        return percent[0];
    }

    static void verify() {
        Source a = new Source("session", 12, "Spotify.exe", 1, 50, false);
        if (!same(a, new Source("session", 12, "spotify.exe", 0, 55, false))
                || same(a, new Source("new", 12, "Spotify.exe", 1, 50, false))
                || same(a, new Source("session", 13, "Spotify.exe", 1, 50, false))) {
            throw new AssertionError("Identidade da sessão insegura");
        }
        if (clamped(.99f, 5) != 1 || clamped(.01f, -5) != 0) {
            throw new AssertionError("Limites de volume");
        }
        for (float bad : new float[] {Float.NaN, Float.POSITIVE_INFINITY}) {
            try {
                clamped(bad, 2);
                throw new AssertionError("Volume inválido aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        System.out.println(
                "Áudio por aplicativo: identidade de sessão/PID/executável, limites e valores inválidos verificados.");
    }

    static void verifySpotifyVolume() throws Exception {
        List<Source> spotify =
                list().stream()
                        .filter(s -> s.executable().equalsIgnoreCase("Spotify.exe"))
                        .toList();
        if (spotify.size() != 1) {
            throw new IllegalStateException(
                    "O teste precisa de exatamente uma sessão Spotify disponível.");
        }
        Source target = spotify.get(0);
        Map<String, Float> before = new HashMap<>();
        visit(
                (s, v) -> {
                    FloatByReference value = new FloatByReference();
                    check(call(v, 4, value));
                    before.put(s.key(), value.getValue());
                });
        visit(
                (s, v) -> {
                    if (!same(target, s)) {
                        return;
                    }
                    FloatByReference original = new FloatByReference();
                    check(call(v, 4, original));
                    float test =
                            original.getValue() < .99f
                                    ? original.getValue() + .01f
                                    : original.getValue() - .01f;
                    try {
                        check(call(v, 3, test, null));
                        FloatByReference confirmed = new FloatByReference();
                        check(call(v, 4, confirmed));
                        if (Math.abs(confirmed.getValue() - test) > .001f) {
                            throw new AssertionError("Volume solicitado não confirmado");
                        }
                    } finally {
                        check(call(v, 3, original.getValue(), null));
                    }
                });
        visit(
                (s, v) -> {
                    if (!before.containsKey(s.key())) {
                        return;
                    }
                    FloatByReference value = new FloatByReference();
                    check(call(v, 4, value));
                    if (Math.abs(before.get(s.key()) - value.getValue()) > .001f) {
                        throw new AssertionError("Volume de sessão não restaurado: " + s.name());
                    }
                });
        System.out.println(
                "Volume Spotify real: escrita e leitura confirmadas, volume original restaurado e outras sessões preservadas.");
    }
}

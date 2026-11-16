package pessoal.spotify;

import com.sun.jna.*;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.*;

import java.util.*;

/** Interfaces COM do Windows Core Audio. Cada ponteiro adquirido é liberado. */
public final class SpotifyAudioService {
    static Set<Integer> spotifyPids() {
        Set<Integer> ids = new HashSet<>();
        WinNT.HANDLE snapshot =
                Kernel32.INSTANCE.CreateToolhelp32Snapshot(
                        Tlhelp32.TH32CS_SNAPPROCESS, new WinDef.DWORD(0));
        if (WinBase.INVALID_HANDLE_VALUE.equals(snapshot)) {
            throw new IllegalStateException("Não foi possível listar processos.");
        }
        try {
            Tlhelp32.PROCESSENTRY32 entry = new Tlhelp32.PROCESSENTRY32();
            if (Kernel32.INSTANCE.Process32First(snapshot, entry)) {
                do {
                    if (Native.toString(entry.szExeFile).equalsIgnoreCase("Spotify.exe")) {
                        ids.add(entry.th32ProcessID.intValue());
                    }
                } while (Kernel32.INSTANCE.Process32Next(snapshot, entry));
            }
        } finally {
            Kernel32.INSTANCE.CloseHandle(snapshot);
        }
        return ids;
    }

    private static Guid.GUID guid(String id) {
        return new Guid.GUID(id);
    }

    private static int call(Pointer self, int slot, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = self;
        System.arraycopy(args, 0, all, 1, args.length);
        Pointer address = self.getPointer(0).getPointer((long) slot * Native.POINTER_SIZE);
        return Function.getFunction(address, Function.ALT_CONVENTION).invokeInt(all);
    }

    private static void check(int hr) {
        if (hr < 0) {
            throw new IllegalStateException("Core Audio HRESULT: " + Integer.toHexString(hr));
        }
    }

    private static void release(Pointer p) {
        if (p != null) {
            call(p, 2);
        }
    }

    private static Pointer query(Pointer p, String id) {
        PointerByReference result = new PointerByReference();
        check(call(p, 0, guid(id), result));
        return result.getValue();
    }

    // null = diagnóstico somente leitura; 0 = mute; -1/+1 = volume.
    public int apply(Integer command, float step) {
        Set<Integer> spotify = spotifyPids();
        check(Ole32.INSTANCE.CoInitializeEx(null, 0).intValue());
        Pointer root = null, devices = null;
        int matched = 0;
        Integer muteTarget = null;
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
            for (int d = 0; d < count.getValue(); d++) {
                Pointer device = null, manager = null, sessions = null;
                try {
                    check(call(devices, 4, d, out));
                    device = out.getValue();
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
                    for (int s = 0; s < size.getValue(); s++) {
                        Pointer session = null, control = null, volume = null;
                        try {
                            check(call(sessions, 4, s, out));
                            session = out.getValue();
                            control = query(session, "{BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D}");
                            IntByReference pid = new IntByReference();
                            check(call(control, 14, pid));
                            if (!spotify.contains(pid.getValue())) {
                                continue;
                            }
                            volume = query(session, "{87CE5498-68D6-44E5-9215-6DA47EF883D8}");
                            if (command == null) {
                                FloatByReference level = new FloatByReference();
                                IntByReference mute = new IntByReference();
                                check(call(volume, 4, level));
                                check(call(volume, 6, mute));
                                System.out.printf(
                                        "Spotify PID %d: volume %.0f%%, mute %s%n",
                                        pid.getValue(),
                                        level.getValue() * 100,
                                        mute.getValue() != 0);
                            }
                            if (command != null) {
                                if (command == 2) {
                                    // Testa escrita/leitura e restaura o volume original mesmo se
                                    // houver erro.
                                    FloatByReference original = new FloatByReference();
                                    check(call(volume, 4, original));
                                    float test =
                                            original.getValue() < .99f
                                                    ? original.getValue() + .01f
                                                    : original.getValue() - .01f;
                                    try {
                                        check(call(volume, 3, test, null));
                                        FloatByReference read = new FloatByReference();
                                        check(call(volume, 4, read));
                                        if (Math.abs(read.getValue() - test) > .001f) {
                                            throw new IllegalStateException(
                                                    "Volume não corresponde ao valor solicitado.");
                                        }
                                        IntByReference muted = new IntByReference();
                                        check(call(volume, 6, muted));
                                        check(call(volume, 5, muted.getValue(), null));
                                        System.out.println(
                                                "Volume e setter de mute verificados para Spotify PID "
                                                        + pid.getValue());
                                    } finally {
                                        check(call(volume, 3, original.getValue(), null));
                                    }
                                } else if (command == 0) {
                                    IntByReference muted = new IntByReference();
                                    check(call(volume, 6, muted));
                                    if (muteTarget == null) {
                                        muteTarget = muted.getValue() == 0 ? 1 : 0;
                                    }
                                    check(call(volume, 5, muteTarget, null));
                                } else {
                                    FloatByReference current = new FloatByReference();
                                    check(call(volume, 4, current));
                                    check(
                                            call(
                                                    volume,
                                                    3,
                                                    Math.max(
                                                            0f,
                                                            Math.min(
                                                                    1f,
                                                                    current.getValue()
                                                                            + command * step)),
                                                    null));
                                }
                            }
                            matched++;
                        } finally {
                            release(volume);
                            release(control);
                            release(session);
                        }
                    }
                } catch (IllegalStateException ex) {
                    System.err.println(ex.getMessage());
                } finally {
                    release(sessions);
                    release(manager);
                    release(device);
                }
            }
            return matched;
        } finally {
            release(devices);
            release(root);
            Ole32.INSTANCE.CoUninitialize();
        }
    }
}

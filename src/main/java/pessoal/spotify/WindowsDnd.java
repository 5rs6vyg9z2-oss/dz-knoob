package pessoal.spotify;

import com.sun.jna.*;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.PointerByReference;

/** Ponte COM local de Quiet Hours; não abre Configurações nem altera regras de notificações. */
final class WindowsDnd {
    private static final String OFF = "Microsoft.QuietHoursProfile.Unrestricted",
            ON = "Microsoft.QuietHoursProfile.PriorityOnly";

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
                    "O controle de Não perturbe não está disponível nesta versão do Windows ("
                            + Integer.toHexString(hr)
                            + ").");
        }
    }

    private interface Action<T> {
        T run(Pointer settings);
    }

    private static synchronized <T> T settings(Action<T> action) {
        int initialized = Ole32.INSTANCE.CoInitializeEx(null, 0).intValue();
        check(initialized);
        Pointer settings = null;
        try {
            PointerByReference result = new PointerByReference();
            check(
                    Ole32.INSTANCE
                            .CoCreateInstance(
                                    new Guid.GUID("{f53321fa-34f8-4b7f-b9a3-361877cb94cf}"),
                                    null,
                                    4,
                                    new Guid.GUID("{6bff4732-81ec-4ffb-ae67-b6c1bc29631f}"),
                                    result)
                            .intValue());
            settings = result.getValue();
            return action.run(settings);
        } finally {
            if (settings != null) {
                call(settings, 2);
            }
            Ole32.INSTANCE.CoUninitialize();
        }
    }

    private static String get(Pointer settings) {
        PointerByReference result = new PointerByReference();
        check(call(settings, 3, result));
        Pointer value = result.getValue();
        try {
            return value == null ? "" : value.getWideString(0);
        } finally {
            if (value != null) {
                Ole32.INSTANCE.CoTaskMemFree(value);
            }
        }
    }

    static String profile() {
        return settings(WindowsDnd::get);
    }

    private static boolean known(String profile) {
        return profile.equals(OFF)
                || profile.equals(ON)
                || profile.equals("Microsoft.QuietHoursProfile.AlarmsOnly");
    }

    private static void put(Pointer settings, String profile) {
        if (!known(profile)) {
            throw new IllegalArgumentException("Perfil de notificações inválido.");
        }
        check(call(settings, 4, new WString(profile)));
        if (!get(settings).equals(profile)) {
            throw new IllegalStateException("O Windows não confirmou a alteração do Não perturbe.");
        }
    }

    static void set(boolean enabled) {
        settings(
                settings -> {
                    put(settings, enabled ? ON : OFF);
                    return null;
                });
    }

    static void restoreTestState(String profile) {
        settings(
                settings -> {
                    put(settings, profile);
                    return null;
                });
    }

    static void verify() {
        String before = profile();
        if (!known(before)) {
            throw new IllegalStateException(
                    "Perfil Windows desconhecido; teste não altera esse estado.");
        }
        try {
            set(true);
            if (!profile().equals(ON)) {
                throw new AssertionError("Não perturbe não ativou");
            }
            set(false);
            if (!profile().equals(OFF)) {
                throw new AssertionError("Não perturbe não desativou");
            }
        } finally {
            settings(
                    settings -> {
                        put(settings, before);
                        return null;
                    });
        }
        System.out.println(
                "DND_NATIVE_OK: ativação e desativação sem abrir Configurações, leitura confirmada e estado original restaurado.");
    }
}

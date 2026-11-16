package pessoal.spotify;

import com.sun.jna.platform.win32.Shell32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.ptr.IntByReference;

import java.util.*;

/** Abre o cliente instalado, inclusive a versão da Microsoft Store. */
final class SpotifyClient {
    static void open() {
        // ShellExecute usa o protocolo registrado no Windows, sem construir uma URI Java vazia.
        var result = Shell32.INSTANCE.ShellExecute(null, "open", "spotify:app", null, null, 1);
        long code = result == null ? 0 : result.longValue();
        if (code <= 32) {
            throw new IllegalStateException(
                    "O Windows não conseguiu abrir o Spotify (código "
                            + code
                            + "). Confira a instalação do aplicativo.");
        }
    }

    static boolean hasWindow() {
        Set<Integer> processes = new HashSet<>();
        try (var all = ProcessHandle.allProcesses()) {
            all.filter(
                            process ->
                                    process.info()
                                            .command()
                                            .map(
                                                    command ->
                                                            command.toLowerCase(Locale.ROOT)
                                                                    .endsWith("spotify.exe"))
                                            .orElse(false))
                    .forEach(process -> processes.add((int) process.pid()));
        }
        boolean[] found = {false};
        User32.INSTANCE.EnumWindows(
                (window, data) -> {
                    if (!User32.INSTANCE.IsWindowVisible(window)
                            || User32.INSTANCE.GetWindowTextLength(window) == 0) {
                        return true;
                    }
                    IntByReference pid = new IntByReference();
                    User32.INSTANCE.GetWindowThreadProcessId(window, pid);
                    if (processes.contains(pid.getValue())) {
                        found[0] = true;
                        return false;
                    }
                    return true;
                },
                null);
        return found[0];
    }
}

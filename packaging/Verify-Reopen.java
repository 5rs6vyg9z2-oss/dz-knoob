import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.ptr.IntByReference;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

/** Smoke test: fecha apenas a janela do PID informado e reabre pelo launcher. */
class VerifyReopen {
    static HWND frame(int pid, boolean visible) {
        HWND[] result = {null};
        User32.INSTANCE.EnumWindows(
                (h, d) -> {
                    IntByReference owner = new IntByReference();
                    User32.INSTANCE.GetWindowThreadProcessId(h, owner);
                    char[] name = new char[128];
                    User32.INSTANCE.GetClassName(h, name, name.length);
                    if (owner.getValue() == pid
                            && Native.toString(name).equals("SunAwtFrame")
                            && User32.INSTANCE.IsWindowVisible(h) == visible) {
                        result[0] = h;
                        return false;
                    }
                    return true;
                },
                null);
        return result[0];
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            fixture();
            return;
        }
        verify(
                Integer.parseInt(args[0]),
                Path.of(args[1]).toAbsolutePath(),
                Path.of(args[1]).toAbsolutePath().getParent().getParent());
    }

    static void fixture() throws Exception {
        Path folder =
                Files.createTempDirectory(Path.of("packaging").toAbsolutePath(), "reopen-fixture-");
        Files.createDirectory(folder.resolve("config"));
        Class<?> type = Class.forName("pessoal.spotify.RememberedLogin");
        var constructor = type.getDeclaredConstructor(Path.class);
        constructor.setAccessible(true);
        Object session = constructor.newInstance(folder.resolve("config/login-session.bin"));
        var save = type.getDeclaredMethod("save", String.class);
        save.setAccessible(true);
        var clear = type.getDeclaredMethod("clear");
        clear.setAccessible(true);
        Process app = null;
        try {
            save.invoke(session, "Local: fixture");
            Path jar = Path.of("target/DZ KnooB.jar").toAbsolutePath();
            app =
                    new ProcessBuilder(
                                    Path.of(System.getProperty("java.home"), "bin/java.exe")
                                            .toString(),
                                    "-jar",
                                    jar.toString())
                            .directory(folder.toFile())
                            .redirectError(ProcessBuilder.Redirect.DISCARD)
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .start();
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (frame((int) app.pid(), true) == null
                    && app.isAlive()
                    && System.nanoTime() < until) {
                Thread.sleep(100);
            }
            verify((int) app.pid(), jar, folder);
        } finally {
            if (app != null) {
                app.destroy();
                if (!app.waitFor(5, TimeUnit.SECONDS)) {
                    app.destroyForcibly().waitFor();
                }
            }
            clear.invoke(session);
            java.util.List<Path> cleanup;
            try (var paths = Files.walk(folder)) {
                cleanup = paths.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path path : cleanup) {
                for (int retry = 0; ; retry++) {
                    try {
                        Files.deleteIfExists(path);
                        break;
                    } catch (java.nio.file.FileSystemException busy) {
                        if (retry >= 30) {
                            throw busy;
                        }
                        Thread.sleep(100);
                    }
                }
            }
        }
    }

    static void verify(int pid, Path jar, Path working) throws Exception {
        HWND window = frame(pid, true);
        if (window == null) {
            throw new AssertionError("Painel principal não está visível");
        }
        User32.INSTANCE.PostMessage(window, 0x0010, new WPARAM(0), new LPARAM(0));
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (frame(pid, false) == null && System.nanoTime() < until) {
            Thread.sleep(100);
        }
        if (frame(pid, false) == null || !ProcessHandle.of(pid).orElseThrow().isAlive()) {
            throw new AssertionError("Fechar não manteve a instância na bandeja");
        }
        Process second =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "java.exe")
                                        .toString(),
                                "-jar",
                                jar.toString())
                        .directory(working.toFile())
                        .start();
        if (!second.waitFor(8, TimeUnit.SECONDS)) {
            second.destroy();
            throw new AssertionError("Segundo launcher não terminou");
        }
        until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (frame(pid, true) == null && System.nanoTime() < until) {
            Thread.sleep(100);
        }
        if (second.exitValue() != 0 || frame(pid, true) == null) {
            throw new AssertionError("Atalho não reabriu a instância existente");
        }
        System.out.println(
                "Reabertura real: fechar manteve o processo, segundo launcher terminou e painel voltou na mesma instância.");
    }
}

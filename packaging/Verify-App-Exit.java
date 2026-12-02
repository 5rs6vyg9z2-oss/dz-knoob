import java.awt.*;
import java.awt.event.ActionEvent;
import java.lang.reflect.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

import javax.swing.*;

/** Aciona Sair/Encerrar na EDT em processos e perfis isolados e confirma a liberação do lock. */
class VerifyAppExit {
    static JButton exitButton(Container parent) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton b && b.getText().equals("Encerrar")) {
                return b;
            }
            if (child instanceof Container c) {
                JButton found = exitButton(c);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--child")) {
            Class.forName("pessoal.spotify.Main")
                    .getMethod("main", String[].class)
                    .invoke(null, (Object) new String[0]);
            Files.writeString(Path.of("exit-ready"), "ready");
            EventQueue.invokeLater(
                    () -> {
                        try {
                            if (args[1].equals("tray")) {
                                TrayIcon[] icons = SystemTray.getSystemTray().getTrayIcons();
                                if (icons.length != 1) {
                                    throw new AssertionError("Bandeja não inicializou");
                                }
                                PopupMenu menu = icons[0].getPopupMenu();
                                for (int i = 0; i < menu.getItemCount(); i++) {
                                    MenuItem item = menu.getItem(i);
                                    if (item.getLabel().equals("Sair")) {
                                        for (var listener : item.getActionListeners()) {
                                            listener.actionPerformed(
                                                    new ActionEvent(
                                                            item,
                                                            ActionEvent.ACTION_PERFORMED,
                                                            "Sair"));
                                        }
                                        return;
                                    }
                                }
                                throw new AssertionError("Sair ausente");
                            } else {
                                Field field =
                                        Class.forName("pessoal.spotify.Main")
                                                .getDeclaredField("panel");
                                field.setAccessible(true);
                                JFrame frame = (JFrame) field.get(null);
                                JButton button = exitButton(frame.getContentPane());
                                if (button == null) {
                                    throw new AssertionError("Encerrar ausente");
                                }
                                button.doClick();
                            }
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            return;
        }
        Path jar = Path.of(args.length > 0 ? args[0] : "target/DZ KnooB.jar").toAbsolutePath(),
                script = Path.of("packaging/Verify-App-Exit.java").toAbsolutePath();
        Path folder =
                Files.createTempDirectory(Path.of("packaging").toAbsolutePath(), "exit-fixture-");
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
            for (String mode : java.util.List.of("tray", "footer", "tray")) {
                Path ready = folder.resolve("exit-ready");
                Files.deleteIfExists(ready);
                app =
                        new ProcessBuilder(
                                        Path.of(System.getProperty("java.home"), "bin/java.exe")
                                                .toString(),
                                        "--class-path",
                                        jar.toString(),
                                        script.toString(),
                                        "--child",
                                        mode)
                                .directory(folder.toFile())
                                .redirectError(ProcessBuilder.Redirect.DISCARD)
                                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                                .start();
                long startupDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
                while (!Files.exists(ready)
                        && app.isAlive()
                        && System.nanoTime() < startupDeadline) {
                    Thread.sleep(100);
                }
                if (!Files.exists(ready)) {
                    throw new AssertionError("Inicialização do teste não terminou: " + mode);
                }
                if (!app.waitFor(15, TimeUnit.SECONDS)) {
                    new ProcessBuilder(
                                    Path.of(System.getProperty("java.home"), "bin/jcmd.exe")
                                            .toString(),
                                    Long.toString(app.pid()),
                                    "Thread.print")
                            .inheritIO()
                            .start()
                            .waitFor();
                    throw new AssertionError("Encerramento pela interface ficou preso: " + mode);
                }
                if (app.exitValue() != 0) {
                    throw new AssertionError("Saída falhou: " + mode);
                }
                try (FileChannel channel =
                                FileChannel.open(
                                        folder.resolve("config/instance.lock"),
                                        StandardOpenOption.WRITE);
                        FileLock lock = channel.tryLock()) {
                    if (lock == null) {
                        throw new AssertionError("Lock não foi liberado");
                    }
                }
                System.out.println(
                        "Encerramento "
                                + mode
                                + ": processo terminou e próxima inicialização ficou desbloqueada.");
            }
        } finally {
            if (app != null && app.isAlive()) {
                app.destroyForcibly().waitFor();
            }
            clear.invoke(session);
            java.util.List<Path> paths;
            try (var walk = Files.walk(folder)) {
                paths = walk.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path path : paths) {
                for (int i = 0; ; i++) {
                    try {
                        Files.deleteIfExists(path);
                        break;
                    } catch (FileSystemException busy) {
                        if (i >= 30) {
                            throw busy;
                        }
                        Thread.sleep(100);
                    }
                }
            }
        }
    }
}

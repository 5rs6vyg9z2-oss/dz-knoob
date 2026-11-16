package pessoal.spotify;

import com.sun.jna.platform.win32.*;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.concurrent.*;

import javax.swing.*;

/** Testa envio real somente numa janela sintética; não ajusta áudio nem programas da pessoa. */
final class LocalInputSelfTest {
    static void verify() throws Exception {
        Path dir = Files.createTempDirectory("knoob-input-test");
        JFrame[] frame = {null};
        var received = new LinkedBlockingQueue<Integer>();
        var commands = new ArrayBlockingQueue<Integer>(30);
        boolean previous = ControlMode.local();
        try (KeyboardHook hook = new KeyboardHook(commands, true)) {
            hook.bindings(new KeyBindings(0x22, 0x21, 0x20));
            ControlMode.restore("Local: teste");
            AppAccess.resume();
            SwingUtilities.invokeAndWait(
                    () -> {
                        JFrame f = new JFrame("DZ KnooB • teste isolado de atalhos");
                        JPanel area = new JPanel();
                        area.setFocusable(true);
                        area.addKeyListener(
                                new KeyAdapter() {
                                    public void keyPressed(KeyEvent e) {
                                        received.offer(e.getKeyCode());
                                    }
                                });
                        f.add(area);
                        f.setSize(420, 180);
                        f.setLocationRelativeTo(null);
                        f.setVisible(true);
                        f.toFront();
                        area.requestFocusInWindow();
                        frame[0] = f;
                    });
            var h = User32.INSTANCE.FindWindow(null, frame[0].getTitle());
            LocalControl control = new LocalControl(dir.resolve("mapping.properties"));
            control.target(
                    new LocalControl.Window(
                            h, (int) ProcessHandle.current().pid(), frame[0].getTitle()));
            control.save(
                    new LocalControl.Shortcut[] {
                        LocalControl.Shortcut.PAGE_DOWN,
                        LocalControl.Shortcut.PAGE_UP,
                        LocalControl.Shortcut.SPACE,
                        LocalControl.Shortcut.RIGHT,
                        LocalControl.Shortcut.LEFT
                    });
            for (int attempt = 0; attempt < 10; attempt++) {
                if (h.equals(User32.INSTANCE.GetForegroundWindow())) {
                    break;
                }
                User32.INSTANCE.SetForegroundWindow(h);
                Thread.sleep(100);
            }
            // A janela de teste recebe um clique real para cumprir a regra de foco do Windows.
            Robot robot = new Robot();
            Point position = frame[0].getLocationOnScreen();
            robot.mouseMove(position.x + 100, position.y + 100);
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
            robot.waitForIdle();
            control.volume(2);
            control.volume(-2);
            control.clicks(1);
            control.clicks(2);
            control.clicks(3);
            for (int key :
                    new int[] {
                        KeyEvent.VK_PAGE_DOWN,
                        KeyEvent.VK_PAGE_UP,
                        KeyEvent.VK_SPACE,
                        KeyEvent.VK_RIGHT,
                        KeyEvent.VK_LEFT
                    }) {
                Integer actual = received.poll(3, TimeUnit.SECONDS);
                if (actual == null || actual != key) {
                    throw new AssertionError(
                            "Atalho local não chegou à janela de teste: " + key + " / " + actual);
                }
            }
            if (!commands.isEmpty()) {
                throw new AssertionError("Comandos locais voltaram ao hook (loop)");
            }
            control.target(new LocalControl.Window(h, 0, "PID incorreto"));
            try {
                control.clicks(1);
                throw new AssertionError("Alvo trocado aceito");
            } catch (IllegalStateException expected) {
            }
            control.target(
                    new LocalControl.Window(h, (int) ProcessHandle.current().pid(), "teste"));
            AppAccess.logout();
            try {
                control.clicks(1);
                throw new AssertionError("Atalho enviado após logout");
            } catch (IllegalStateException expected) {
            }
            System.out.println(
                    "Atalhos reais: cinco gestos entregues à janela sintética, sem recursão no hook; alvo trocado e sessão encerrada bloqueados.");
        } finally {
            AppAccess.logout();
            ControlMode.restore(previous ? "Local: teste" : "Premium: teste");
            if (frame[0] != null) {
                SwingUtilities.invokeAndWait(() -> frame[0].dispose());
            }
            Files.deleteIfExists(dir.resolve("mapping.properties"));
            Files.delete(dir);
        }
    }
}

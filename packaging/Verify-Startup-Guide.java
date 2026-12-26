package pessoal.spotify;

import java.awt.*;
import java.lang.reflect.Field;
import java.util.concurrent.*;

import javax.swing.*;

/** O assistente inicial não bloqueia startup; a reabertura preserva maximização. */
class VerifyStartupGuide {
    public static void main(String[] args) throws Exception {
        if (WindowPresentation.restoredState(Frame.MAXIMIZED_BOTH | Frame.ICONIFIED)
                        != Frame.MAXIMIZED_BOTH
                || WindowPresentation.restoredState(Frame.ICONIFIED) != Frame.NORMAL) {
            throw new AssertionError("Reabertura perdeu o estado de maximização");
        }
        JFrame[] owner = {null};
        JDialog[] guide = {null};
        FutureTask<Void> startup =
                new FutureTask<>(
                        () -> {
                            owner[0] = new JFrame("Fixture de inicialização");
                            owner[0].setSize(640, 480);
                            owner[0].setVisible(true);
                            KnobSetup setup = new KnobSetup(owner[0], null, true);
                            Field field = KnobSetup.class.getDeclaredField("dialog");
                            field.setAccessible(true);
                            guide[0] = (JDialog) field.get(setup);
                            setup.showGuide(
                                    () -> {
                                        throw new AssertionError("Fechar sem salvar abriu players");
                                    });
                            if (guide[0].isModal()
                                    || !guide[0].isShowing()
                                    || !owner[0].isEnabled()) {
                                throw new AssertionError("Assistente bloqueou painel");
                            }
                            return null;
                        });
        try {
            EventQueue.invokeLater(startup);
            startup.get(10, TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(
                    () -> {
                        guide[0].dispose();
                        owner[0].setExtendedState(Frame.ICONIFIED);
                        WindowPresentation.show(owner[0]);
                        if ((owner[0].getExtendedState() & Frame.ICONIFIED) != 0) {
                            throw new AssertionError("Janela não restaurada");
                        }
                    });
            System.out.println(
                    "STARTUP_GUIDE_OK: startup continua com assistente aberto; painel habilitado e restauração verificados.");
        } finally {
            SwingUtilities.invokeAndWait(
                    () -> {
                        if (guide[0] != null) {
                            guide[0].dispose();
                        }
                        if (owner[0] != null) {
                            owner[0].dispose();
                        }
                    });
        }
    }
}

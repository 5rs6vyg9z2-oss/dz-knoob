import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

import javax.swing.*;

class VerifyVolumeInteraction {
    static class Queue extends AbstractExecutorService {
        List<Runnable> jobs = new ArrayList<>();

        public void execute(Runnable r) {
            jobs.add(r);
        }

        public void shutdown() {}

        public List<Runnable> shutdownNow() {
            return List.of();
        }

        public boolean isShutdown() {
            return false;
        }

        public boolean isTerminated() {
            return false;
        }

        public boolean awaitTermination(long t, TimeUnit u) {
            return true;
        }
    }

    static Field field(Class<?> type, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    Object panel = null;
                    try {
                        Class<?> type = Class.forName("pessoal.spotify.VolumePanel"),
                                api = Class.forName("pessoal.spotify.SpotifyApi");
                        var constructor =
                                type.getDeclaredConstructor(
                                        api,
                                        ExecutorService.class,
                                        IntSupplier.class,
                                        BiConsumer.class);
                        constructor.setAccessible(true);
                        Queue queue = new Queue();
                        panel =
                                constructor.newInstance(
                                        null,
                                        queue,
                                        (IntSupplier) () -> 2,
                                        (BiConsumer<String, Boolean>) (s, e) -> {});
                        Class<?> snapshot = Class.forName("pessoal.spotify.VolumePanel$Snapshot");
                        var sc = snapshot.getDeclaredConstructors()[0];
                        sc.setAccessible(true);
                        field(type, "state")
                                .set(
                                        panel,
                                        sc.newInstance(
                                                0L, false, null, "test", "Fixture", 50, true));
                        JSlider slider = (JSlider) field(type, "slider").get(panel);
                        field(type, "syncing").set(panel, true);
                        slider.setValue(50);
                        field(type, "syncing").set(panel, false);
                        var enable = type.getDeclaredMethod("enableControls", boolean.class);
                        enable.setAccessible(true);
                        enable.invoke(panel, true);
                        JButton plus = (JButton) field(type, "plus").get(panel);
                        plus.doClick(0);
                        if (slider.getValue() != 52) {
                            throw new AssertionError(
                                    "Botão aumentou o texto, mas a barra ficou no valor antigo: "
                                            + slider.getValue());
                        }
                        plus.doClick(0);
                        if (slider.getValue() != 54) {
                            throw new AssertionError("Segundo clique durante envio foi perdido");
                        }
                        if (queue.jobs.size() != 1) {
                            throw new AssertionError("Ajustes criaram envios paralelos");
                        }
                        System.out.println(
                                "VOLUME_INTERACTION_OK: barra e porcentagem sincronizadas, cliques rápidos preservados e um envio por vez; nenhum player real alterado.");
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    } finally {
                        if (panel != null) {
                            try {
                                var close = panel.getClass().getDeclaredMethod("close");
                                close.setAccessible(true);
                                close.invoke(panel);
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        }
                    }
                });
    }
}

import java.awt.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.*;

import javax.swing.*;

class VerifyCompactVolume {
    static void layout(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container next) {
                layout(next);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path fixture = Files.createTempDirectory("volume-layout-");
        ExecutorService work = Executors.newSingleThreadExecutor();
        try {
            Class<?> apiClass = Class.forName("pessoal.spotify.SpotifyApi"),
                    panelClass = Class.forName("pessoal.spotify.ControlPanel");
            var ac = apiClass.getDeclaredConstructor(Path.class);
            ac.setAccessible(true);
            Object api = ac.newInstance(fixture.resolve("test.properties"));
            var constructor = panelClass.getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            SwingUtilities.invokeAndWait(
                    () -> {
                        JFrame panel = null;
                        try {
                            panel =
                                    (JFrame)
                                            constructor.newInstance(
                                                    api,
                                                    null,
                                                    work,
                                                    work,
                                                    (Runnable) () -> {},
                                                    (Runnable) () -> {},
                                                    (Consumer<Boolean>) v -> {},
                                                    (IntConsumer) v -> {},
                                                    (IntSupplier) () -> 2);
                            panel.addNotify();
                            var field = panelClass.getDeclaredField("volumePanel");
                            field.setAccessible(true);
                            JComponent volume = (JComponent) field.get(panel);
                            var verify = volume.getClass().getDeclaredMethod("verifyLayout");
                            verify.setAccessible(true);
                            var settings =
                                    Class.forName("pessoal.spotify.KnobSettings")
                                            .getDeclaredField("values");
                            settings.setAccessible(true);
                            var values = (java.util.Properties) settings.get(null);
                            var appearance = panelClass.getDeclaredMethod("applyAppearance");
                            appearance.setAccessible(true);
                            var percentField = volume.getClass().getDeclaredField("percent");
                            percentField.setAccessible(true);
                            JLabel percent = (JLabel) percentField.get(volume);
                            percent.setText("100%");
                            for (int scale : new int[] {80, 100, 130}) {
                                values.setProperty("font_scale", Integer.toString(scale));
                                values.setProperty("widget_scale", Integer.toString(scale));
                                appearance.invoke(panel);
                                for (int width : new int[] {760, 1120, 1920}) {
                                    panel.setSize(width, 760);
                                    panel.validate();
                                    Container shell = panel.getContentPane();
                                    for (var listener : shell.getComponentListeners()) {
                                        listener.componentResized(
                                                new java.awt.event.ComponentEvent(
                                                        shell,
                                                        java.awt.event.ComponentEvent
                                                                .COMPONENT_RESIZED));
                                    }
                                    layout(panel);
                                    verify.invoke(volume);
                                    if (percent.getFontMetrics(percent.getFont())
                                                    .stringWidth(percent.getText())
                                            > Math.min(
                                                    percent.getWidth(),
                                                    volume.getWidth()
                                                            - volume.getInsets().left
                                                            - volume.getInsets().right)) {
                                        throw new AssertionError(
                                                "Porcentagem cortada na escala " + scale);
                                    }
                                    JComponent card = (JComponent) volume.getParent();
                                    JPanel row = (JPanel) card.getParent();
                                    if (!BorderLayout.EAST.equals(
                                            ((BorderLayout) row.getLayout())
                                                    .getConstraints(card))) {
                                        throw new AssertionError("Volume fora da lateral");
                                    }
                                    System.out.println(
                                            "VOLUME_LAYOUT_OK "
                                                    + width
                                                    + "px escala "
                                                    + scale
                                                    + "%: vertical, lateral e sem corte da porcentagem.");
                                }
                            }
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        } finally {
                            if (panel != null) {
                                panel.dispose();
                            }
                        }
                    });
        } finally {
            work.shutdownNow();
            Files.deleteIfExists(fixture);
        }
    }
}

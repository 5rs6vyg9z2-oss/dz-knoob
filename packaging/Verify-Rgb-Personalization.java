package pessoal.spotify;

import java.awt.*;
import java.awt.image.*;
import java.nio.file.*;

import javax.imageio.*;
import javax.swing.*;

class VerifyRgbPersonalization {
    static java.util.List<JButton> buttons = new java.util.ArrayList<>();

    static void visit(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof JButton b) {
                buttons.add(b);
            }
            if (child instanceof Container box) {
                visit(box);
            }
        }
    }

    static JScrollPane scroll(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof JScrollPane pane) {
                return pane;
            }
            if (child instanceof Container box) {
                JScrollPane result = scroll(box);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    static JButton button(String name) {
        return buttons.stream().filter(b -> name.equals(b.getText())).findFirst().orElseThrow();
    }

    public static void main(String[] args) throws Exception {
        KnobSettings.load();
        Color[] theme = ThemePalette.THEMES[0].colors();
        KnobSettings.appearance(
                theme[0], theme[1], theme[2], 100, 100, "DZ", true, "aurora", 30, 150, false);
        KnobSettings.load();
        if (!KnobSettings.spectrumPreset().equals("aurora")
                || KnobSettings.spectrumIntensity() != 30
                || KnobSettings.spectrumSpeed() != 150
                || KnobSettings.spectrumMotion()) {
            throw new AssertionError("Preferências perdidas");
        }
        for (String bad : new String[] {"../../file", "<html>", "unknown"}) {
            try {
                KnobSettings.appearance(
                        theme[0], theme[1], theme[2], 100, 100, "DZ", true, bad, 70, 100, true);
                throw new AssertionError("Preset inválido aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        if (!KnobSettings.spectrumPreset().equals("aurora")) {
            throw new AssertionError("Entrada inválida alterou configuração");
        }
        SwingUtilities.invokeAndWait(
                () -> {
                    AppearanceEditor editor = new AppearanceEditor(null, () -> {});
                    try {
                        editor.addNotify();
                        editor.validate();
                        visit(editor.getContentPane());
                        button("Pôr do sol").doClick();
                        button("Vibrante").doClick();
                        button("Calma").doClick();
                        if (!KnobSettings.spectrumPreset().equals("aurora")) {
                            throw new AssertionError("Prévia alterou configurações");
                        }
                        JScrollPane scroll = scroll(editor.getContentPane());
                        scroll.getViewport().setViewPosition(new Point(0, 810));
                        BufferedImage image =
                                new BufferedImage(
                                        editor.getContentPane().getWidth(),
                                        editor.getContentPane().getHeight(),
                                        BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = image.createGraphics();
                        editor.getContentPane().printAll(g);
                        g.dispose();
                        ImageIO.write(image, "png", Path.of("rgb-settings-preview.png").toFile());
                        button("Salvar alterações").doClick();
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    } finally {
                        editor.dispose();
                    }
                });
        KnobSettings.load();
        if (!KnobSettings.spectrumPreset().equals("sunset")
                || KnobSettings.spectrumIntensity() != 100
                || KnobSettings.spectrumSpeed() != 50) {
            throw new AssertionError("Salvar não aplicou escolhas");
        }
        for (SpectrumStyle.Preset preset : SpectrumStyle.PRESETS) {
            BufferedImage image = new BufferedImage(900, 500, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            SpectrumStyle.paint(g, 900, 500, preset.id(), theme[2], 100, .45);
            g.dispose();
        }
        System.out.println(
                "RGB_PERSONALIZATION_OK: prévia sem salvar, persistência, escolhas clicáveis, presets inválidos rejeitados e nove paletas renderizadas.");
        System.exit(0);
    }
}

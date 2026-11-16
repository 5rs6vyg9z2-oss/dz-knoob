package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Preferências visuais aplicadas sem reiniciar e sem alterar o controle do teclado. */
final class Appearance {
    static void edit(JFrame owner, Runnable apply) {
        new AppearanceEditor(owner, apply).setVisible(true);
    }

    static void apply(Component component, Color bg, Color text, Color accent) {
        if (component instanceof GraffitiSignature || component instanceof SoundArtwork) {
            return;
        }
        if (component instanceof JComponent c) {
            Font base = (Font) c.getClientProperty("appearance.font");
            if (base == null && c.getFont() != null) {
                base = c.getFont();
                c.putClientProperty("appearance.font", base);
            }
            if (base != null) {
                c.setFont(base.deriveFont(base.getSize2D() * KnobSettings.fontScale() / 100f));
            }
            Color foreground = (Color) c.getClientProperty("appearance.foreground");
            if (foreground == null && c.getForeground() != null) {
                foreground = c.getForeground();
                c.putClientProperty("appearance.foreground", foreground);
            }
            if (foreground != null) {
                int rgb = foreground.getRGB() & 0xffffff;
                if (rgb == 0xf8f8f8) {
                    c.setForeground(text);
                } else if (rgb == 0x1ed760) {
                    c.setForeground(accent);
                } else if (rgb == 0xa2a2a2) {
                    c.setForeground(mix(text, bg, .65));
                }
            }
            if (c instanceof JPanel || c instanceof JViewport) {
                c.setBackground(bg);
            }
            if (c instanceof AbstractButton && c.getBorder() instanceof EmptyBorder) {
                Insets baseInsets = (Insets) c.getClientProperty("appearance.insets");
                if (baseInsets == null) {
                    baseInsets = c.getInsets();
                    c.putClientProperty("appearance.insets", baseInsets);
                }
                double scale = KnobSettings.widgetScale() / 100.0;
                c.setBorder(
                        new EmptyBorder(
                                (int) (baseInsets.top * scale),
                                (int) (baseInsets.left * scale),
                                (int) (baseInsets.bottom * scale),
                                (int) (baseInsets.right * scale)));
                if (c.isMaximumSizeSet()) {
                    c.setMaximumSize(
                            new Dimension(
                                    Integer.MAX_VALUE, Math.max(44, c.getPreferredSize().height)));
                }
                if (foreground != null && foreground.equals(Color.BLACK)) {
                    c.setForeground(ThemePalette.onAccent(accent));
                }
            }
            if (c instanceof JComboBox<?>) {
                int height = 40 * KnobSettings.widgetScale() / 100;
                c.setPreferredSize(new Dimension(160, height));
                c.setMaximumSize(new Dimension(190, height));
            }
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                apply(child, bg, text, accent);
            }
        }
    }

    static Color mix(Color a, Color b, double amount) {
        return new Color(
                (int) (a.getRed() * amount + b.getRed() * (1 - amount)),
                (int) (a.getGreen() * amount + b.getGreen() * (1 - amount)),
                (int) (a.getBlue() * amount + b.getBlue() * (1 - amount)));
    }
}

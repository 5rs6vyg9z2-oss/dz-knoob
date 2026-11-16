package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class UiKit {
    static final Color WHITE = new Color(248, 248, 248),
            MUTED = new Color(162, 162, 162),
            GREEN = new Color(30, 215, 96);

    static Color bg() {
        return KnobSettings.color("background", 0x0a0a0a);
    }

    static Color accent() {
        return KnobSettings.color("accent", 0x1ed760);
    }

    static Color text() {
        return KnobSettings.color("text", 0xf8f8f8);
    }

    static JPanel clear() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        return p;
    }

    static JLabel label(String text, int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", size >= 16 ? Font.BOLD : Font.PLAIN, size));
        l.setForeground(color);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    static JPanel card() {
        JPanel p =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(Appearance.mix(UiKit.text(), bg(), .055));
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                        g.setColor(Appearance.mix(UiKit.text(), bg(), .14));
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 22, 22);
                        g.dispose();
                    }
                };
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(18, 20, 18, 20));
        return p;
    }

    static JButton button(String title, boolean primary, Runnable action) {
        JButton b =
                new JButton(title) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color fill = primary ? accent() : Appearance.mix(UiKit.text(), bg(), .10);
                        if (getModel().isRollover()) {
                            fill = fill.brighter();
                        }
                        g.setColor(fill);
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                        g.dispose();
                        super.paintComponent(graphics);
                    }
                };
        b.setFont(new Font("Segoe UI", Font.BOLD, 13));
        b.setForeground(primary ? Color.BLACK : WHITE);
        b.setContentAreaFilled(false);
        b.setOpaque(false);
        b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(12, 16, 12, 16));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        return b;
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}

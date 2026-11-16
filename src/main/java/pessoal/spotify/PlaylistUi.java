package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.border.AbstractBorder;

/** Biblioteca visual com cartões que acompanham a paleta do aplicativo. */
final class PlaylistUi {
    static JTextField link(String value) {
        JTextField field =
                new JTextField(value) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(Appearance.mix(UiKit.text(), UiKit.bg(), .045));
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                        g.dispose();
                        super.paintComponent(graphics);
                    }
                };
        field.setOpaque(false);
        field.setForeground(UiKit.text());
        field.setCaretColor(UiKit.accent());
        field.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        field.setBorder(
                new AbstractBorder() {
                    public Insets getBorderInsets(Component c) {
                        return new Insets(12, 14, 12, 14);
                    }

                    public Insets getBorderInsets(Component c, Insets insets) {
                        insets.set(12, 14, 12, 14);
                        return insets;
                    }

                    public void paintBorder(
                            Component c, Graphics graphics, int x, int y, int width, int height) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(
                                Appearance.mix(
                                        c.hasFocus() ? UiKit.accent() : UiKit.text(),
                                        UiKit.bg(),
                                        c.hasFocus() ? .7 : .22));
                        g.drawRoundRect(x, y, width - 1, height - 1, 20, 20);
                        g.dispose();
                    }
                });
        field.setMaximumSize(
                new Dimension(
                        Integer.MAX_VALUE, Math.max(48, 50 * KnobSettings.widgetScale() / 100)));
        return field;
    }

    static void finish(JDialog dialog, String title) {
        dialog.getRootPane().putClientProperty("knoob.mainChrome", true);
        DialogStyle.install(dialog, title, true);
        Appearance.apply(dialog.getContentPane(), UiKit.bg(), UiKit.text(), UiKit.accent());
        dialog.addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        round(dialog);
                    }
                });
        round(dialog);
    }

    private static void round(JDialog dialog) {
        try {
            if (dialog.getGraphicsConfiguration()
                    .getDevice()
                    .isWindowTranslucencySupported(
                            GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
                dialog.setShape(
                        new java.awt.geom.RoundRectangle2D.Double(
                                0, 0, dialog.getWidth(), dialog.getHeight(), 16, 16));
            }
        } catch (UnsupportedOperationException ignored) {
        }
    }

    static Component row(SpotifyApi.Playlist playlist, boolean selected, boolean focus) {
        return row(playlist, selected, focus, null);
    }

    static Component row(
            SpotifyApi.Playlist playlist,
            boolean selected,
            boolean focus,
            java.awt.image.BufferedImage cover) {
        JPanel card =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int w = getWidth(), h = getHeight();
                        Color accent = UiKit.accent(), bg = UiKit.bg(), text = UiKit.text();
                        g.setColor(
                                Appearance.mix(
                                        selected || focus ? accent : text,
                                        bg,
                                        selected ? .18 : focus ? .11 : .045));
                        g.fillRoundRect(6, 6, w - 12, h - 12, 24, 24);
                        if (selected || focus) {
                            g.setColor(Appearance.mix(accent, bg, .65));
                            g.drawRoundRect(6, 6, w - 13, h - 13, 24, 24);
                        }
                        int x = 20, y = 20, size = Math.min(w - 40, h - 100);
                        g.setPaint(
                                new GradientPaint(
                                        x,
                                        y,
                                        Appearance.mix(accent, bg, .55),
                                        x + size,
                                        y + size,
                                        Appearance.mix(accent, bg, .16)));
                        g.fillRoundRect(x, y, size, size, 18, 18);
                        g.setColor(Appearance.mix(text, bg, .12));
                        g.fillOval(x + size / 8, y + size / 8, size * 3 / 4, size * 3 / 4);
                        g.setStroke(new BasicStroke(1f));
                        for (int ring = 0; ring < 6; ring++) {
                            int d = size * 3 / 4 - ring * size / 14;
                            g.setColor(Appearance.mix(text, bg, .16));
                            g.drawOval(x + (size - d) / 2, y + (size - d) / 2, d, d);
                        }
                        g.setColor(accent);
                        g.fillOval(x + size * 3 / 8, y + size * 3 / 8, size / 4, size / 4);
                        g.setColor(bg);
                        g.fillOval(x + size / 2 - 3, y + size / 2 - 3, 6, 6);
                        if (cover != null) {
                            Shape oldClip = g.getClip();
                            g.clip(
                                    new java.awt.geom.RoundRectangle2D.Double(
                                            x, y, size, size, 18, 18));
                            int iw = cover.getWidth(), ih = cover.getHeight();
                            double zoom = Math.max((double) size / iw, (double) size / ih);
                            int dw = (int) Math.ceil(iw * zoom), dh = (int) Math.ceil(ih * zoom);
                            g.setRenderingHint(
                                    RenderingHints.KEY_INTERPOLATION,
                                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                            g.drawImage(
                                    cover, x + (size - dw) / 2, y + (size - dh) / 2, dw, dh, null);
                            g.setClip(oldClip);
                        }
                        if (selected) {
                            int cx = x + size - 17, cy = y + size - 17;
                            g.setColor(accent);
                            g.fillOval(cx - 15, cy - 15, 30, 30);
                            g.setColor(bg);
                            g.setStroke(
                                    new BasicStroke(
                                            2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                            g.drawLine(cx - 6, cy, cx - 1, cy + 5);
                            g.drawLine(cx - 1, cy + 5, cx + 7, cy - 5);
                        }
                        float scale = KnobSettings.fontScale() / 100f;
                        g.setFont(new Font("Segoe UI", Font.BOLD, 14).deriveFont(14 * scale));
                        g.setColor(text);
                        int baseline = y + size + 24;
                        String rest = playlist.name();
                        for (int line = 0; line < 2 && !rest.isEmpty(); line++) {
                            FontMetrics fm = g.getFontMetrics();
                            int end = rest.length();
                            while (end > 1 && fm.stringWidth(rest.substring(0, end)) > w - 40) {
                                end--;
                            }
                            if (end < rest.length() && line == 0) {
                                int space = rest.lastIndexOf(' ', end);
                                if (space > 0) {
                                    end = space;
                                }
                            }
                            String part = rest.substring(0, end);
                            rest = rest.substring(end).stripLeading();
                            if (line == 1 && !rest.isEmpty()) {
                                part = ellipsize(part + rest, g.getFontMetrics(), w - 40);
                            }
                            g.drawString(
                                    part, 20, baseline + line * g.getFontMetrics().getHeight());
                        }
                        g.setFont(new Font("Segoe UI", Font.PLAIN, 11).deriveFont(11 * scale));
                        g.setColor(Appearance.mix(text, bg, .60));
                        g.drawString(
                                ellipsize(
                                        playlist.owner().isBlank()
                                                ? "Playlist Spotify"
                                                : playlist.owner(),
                                        g.getFontMetrics(),
                                        w - 40),
                                20,
                                h - 22);
                        g.dispose();
                    }
                };
        card.setOpaque(false);
        card.getAccessibleContext().setAccessibleName(playlist.name() + " · " + playlist.owner());
        return card;
    }

    private static String ellipsize(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width) {
            return text;
        }
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + "…") > width) {
            end--;
        }
        return text.substring(0, end) + "…";
    }
}

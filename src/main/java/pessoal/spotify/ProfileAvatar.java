package pessoal.spotify;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;

import javax.swing.*;

/** Avatar circular do perfil; sem foto, usa a inicial da pessoa. */
final class ProfileAvatar extends JPanel {
    private BufferedImage photo;
    private String initial = "♪";

    ProfileAvatar(int size) {
        setOpaque(false);
        setPreferredSize(new Dimension(size, size));
        setMaximumSize(new Dimension(size, size));
    }

    void show(SpotifyApi.Profile profile, BufferedImage image) {
        photo = image;
        initial =
                profile == null || profile.name().isBlank()
                        ? "♪"
                        : new String(Character.toChars(profile.name().codePointAt(0)))
                                .toUpperCase(java.util.Locale.ROOT);
        setToolTipText(
                profile == null
                        ? "Seu perfil Spotify"
                        : "<html>" + UiKit.escape(profile.name()) + "</html>");
        repaint();
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int size = Math.min(getWidth(), getHeight()) - 4,
                x = (getWidth() - size) / 2,
                y = (getHeight() - size) / 2;
        if (size <= 0) {
            g.dispose();
            return;
        }
        Shape originalClip = g.getClip();
        g.clip(new Ellipse2D.Double(x, y, size, size));
        if (photo != null) {
            double scale = (double) size / Math.min(photo.getWidth(), photo.getHeight());
            int w = (int) (photo.getWidth() * scale), h = (int) (photo.getHeight() * scale);
            g.drawImage(photo, x + (size - w) / 2, y + (size - h) / 2, w, h, null);
        } else {
            g.setPaint(
                    new GradientPaint(
                            x,
                            y,
                            UiKit.accent(),
                            x + size,
                            y + size,
                            UiKit.accent().darker().darker()));
            g.fillOval(x, y, size, size);
            g.setColor(Color.WHITE);
            g.setFont(new Font("Segoe UI", Font.BOLD, size / 2));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(
                    initial,
                    x + (size - fm.stringWidth(initial)) / 2,
                    y + (size + fm.getAscent() - fm.getDescent()) / 2);
        }
        g.setClip(originalClip);
        g.setColor(UiKit.accent());
        g.setStroke(new BasicStroke(2));
        g.drawOval(x, y, size, size);
        g.dispose();
    }
}

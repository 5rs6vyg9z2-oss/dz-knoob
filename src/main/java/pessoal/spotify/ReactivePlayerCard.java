package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class ReactivePlayerCard extends JPanel {
    private final LivePlayerPanel player;

    ReactivePlayerCard(LivePlayerPanel player) {
        this.player = player;
        setAlignmentX(LEFT_ALIGNMENT);
        setOpaque(false);
        setBorder(new EmptyBorder(22, 22, 22, 22));
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.clip(new java.awt.geom.RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 28, 28));
        g.setColor(Appearance.mix(UiKit.text(), UiKit.bg(), .055));
        g.fillRect(0, 0, getWidth(), getHeight());
        if (player.reactive()) {
            SpectrumStyle.paint(
                    g,
                    getWidth(),
                    getHeight(),
                    KnobSettings.spectrumPreset(),
                    UiKit.accent(),
                    KnobSettings.spectrumIntensity(),
                    player.decorativePulse());
        }
        g.setColor(
                new Color(
                        UiKit.accent().getRed(),
                        UiKit.accent().getGreen(),
                        UiKit.accent().getBlue(),
                        80));
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 28, 28);
        g.dispose();
    }
}

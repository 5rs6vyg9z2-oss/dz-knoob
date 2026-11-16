package pessoal.spotify;

import java.awt.*;
import java.awt.geom.*;

import javax.swing.JComponent;

/** Arte do controlador, sem simular capa ou dados da música atual. */
final class SoundArtwork extends JComponent {
    SoundArtwork() {
        setPreferredSize(new Dimension(160, 170));
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int size = Math.min(getWidth(), getHeight());
        g.setPaint(
                new GradientPaint(0, 0, new Color(19, 62, 34), size, size, new Color(12, 16, 12)));
        g.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
        double x = getWidth() / 2.0, y = getHeight() / 2.0 - 5;
        g.setPaint(
                new RadialGradientPaint(
                        new Point2D.Double(x, y),
                        size * .46f,
                        new float[] {0, .48f, 1},
                        new Color[] {
                            new Color(31, 91, 49), new Color(12, 15, 13), new Color(28, 36, 30)
                        }));
        g.fill(new Ellipse2D.Double(x - size * .43, y - size * .43, size * .86, size * .86));
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i < 6; i++) {
            double radius = size * (.21 + i * .035);
            g.setColor(new Color(56, 78, 61, 135));
            g.draw(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
        }
        g.setColor(new Color(30, 215, 96));
        g.fill(new Ellipse2D.Double(x - 25, y - 25, 50, 50));
        g.setColor(new Color(5, 18, 9));
        g.setFont(new Font("Segoe UI", Font.BOLD, 31));
        g.drawString("S", (float) x - 9, (float) y + 11);
        g.setColor(new Color(30, 215, 96));
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 11; i++) {
            int h = 5 + (i * 7 % 19);
            int bx = 29 + i * 10;
            g.drawLine(bx, getHeight() - 17, bx, getHeight() - 17 - h);
        }
        g.dispose();
    }
}

package pessoal.spotify;

import java.awt.*;
import java.awt.geom.*;

import javax.swing.*;

final class VinylView extends JComponent {
    double angle;
    java.awt.image.BufferedImage artwork;

    VinylView() {
        setPreferredSize(new Dimension(170, 170));
        setMinimumSize(new Dimension(120, 120));
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double d = Math.min(getWidth(), getHeight()) * .82;
        g.setColor(new Color(0, 0, 0, 85));
        g.fillRoundRect(3, 7, getWidth() - 6, getHeight() - 12, 22, 22);
        g.setColor(new Color(110, 125, 120, 60));
        g.drawRoundRect(3, 7, getWidth() - 7, getHeight() - 13, 22, 22);
        g.translate(getWidth() / 2.0, getHeight() / 2.0);
        g.rotate(angle);
        g.setPaint(
                new RadialGradientPaint(
                        new Point2D.Double(0, 0),
                        (float) d / 2,
                        new float[] {0, .35f, 1},
                        new Color[] {
                            new Color(40, 40, 40), new Color(8, 8, 8), new Color(35, 35, 35)
                        }));
        g.fill(new Ellipse2D.Double(-d / 2, -d / 2, d, d));
        g.setStroke(new BasicStroke(.65f));
        for (double r = d * .26; r < d * .49; r += 3) {
            g.setColor(new Color(65, 65, 65, 130));
            g.draw(new Ellipse2D.Double(-r, -r, 2 * r, 2 * r));
        }
        g.setColor(new Color(255, 255, 255, 24));
        g.fill(new Arc2D.Double(-d / 2, -d / 2, d, d, 25, 32, Arc2D.PIE));
        g.fill(new Arc2D.Double(-d / 2, -d / 2, d, d, 205, 32, Arc2D.PIE));
        double label = d * .5;
        g.setColor(UiKit.accent());
        g.fill(new Ellipse2D.Double(-label / 2, -label / 2, label, label));
        if (artwork != null) {
            Shape clip = g.getClip();
            g.clip(new Ellipse2D.Double(-label / 2, -label / 2, label, label));
            g.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(
                    artwork,
                    (int) (-label / 2),
                    (int) (-label / 2),
                    (int) label,
                    (int) label,
                    null);
            g.setClip(clip);
        } else {
            g.setColor(Color.BLACK);
            g.setFont(new Font("Segoe UI", Font.BOLD, (int) (d * .18)));
            g.drawString("K", (float) (-d * .055), (float) (d * .06));
        }
        g.setColor(new Color(210, 210, 210));
        g.fillOval(-3, -3, 6, 6);
        g.rotate(-angle);
        double pivotX = d * .46, pivotY = -d * .42;
        g.setColor(new Color(0, 0, 0, 110));
        g.fill(new Ellipse2D.Double(pivotX - 12, pivotY - 10, 27, 27));
        g.setPaint(
                new GradientPaint(
                        (float) pivotX - 10,
                        (float) pivotY,
                        new Color(215, 222, 224),
                        (float) pivotX + 10,
                        (float) pivotY,
                        new Color(72, 82, 87)));
        g.fill(new Ellipse2D.Double(pivotX - 10, pivotY - 10, 20, 20));
        Path2D arm = new Path2D.Double();
        arm.moveTo(pivotX, pivotY);
        arm.lineTo(d * .43, d * .06);
        arm.lineTo(d * .23, d * .28);
        g.setColor(new Color(0, 0, 0, 130));
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.translate(2, 3);
        g.draw(arm);
        g.translate(-2, -3);
        g.setColor(new Color(180, 192, 198));
        g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(arm);
        g.setColor(new Color(245, 248, 250));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(arm);
        g.translate(d * .23, d * .28);
        g.rotate(.6);
        g.setColor(new Color(26, 29, 31));
        g.fillRoundRect(-5, -10, 13, 25, 4, 4);
        g.setColor(UiKit.accent());
        g.fillRect(-3, 6, 9, 4);
        g.dispose();
    }
}

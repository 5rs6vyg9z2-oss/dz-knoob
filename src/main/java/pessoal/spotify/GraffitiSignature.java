package pessoal.spotify;

import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.geom.*;

import javax.swing.JComponent;

/** Tag desenhada em vetor, com assinatura diagonal e traços de tinta. */
final class GraffitiSignature extends JComponent {
    private final java.util.function.Supplier<String> name;
    private final String subtitle;

    GraffitiSignature(String name, String subtitle) {
        this(() -> name, subtitle);
    }

    GraffitiSignature(java.util.function.Supplier<String> name, String subtitle) {
        this.name = name;
        this.subtitle = subtitle;
        setPreferredSize(new Dimension(230, 150));
        setOpaque(false);
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.translate(getWidth() / 2.0, getHeight() / 2.0);
        g.rotate(Math.toRadians(-16));
        Font font = new Font("Ink Free", Font.BOLD | Font.ITALIC, 70);
        GlyphVector glyphs = font.createGlyphVector(g.getFontRenderContext(), name.get());
        Shape raw = glyphs.getOutline();
        Rectangle2D bounds = raw.getBounds2D();
        double scale = Math.min(1.0, 177 / Math.max(1, bounds.getWidth()));
        AffineTransform position = new AffineTransform();
        position.translate(0, -15);
        position.scale(scale, scale);
        position.translate(-bounds.getCenterX(), -bounds.getCenterY());
        Shape text = position.createTransformedShape(raw);
        g.translate(3, 5);
        g.setColor(new Color(20, 83, 55));
        g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(text);
        g.translate(-3, -5);
        g.setColor(new Color(30, 215, 96));
        g.setStroke(new BasicStroke(3.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(text);
        g.setPaint(
                new GradientPaint(
                        0, -28, new Color(248, 255, 242), 0, 28, new Color(145, 245, 186)));
        g.fill(text);
        Font subFont = new Font("Ink Free", Font.BOLD | Font.ITALIC, 22);
        GlyphVector subGlyphs = subFont.createGlyphVector(g.getFontRenderContext(), subtitle);
        Shape subRaw = subGlyphs.getOutline();
        Rectangle2D subBounds = subRaw.getBounds2D();
        AffineTransform subPosition =
                AffineTransform.getTranslateInstance(-subBounds.getCenterX(), 33);
        Shape subText = subPosition.createTransformedShape(subRaw);
        g.setStroke(new BasicStroke(1.8f));
        g.setColor(new Color(18, 100, 61));
        g.draw(subText);
        g.setColor(new Color(185, 255, 208));
        g.fill(subText);
        Path2D underline = new Path2D.Double();
        underline.moveTo(-88, 46);
        underline.curveTo(-39, 35, 46, 48, 89, 32);
        underline.curveTo(104, 27, 96, 52, 66, 55);
        g.setColor(new Color(30, 215, 96));
        g.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(underline);
        g.setColor(new Color(153, 255, 198));
        g.setStroke(new BasicStroke(1.3f));
        g.draw(new Line2D.Double(-65, 54, 66, 50));
        g.setColor(new Color(30, 215, 96, 150));
        for (int i = 0; i < 9; i++) {
            double x = 65 + (i * 19 % 39), y = -42 + (i * 13 % 22);
            g.fill(new Ellipse2D.Double(x, y, i % 3 + 1.0, i % 3 + 1.0));
        }
        g.draw(new Line2D.Double(-89, -17, -103, -27));
        g.draw(new Line2D.Double(-93, -11, -111, -13));
        g.dispose();
    }
}

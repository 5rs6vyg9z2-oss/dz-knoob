package pessoal.spotify;

import java.awt.*;

/** Paletas locais: nenhum acesso ao áudio ou a serviços externos. */
final class SpectrumStyle {
    record Preset(String id, String name, int a, int b, int c) {
        Color[] colors() {
            return new Color[] {new Color(a), new Color(b), new Color(c)};
        }
    }

    static final Preset[] PRESETS = {
        new Preset("neon", "Neon original", 0xff236e, 0x4164ff, 0x19f082),
        new Preset("jade", "Jardim jade", 0x36da98, 0x168e79, 0xb5f5cf),
        new Preset("aurora", "Aurora", 0x55ebd5, 0x8367ef, 0xf59ac7),
        new Preset("ocean", "Oceano", 0x239bea, 0x615af5, 0x7be7e8),
        new Preset("sunset", "Pôr do sol", 0xff825c, 0xe44da0, 0xffd078),
        new Preset("violet", "Violeta", 0xa56bff, 0x6666ed, 0xe7a8fa),
        new Preset("fire", "Fogo", 0xff493d, 0xff9945, 0xffdc79),
        new Preset("ice", "Gelo", 0xbbefff, 0x6aace7, 0xf1f6ff),
        new Preset("theme", "Cores do painel", 0, 0, 0)
    };

    static Preset find(String id) {
        for (Preset p : PRESETS) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return PRESETS[0];
    }

    static Color[] colors(String id, Color accent) {
        return id.equals("theme")
                ? new Color[] {accent, accent.brighter(), Appearance.mix(accent, Color.WHITE, .55)}
                : find(id).colors();
    }

    static void paint(
            Graphics2D g,
            int width,
            int height,
            String id,
            Color accent,
            int intensity,
            double pulse) {
        if (width < 1 || height < 1) {
            return;
        }
        Color[] colors = colors(id, accent);
        double[] xs = {.18, .78, .48}, ys = {.55, .35, .85};
        for (int n = 0; n < 3; n++) {
            Color c = colors[n];
            float radius = (float) (Math.max(width, height) * (.48 + pulse * .6));
            int alpha = (int) (Math.min(.45, .14 + pulse * .35) * 255 * intensity / 100.0);
            g.setPaint(
                    new RadialGradientPaint(
                            new java.awt.geom.Point2D.Double(width * xs[n], height * ys[n]),
                            radius,
                            new float[] {0, .45f, 1},
                            new Color[] {
                                new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha),
                                new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha / 3),
                                new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)
                            }));
            g.fillRect(0, 0, width, height);
        }
    }
}

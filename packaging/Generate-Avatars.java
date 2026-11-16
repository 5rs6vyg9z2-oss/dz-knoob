import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;

import javax.imageio.ImageIO;

/** Recursos vetoriais locais: formas geométricas, sem serviço de geração externo. */
class GenerateAvatars {
    private static final String[] FILES = {
        "vinil-verde.png",
        "grafite-musical.png",
        "fone-grafite.png",
        "boombox-grafite.png",
        "microfone-grafite.png",
        "cassete-grafite.png",
        "vinil-raio.png",
        "caveira-fone.png",
        "spray-musical.png",
        "dj-cosmico.png"
    };
    private static final Color INK = new Color(13, 18, 17);
    private static final Color PAPER = new Color(239, 248, 243);

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]).toAbsolutePath().normalize();
        Files.createDirectories(output);
        for (int index = 0; index < FILES.length; index++) {
            BufferedImage image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color accent = Color.getHSBColor((.38f + index * .037f) % 1f, .65f, .9f);
            g.setPaint(
                    new GradientPaint(
                            0, 0, new Color(7, 15, 12), 256, 256, accent.darker().darker()));
            g.fillRect(0, 0, 256, 256);
            g.setColor(new Color(255, 255, 255, 14));
            for (int line = -256; line < 512; line += 24) {
                g.drawLine(line, 0, line + 256, 256);
            }
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 60));
            g.fillOval(24, 24, 208, 208);
            g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            draw(g, index, accent);
            g.dispose();
            ImageIO.write(image, "png", output.resolve(FILES[index]).toFile());
        }
        System.out.println("AVATARS_OK: dez ícones vetoriais exportados localmente.");
    }

    private static void vinyl(Graphics2D g, Color accent) {
        g.setColor(INK);
        g.fillOval(54, 54, 148, 148);
        g.setColor(new Color(72, 82, 77));
        for (int d = 132; d > 56; d -= 14) {
            g.drawOval(128 - d / 2, 128 - d / 2, d, d);
        }
        g.setColor(accent);
        g.fillOval(103, 103, 50, 50);
        g.setColor(PAPER);
        g.fillOval(123, 123, 10, 10);
    }

    private static void note(Graphics2D g, int x, int y, Color accent) {
        g.setColor(accent);
        g.fillOval(x - 22, y, 30, 22);
        g.fillRoundRect(x + 2, y - 60, 8, 72, 7, 7);
        g.fillRoundRect(x + 5, y - 60, 38, 12, 7, 7);
    }

    private static void headphones(Graphics2D g, Color accent) {
        g.setColor(accent);
        g.setStroke(new BasicStroke(13, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawArc(68, 58, 120, 135, 0, 180);
        g.fillRoundRect(58, 115, 28, 66, 16, 16);
        g.fillRoundRect(170, 115, 28, 66, 16, 16);
        g.setColor(PAPER);
        g.fillRoundRect(87, 126, 12, 43, 10, 10);
        g.fillRoundRect(157, 126, 12, 43, 10, 10);
    }

    private static void draw(Graphics2D g, int index, Color accent) {
        switch (index) {
            case 0 -> vinyl(g, accent);
            case 1 -> {
                note(g, 110, 155, accent);
                note(g, 165, 126, PAPER);
                g.setColor(accent);
                g.drawLine(66, 181, 178, 181);
            }
            case 2 -> headphones(g, accent);
            case 3 -> {
                g.setColor(PAPER);
                g.fillRoundRect(48, 88, 160, 108, 18, 18);
                g.setColor(INK);
                g.fillOval(62, 120, 56, 56);
                g.fillOval(138, 120, 56, 56);
                g.setColor(accent);
                g.fillOval(80, 138, 20, 20);
                g.fillOval(156, 138, 20, 20);
                g.fillRoundRect(104, 99, 49, 11, 6, 6);
                g.drawLine(76, 82, 165, 51);
            }
            case 4 -> {
                g.setColor(PAPER);
                g.fillRoundRect(102, 53, 52, 104, 27, 27);
                g.setColor(INK);
                for (int y = 69; y < 130; y += 13) {
                    g.drawLine(113, y, 143, y);
                }
                g.setColor(accent);
                g.drawArc(86, 104, 84, 68, 180, 180);
                g.drawLine(128, 174, 128, 199);
                g.drawLine(102, 201, 154, 201);
            }
            case 5 -> {
                g.setColor(PAPER);
                g.fillRoundRect(49, 78, 158, 108, 14, 14);
                g.setColor(accent);
                g.fillRoundRect(64, 93, 128, 51, 12, 12);
                g.setColor(INK);
                g.fillOval(77, 104, 30, 30);
                g.fillOval(149, 104, 30, 30);
                g.fillRoundRect(89, 154, 78, 19, 5, 5);
            }
            case 6 -> {
                vinyl(g, accent);
                g.setColor(PAPER);
                g.fillPolygon(
                        new int[] {143, 104, 126, 113, 164, 139},
                        new int[] {57, 132, 132, 199, 112, 112},
                        6);
            }
            case 7 -> {
                g.setColor(PAPER);
                g.fillOval(88, 83, 80, 88);
                g.fillRoundRect(102, 150, 52, 31, 9, 9);
                g.setColor(INK);
                g.fillOval(102, 117, 18, 22);
                g.fillOval(138, 117, 18, 22);
                g.drawLine(117, 158, 117, 176);
                g.drawLine(137, 158, 137, 176);
                headphones(g, accent);
            }
            case 8 -> {
                g.setColor(PAPER);
                g.fillRoundRect(83, 103, 69, 92, 13, 13);
                g.setColor(accent);
                g.fillRoundRect(98, 82, 39, 23, 8, 8);
                g.fillRoundRect(107, 68, 29, 12, 5, 5);
                g.setColor(INK);
                g.fillRoundRect(99, 127, 38, 42, 9, 9);
                g.setColor(accent);
                for (int i = 0; i < 4; i++) {
                    g.fillOval(143 + i * 12, 66 - i * 7, 7, 7);
                }
                note(g, 172, 151, accent);
            }
            case 9 -> {
                g.setColor(PAPER);
                g.fillOval(95, 67, 66, 74);
                g.setColor(INK);
                g.fillRoundRect(105, 94, 46, 18, 9, 9);
                g.setColor(accent);
                g.fillRoundRect(62, 150, 132, 42, 14, 14);
                g.setColor(INK);
                g.fillOval(77, 159, 25, 25);
                g.fillOval(153, 159, 25, 25);
                g.drawLine(119, 161, 119, 180);
                g.drawLine(136, 161, 136, 180);
            }
            default -> throw new IllegalArgumentException("Ícone desconhecido");
        }
    }
}

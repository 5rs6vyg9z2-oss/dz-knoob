package pessoal.spotify;

import java.awt.Color;

/** Combinações escuras com contraste previsível em todas as seções. */
final class ThemePalette {
    record Theme(String name, int background, int text, int accent) {
        Color[] colors() {
            return new Color[] {new Color(background), new Color(text), new Color(accent)};
        }
    }

    static final Theme[] THEMES = {
        new Theme("Jade", 0x101416, 0xf1f5f3, 0x55c995),
        new Theme("Oceano", 0x101722, 0xf1f5fb, 0x79b7ed),
        new Theme("Ametista", 0x17141e, 0xf4f1f8, 0xbba1e3),
        new Theme("Âmbar", 0x191612, 0xf8f3e9, 0xe4b96f),
        new Theme("Rosé", 0x1b1418, 0xf8f0f3, 0xde9fb5),
        new Theme("Grafite", 0x151719, 0xf2f4f5, 0xb8c9ce)
    };

    static Color standard(String role) {
        Theme theme = THEMES[0];
        return new Color(
                switch (role) {
                    case "background" -> theme.background();
                    case "text" -> theme.text();
                    default -> theme.accent();
                });
    }

    private static double luminance(Color color) {
        double[] values = {
            color.getRed() / 255.0, color.getGreen() / 255.0, color.getBlue() / 255.0
        };
        for (int i = 0; i < 3; i++) {
            values[i] =
                    values[i] <= .04045
                            ? values[i] / 12.92
                            : Math.pow((values[i] + .055) / 1.055, 2.4);
        }
        return values[0] * .2126 + values[1] * .7152 + values[2] * .0722;
    }

    static double contrast(Color a, Color b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }

    static Color onAccent(Color accent) {
        return contrast(Color.BLACK, accent) >= contrast(Color.WHITE, accent)
                ? Color.BLACK
                : Color.WHITE;
    }

    static void validate(Color background, Color text, Color accent) {
        if (contrast(background, text) < 4.5) {
            throw new IllegalArgumentException(
                    "Texto e fundo precisam de mais contraste. Escolha uma das combinações prontas.");
        }
        if (contrast(background, accent) < 3) {
            throw new IllegalArgumentException(
                    "O destaque precisa aparecer melhor sobre o fundo. Escolha um tom mais claro.");
        }
    }

    static void verify() {
        for (Theme theme : THEMES) {
            Color[] colors = theme.colors();
            validate(colors[0], colors[1], colors[2]);
            if (contrast(onAccent(colors[2]), colors[2]) < 4.5) {
                throw new AssertionError("Texto do botão ilegível");
            }
        }
        System.out.println("Temas: seis combinações com contraste de texto e botões verificado.");
    }
}

package pessoal.spotify;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicSliderUI;

/** Editor visual com rascunho local; só Salvar altera as preferências. */
final class AppearanceEditor extends JDialog {
    private static final Color BG = new Color(10, 10, 10),
            CARD = new Color(22, 22, 22),
            WHITE = new Color(248, 248, 248),
            MUTED = new Color(162, 162, 162),
            GREEN = new Color(30, 215, 96);
    private final Color[] colors = {
        KnobSettings.color("background", 0x0a0a0a),
        KnobSettings.color("text", 0xf8f8f8),
        KnobSettings.color("accent", 0x1ed760)
    };
    private final java.util.List<JButton> paletteButtons = new java.util.ArrayList<>();
    private final JButton[] swatches = new JButton[3];
    private final JSlider font = slider(KnobSettings.fontScale()),
            widgets = slider(KnobSettings.widgetScale());
    private final JLabel notice = label("As alterações só serão aplicadas ao salvar.", 12, MUTED);
    private final JTextField signatureName = new JTextField(KnobSettings.signatureName());
    private final JCheckBox rgb =
            new JCheckBox("Iluminação RGB decorativa (sem captura de áudio)", KnobSettings.rgb());
    private String spectrum = KnobSettings.spectrumPreset();
    private int intensity = KnobSettings.spectrumIntensity(), speed = KnobSettings.spectrumSpeed();
    private final JCheckBox motion =
            new JCheckBox("Animar a iluminação", KnobSettings.spectrumMotion());
    private final java.util.List<JButton> spectrumButtons = new java.util.ArrayList<>();
    private final JPanel preview =
            new JPanel() {
                protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(
                            RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(colors[0]);
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                    if (rgb.isSelected()) {
                        g.clip(
                                new java.awt.geom.RoundRectangle2D.Double(
                                        0, 0, getWidth(), getHeight(), 22, 22));
                        SpectrumStyle.paint(
                                g, getWidth(), getHeight(), spectrum, colors[2], intensity, .3);
                    }
                    int x = 24, y = 32;
                    g.setColor(colors[2]);
                    g.setFont(new Font("Segoe UI", Font.BOLD, 11));
                    g.drawString("PRÉVIA DO SEU PAINEL", x, y);
                    g.setColor(colors[1]);
                    g.setFont(
                            new Font(
                                    "Segoe UI",
                                    Font.BOLD,
                                    Math.round(25f * font.getValue() / 100)));
                    g.drawString("Sua música. Seu estilo.", x, y + 43);
                    g.setFont(
                            new Font(
                                    "Segoe UI",
                                    Font.PLAIN,
                                    Math.round(13f * font.getValue() / 100)));
                    g.setColor(Appearance.mix(colors[1], colors[0], .65));
                    g.drawString("Fontes e controles no tamanho que você prefere.", x, y + 73);
                    int height = 44 * widgets.getValue() / 100,
                            width = 190 * widgets.getValue() / 100;
                    g.setColor(colors[2]);
                    g.fillRoundRect(x, y + 99, width, height, 14, 14);
                    g.setColor(contrast(colors[2]));
                    g.setFont(
                            new Font(
                                    "Segoe UI",
                                    Font.BOLD,
                                    Math.round(13f * font.getValue() / 100)));
                    g.drawString("Pausar / retomar", x + 18, y + 99 + height / 2 + 5);
                    g.setColor(new Color(62, 62, 62));
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 22, 22);
                    g.dispose();
                }
            };

    AppearanceEditor(JFrame owner, Runnable apply) {
        super(owner, "Personalizar aparência", false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel root = new JPanel();
        root.setBackground(BG);
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBorder(new EmptyBorder(24, 28, 24, 28));
        JPanel header = clear();
        header.setLayout(new BorderLayout(12, 0));
        JPanel title = clear();
        title.setLayout(new BoxLayout(title, BoxLayout.Y_AXIS));
        title.add(label("SEUS AJUSTES / APARÊNCIA", 11, GREEN));
        title.add(Box.createVerticalStrut(10));
        title.add(label("Deixe com a sua cara.", 28, WHITE));
        title.add(Box.createVerticalStrut(8));
        title.add(label("Escolha suas cores e ajuste cada detalhe do painel.", 13, MUTED));
        header.add(title, BorderLayout.CENTER);
        GraffitiSignature signature =
                new GraffitiSignature(
                        () ->
                                signatureName.getText().isBlank()
                                        ? "DZ"
                                        : signatureName.getText().strip(),
                        "DZ KnooB");
        header.add(signature, BorderLayout.EAST);
        root.add(header);
        root.add(Box.createVerticalStrut(18));
        JPanel identity = card();
        identity.setLayout(new BorderLayout(0, 12));
        identity.add(label("01  /  SUA ASSINATURA E SEU VINIL", 12, GREEN), BorderLayout.NORTH);
        JPanel fields = clear();
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        fields.add(label("Nome no grafite • até 9 caracteres", 16, WHITE));
        fields.add(Box.createVerticalStrut(8));
        signatureName.setBackground(new Color(34, 34, 34));
        signatureName.setForeground(WHITE);
        signatureName.setCaretColor(GREEN);
        signatureName.setFont(new Font("Segoe UI", Font.BOLD, 20));
        signatureName.setBorder(new EmptyBorder(10, 12, 10, 12));
        signatureName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        signatureName.setAlignmentX(LEFT_ALIGNMENT);
        fields.add(signatureName);
        JLabel count = label("", 12, MUTED);
        fields.add(count);
        ((javax.swing.text.AbstractDocument) signatureName.getDocument())
                .setDocumentFilter(
                        new javax.swing.text.DocumentFilter() {
                            public void insertString(
                                    FilterBypass fb,
                                    int offset,
                                    String text,
                                    javax.swing.text.AttributeSet attrs)
                                    throws javax.swing.text.BadLocationException {
                                replace(fb, offset, 0, text, attrs);
                            }

                            public void replace(
                                    FilterBypass fb,
                                    int offset,
                                    int length,
                                    String text,
                                    javax.swing.text.AttributeSet attrs)
                                    throws javax.swing.text.BadLocationException {
                                String old =
                                        fb.getDocument().getText(0, fb.getDocument().getLength());
                                String next =
                                        old.substring(0, offset)
                                                + (text == null ? "" : text)
                                                + old.substring(offset + length);
                                if (next.codePointCount(0, next.length()) <= 9
                                        && next.codePoints().noneMatch(Character::isISOControl)) {
                                    super.replace(fb, offset, length, text, attrs);
                                }
                            }
                        });
        signatureName
                .getDocument()
                .addDocumentListener(
                        new javax.swing.event.DocumentListener() {
                            private void update() {
                                count.setText(
                                        signatureName
                                                        .getText()
                                                        .codePointCount(
                                                                0, signatureName.getText().length())
                                                + " / 9 caracteres");
                                signature.repaint();
                            }

                            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                                update();
                            }

                            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                                update();
                            }

                            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                                update();
                            }
                        });
        count.setText(
                signatureName.getText().codePointCount(0, signatureName.getText().length())
                        + " / 9 caracteres");
        fields.add(Box.createVerticalStrut(12));
        rgb.setOpaque(false);
        rgb.setForeground(WHITE);
        rgb.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        rgb.setAlignmentX(LEFT_ALIGNMENT);
        fields.add(rgb);
        fields.add(label("Efeito visual suave, sem analisar ou gravar o áudio.", 12, MUTED));
        identity.add(fields, BorderLayout.CENTER);
        root.add(identity);
        root.add(Box.createVerticalStrut(16));
        JPanel colorCard = card();
        colorCard.setLayout(new BorderLayout(0, 16));
        colorCard.add(label("02  /  SUA PALETA", 12, GREEN), BorderLayout.NORTH);
        JPanel choices = clear();
        choices.setLayout(new GridLayout(1, 3, 20, 0));
        String[] names = {"Fundo", "Texto", "Destaque"};
        String[] hints = {"A base do seu painel", "Títulos e informações", "Botões e detalhes"};
        JPanel combinations = clear();
        combinations.setLayout(new GridLayout(2, 3, 12, 10));
        for (ThemePalette.Theme theme : ThemePalette.THEMES) {
            JButton themeButton =
                    button(
                            theme.name(),
                            false,
                            () -> {
                                Color[] selected = theme.colors();
                                System.arraycopy(selected, 0, colors, 0, 3);
                                refreshPreview();
                                notice.setForeground(MUTED);
                                notice.setText(
                                        "Combinação "
                                                + theme.name()
                                                + " selecionada. Salve para aplicar.");
                            });
            themeButton.setIcon(
                    new Icon() {
                        public int getIconWidth() {
                            return 42;
                        }

                        public int getIconHeight() {
                            return 16;
                        }

                        public void paintIcon(Component c, Graphics graphics, int x, int y) {
                            Graphics2D g = (Graphics2D) graphics.create();
                            for (int n = 0; n < 3; n++) {
                                g.setColor(theme.colors()[n]);
                                g.fillRoundRect(x + n * 14, y + 2, 11, 12, 4, 4);
                            }
                            g.dispose();
                        }
                    });
            combinations.add(themeButton);
        }
        JPanel colorBody = clear();
        colorBody.setLayout(new BorderLayout(0, 20));
        colorBody.add(combinations, BorderLayout.NORTH);
        String[] colorNames = {"Jade", "Oceano", "Ametista", "Âmbar", "Rosé", "Grafite"};
        for (int i = 0; i < 3; i++) {
            int index = i;
            Color[] presets = new Color[ThemePalette.THEMES.length];
            for (int n = 0; n < presets.length; n++) {
                presets[n] = ThemePalette.THEMES[n].colors()[i];
            }
            JPanel group = clear();
            group.setLayout(new BoxLayout(group, BoxLayout.Y_AXIS));
            group.add(label(names[i], 16, WHITE));
            group.add(Box.createVerticalStrut(4));
            group.add(label(hints[i], 12, MUTED));
            group.add(Box.createVerticalStrut(12));
            JPanel selected = clear();
            selected.setLayout(new BorderLayout(10, 0));
            swatches[i] =
                    new JButton() {
                        protected void paintComponent(Graphics graphics) {
                            Graphics2D g = (Graphics2D) graphics.create();
                            g.setRenderingHint(
                                    RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                            g.setColor(colors[index]);
                            g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
                            g.setColor(new Color(90, 90, 90));
                            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
                            g.dispose();
                        }
                    };
            swatches[i].setPreferredSize(new Dimension(38, 38));
            swatches[i].setBorder(null);
            swatches[i].setFocusable(false);
            swatches[i].setToolTipText("Cor selecionada para " + names[i].toLowerCase());
            selected.add(swatches[i], BorderLayout.WEST);
            selected.add(label("Cor selecionada", 12, MUTED), BorderLayout.CENTER);
            group.add(selected);
            group.add(Box.createVerticalStrut(12));
            JPanel palette = clear();
            palette.setLayout(new GridLayout(2, 3, 10, 10));
            for (int j = 0; j < presets.length; j++) {
                Color choice = presets[j];
                JButton tile =
                        new JButton() {
                            protected void paintComponent(Graphics graphics) {
                                Graphics2D g = (Graphics2D) graphics.create();
                                g.setRenderingHint(
                                        RenderingHints.KEY_ANTIALIASING,
                                        RenderingHints.VALUE_ANTIALIAS_ON);
                                int width = getWidth() - 6, height = getHeight() - 6;
                                g.setColor(choice);
                                g.fillRoundRect(3, 3, width, height, 12, 12);
                                g.setColor(
                                        colors[index].equals(choice)
                                                ? WHITE
                                                : new Color(80, 80, 80));
                                g.setStroke(
                                        new BasicStroke(colors[index].equals(choice) ? 2.5f : 1f));
                                g.drawRoundRect(3, 3, width, height, 12, 12);
                                if (colors[index].equals(choice)) {
                                    g.setColor(contrast(choice));
                                    g.setStroke(
                                            new BasicStroke(
                                                    2.5f,
                                                    BasicStroke.CAP_ROUND,
                                                    BasicStroke.JOIN_ROUND));
                                    int x = getWidth() / 2, y = getHeight() / 2;
                                    g.drawLine(x - 6, y, x - 2, y + 4);
                                    g.drawLine(x - 2, y + 4, x + 6, y - 5);
                                }
                                if (hasFocus()) {
                                    g.setColor(GREEN);
                                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                                }
                                g.dispose();
                            }
                        };
                tile.setPreferredSize(new Dimension(42, 36));
                tile.setBorder(null);
                tile.setContentAreaFilled(false);
                tile.setToolTipText(colorNames[j]);
                tile.getAccessibleContext().setAccessibleName(names[i] + ": " + colorNames[j]);
                tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                tile.addActionListener(
                        e -> {
                            colors[index] = choice;
                            refreshPreview();
                        });
                paletteButtons.add(tile);
                palette.add(tile);
            }
            group.add(palette);
            choices.add(group);
        }
        colorBody.add(choices, BorderLayout.CENTER);
        colorCard.add(colorBody, BorderLayout.CENTER);
        root.add(colorCard);
        root.add(Box.createVerticalStrut(16));
        JPanel lighting = card();
        lighting.setLayout(new BorderLayout(0, 16));
        lighting.add(label("03  /  ESTÚDIO RGB", 12, GREEN), BorderLayout.NORTH);
        JPanel lightBody = clear();
        lightBody.setLayout(new BoxLayout(lightBody, BoxLayout.Y_AXIS));
        lightBody.add(label("Combinações para o widget da música", 20, WHITE));
        lightBody.add(Box.createVerticalStrut(6));
        lightBody.add(
                label(
                        "Escolha uma paleta. O efeito é decorativo e não acompanha graves ou agudos.",
                        12,
                        MUTED));
        lightBody.add(Box.createVerticalStrut(16));
        JPanel presets = clear();
        presets.setLayout(new GridLayout(0, 3, 12, 12));
        for (SpectrumStyle.Preset preset : SpectrumStyle.PRESETS) {
            JButton tile =
                    button(
                            preset.name(),
                            false,
                            () -> {
                                spectrum = preset.id();
                                refreshPreview();
                                notice.setText(
                                        "RGB "
                                                + preset.name()
                                                + " selecionado. Salve para aplicar.");
                            });
            tile.setIcon(
                    new Icon() {
                        public int getIconWidth() {
                            return 42;
                        }

                        public int getIconHeight() {
                            return 18;
                        }

                        public void paintIcon(Component c, Graphics graphics, int x, int y) {
                            Color[] shades = SpectrumStyle.colors(preset.id(), colors[2]);
                            for (int n = 0; n < 3; n++) {
                                graphics.setColor(shades[n]);
                                graphics.fillOval(x + n * 14, y + 3, 12, 12);
                            }
                        }
                    });
            tile.putClientProperty("spectrumId", preset.id());
            spectrumButtons.add(tile);
            presets.add(tile);
        }
        lightBody.add(presets);
        lightBody.add(Box.createVerticalStrut(18));
        lightBody.add(label("Intensidade da luz", 15, WHITE));
        lightBody.add(Box.createVerticalStrut(8));
        lightBody.add(
                lightOptions(
                        new String[] {"Discreta", "Equilibrada", "Vibrante"},
                        new int[] {30, 70, 100},
                        intensity,
                        value -> intensity = value));
        lightBody.add(Box.createVerticalStrut(16));
        lightBody.add(label("Velocidade da animação", 15, WHITE));
        lightBody.add(Box.createVerticalStrut(8));
        lightBody.add(
                lightOptions(
                        new String[] {"Calma", "Normal", "Dinâmica"},
                        new int[] {50, 100, 150},
                        speed,
                        value -> speed = value));
        lightBody.add(Box.createVerticalStrut(12));
        motion.setOpaque(false);
        motion.setForeground(WHITE);
        motion.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        motion.addActionListener(e -> refreshPreview());
        rgb.addActionListener(e -> refreshPreview());
        lightBody.add(motion);
        lightBody.add(
                label(
                        "Desative a animação para manter a luz fixa durante a reprodução.",
                        12,
                        MUTED));
        lighting.add(lightBody, BorderLayout.CENTER);
        root.add(lighting);
        root.add(Box.createVerticalStrut(16));
        JPanel sizeCard = card();
        sizeCard.setLayout(new BorderLayout(0, 16));
        sizeCard.add(label("04  /  CONFORTO DE LEITURA", 12, GREEN), BorderLayout.NORTH);
        JPanel scales = clear();
        scales.setLayout(new GridLayout(1, 2, 26, 0));
        scales.add(scaleControl("Tamanho da fonte", "Leitura confortável em cada tela", font));
        scales.add(scaleControl("Tamanho dos controles", "Espaço dos botões e seletores", widgets));
        sizeCard.add(scales, BorderLayout.CENTER);
        root.add(sizeCard);
        root.add(Box.createVerticalStrut(16));
        preview.setOpaque(false);
        preview.setPreferredSize(new Dimension(780, 220));
        preview.setMinimumSize(new Dimension(0, 220));
        root.add(preview);
        root.add(Box.createVerticalStrut(16));
        JPanel footer = clear();
        footer.setLayout(new BorderLayout(12, 12));
        footer.add(notice, BorderLayout.NORTH);
        JPanel actions = clear();
        actions.setLayout(new GridLayout(1, 3, 12, 0));
        actions.add(
                button(
                        "Restaurar padrão",
                        false,
                        () -> {
                            colors[0] = ThemePalette.standard("background");
                            colors[1] = ThemePalette.standard("text");
                            colors[2] = ThemePalette.standard("accent");
                            font.setValue(100);
                            widgets.setValue(100);
                            signatureName.setText("DZ");
                            rgb.setSelected(true);
                            spectrum = "neon";
                            intensity = 70;
                            speed = 100;
                            motion.setSelected(true);
                            refreshPreview();
                            notice.setText(
                                    "Padrão restaurado na prévia. Clique em Salvar para aplicar.");
                        }));
        actions.add(button("Cancelar", false, this::dispose));
        actions.add(
                button(
                        "Salvar alterações",
                        true,
                        () -> {
                            try {
                                KnobSettings.appearance(
                                        colors[0],
                                        colors[1],
                                        colors[2],
                                        font.getValue(),
                                        widgets.getValue(),
                                        signatureName.getText(),
                                        rgb.isSelected(),
                                        spectrum,
                                        intensity,
                                        speed,
                                        motion.isSelected());
                                apply.run();
                                dispose();
                            } catch (Exception ex) {
                                notice.setForeground(new Color(255, 163, 133));
                                notice.setText("Não foi possível salvar: " + ex.getMessage());
                            }
                        }));
        footer.add(actions, BorderLayout.CENTER);
        footer.setBorder(new EmptyBorder(12, 28, 20, 28));
        JScrollPane scroll = new JScrollPane(root);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(BG);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        scroll.getVerticalScrollBar()
                .setUI(
                        new javax.swing.plaf.basic.BasicScrollBarUI() {
                            protected void configureScrollBarColors() {
                                thumbColor = new Color(57, 84, 70);
                                trackColor = BG;
                            }

                            protected JButton createDecreaseButton(int orientation) {
                                JButton b = new JButton();
                                b.setPreferredSize(new Dimension(0, 0));
                                return b;
                            }

                            protected JButton createIncreaseButton(int orientation) {
                                JButton b = new JButton();
                                b.setPreferredSize(new Dimension(0, 0));
                                return b;
                            }
                        });
        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(BG);
        shell.add(scroll, BorderLayout.CENTER);
        shell.add(footer, BorderLayout.SOUTH);
        setContentPane(shell);
        Rectangle screen =
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1000, screen.width - 32), Math.min(900, screen.height - 40));
        setMinimumSize(new Dimension(760, 560));
        DialogStyle.install(this, "Personalizar aparência", true);
        setLocationRelativeTo(owner);
        refreshPreview();
    }

    private JPanel scaleControl(String name, String description, JSlider slider) {
        JPanel group = clear();
        group.setLayout(new BorderLayout(0, 9));
        JPanel heading = clear();
        heading.setLayout(new BorderLayout());
        heading.add(label(name, 16, WHITE), BorderLayout.WEST);
        JLabel value = label(slider.getValue() + "%", 16, GREEN);
        heading.add(value, BorderLayout.EAST);
        group.add(heading, BorderLayout.NORTH);
        group.add(slider, BorderLayout.CENTER);
        group.add(label(description, 12, MUTED), BorderLayout.SOUTH);
        slider.addChangeListener(
                e -> {
                    value.setText(slider.getValue() + "%");
                    refreshPreview();
                });
        return group;
    }

    private JPanel lightOptions(
            String[] names, int[] values, int selected, java.util.function.IntConsumer action) {
        JPanel row = clear();
        row.setLayout(new GridLayout(1, 3, 12, 0));
        for (int n = 0; n < names.length; n++) {
            int value = values[n];
            JButton tile =
                    button(
                            names[n],
                            false,
                            () -> {
                                action.accept(value);
                                refreshPreview();
                            });
            tile.putClientProperty("lightValue", value);
            tile.putClientProperty("lightKind", values[0] == 30 ? "intensity" : "speed");
            spectrumButtons.add(tile);
            row.add(tile);
        }
        return row;
    }

    private void refreshPreview() {
        for (JButton swatch : swatches) {
            if (swatch != null) {
                swatch.repaint();
            }
        }
        for (JButton tile : paletteButtons) {
            tile.repaint();
        }
        for (JButton tile : spectrumButtons) {
            Object id = tile.getClientProperty("spectrumId"),
                    value = tile.getClientProperty("lightValue");
            boolean selected =
                    id != null
                            ? id.equals(spectrum)
                            : value.equals(
                                    "intensity".equals(tile.getClientProperty("lightKind"))
                                            ? intensity
                                            : speed);
            tile.setForeground(selected ? GREEN : WHITE);
            tile.putClientProperty("chosen", selected);
            tile.repaint();
        }
        preview.repaint();
    }

    private static Color contrast(Color color) {
        return ThemePalette.onAccent(color);
    }

    private static JLabel label(String text, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(new Font("Segoe UI", size >= 16 ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    private static JPanel clear() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        return panel;
    }

    private static JPanel card() {
        JPanel panel =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setPaint(
                                new GradientPaint(
                                        0,
                                        0,
                                        new Color(29, 29, 29),
                                        getWidth(),
                                        getHeight(),
                                        CARD));
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
                        g.setColor(new Color(44, 49, 45));
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
                        g.dispose();
                    }
                };
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(18, 20, 18, 20));
        return panel;
    }

    private static JButton button(String text, boolean primary, Runnable action) {
        JButton button =
                new JButton(text) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color fill = primary ? GREEN : new Color(33, 33, 33);
                        if (getModel().isRollover()) {
                            fill = fill.brighter();
                        }
                        g.setColor(fill);
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                        if (Boolean.TRUE.equals(getClientProperty("chosen"))) {
                            g.setColor(GREEN);
                            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
                        }
                        g.dispose();
                        super.paintComponent(graphics);
                    }
                };
        button.setFont(new Font("Segoe UI", Font.BOLD, 13));
        button.setForeground(primary ? Color.BLACK : WHITE);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(14, 16, 14, 16));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(e -> action.run());
        return button;
    }

    private static JSlider slider(int value) {
        JSlider slider = new JSlider(80, 130, value);
        slider.setOpaque(false);
        slider.setMajorTickSpacing(10);
        slider.setMinorTickSpacing(5);
        slider.setSnapToTicks(true);
        slider.setPreferredSize(new Dimension(250, 36));
        slider.setUI(
                new BasicSliderUI(slider) {
                    public void paintTrack(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int y = trackRect.y + trackRect.height / 2;
                        g.setColor(new Color(55, 55, 55));
                        g.fillRoundRect(trackRect.x, y - 3, trackRect.width, 6, 6, 6);
                        g.setColor(GREEN);
                        g.fillRoundRect(
                                trackRect.x,
                                y - 3,
                                xPositionForValue(slider.getValue()) - trackRect.x,
                                6,
                                6,
                                6);
                        g.dispose();
                    }

                    public void paintThumb(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(WHITE);
                        g.fillOval(thumbRect.x, thumbRect.y + 3, 16, 16);
                        g.dispose();
                    }

                    protected Dimension getThumbSize() {
                        return new Dimension(16, 22);
                    }
                });
        return slider;
    }

    static void preview() throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    AppearanceEditor editor = new AppearanceEditor(null, () -> {});
                    try {
                        editor.addNotify();
                        editor.validate();
                        BufferedImage image =
                                new BufferedImage(
                                        editor.getContentPane().getWidth(),
                                        editor.getContentPane().getHeight(),
                                        BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = image.createGraphics();
                        editor.getContentPane().printAll(g);
                        g.dispose();
                        ImageIO.write(image, "png", Path.of("ui-preview-appearance.png").toFile());
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    } finally {
                        editor.dispose();
                    }
                });
    }
}

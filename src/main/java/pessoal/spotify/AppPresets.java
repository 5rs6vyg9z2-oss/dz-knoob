package pessoal.spotify;

import java.awt.*;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.*;

/** Nomes fixos para associação; nenhum programa é executado por este painel. */
final class AppPresets extends JPanel {
    record Preset(String name, String executable, String hint, Color color) {}

    static final List<Preset> ALL =
            List.of(
                    new Preset(
                            "Spotify",
                            "spotify.exe",
                            "Música e reprodução",
                            new Color(30, 215, 96)),
                    new Preset("VLC", "vlc.exe", "Player de música", new Color(240, 154, 57)),
                    new Preset(
                            "Discord", "discord.exe", "Áudio do Discord", new Color(134, 142, 245)),
                    new Preset(
                            "Apple Music",
                            "AppleMusic.exe",
                            "Player de música",
                            new Color(240, 95, 110)),
                    new Preset(
                            "Amazon Music",
                            "Amazon Music.exe",
                            "Player de música",
                            new Color(67, 192, 207)),
                    new Preset("TIDAL", "TIDAL.exe", "Player de música", new Color(180, 180, 180)),
                    new Preset("Deezer", "Deezer.exe", "Player de música", new Color(190, 95, 225)),
                    new Preset(
                            "Windows Media Player",
                            "wmplayer.exe",
                            "Player de música",
                            new Color(235, 184, 72)));
    private final java.util.Map<Preset, JToggleButton> buttons = new java.util.LinkedHashMap<>();

    AppPresets(Consumer<Preset> chosen) {
        setOpaque(false);
        setLayout(new GridLayout(0, 3, 10, 10));
        for (Preset preset : ALL) {
            JToggleButton button =
                    new JToggleButton(preset.name()) {
                        protected void paintComponent(Graphics graphics) {
                            Graphics2D g = (Graphics2D) graphics.create();
                            g.setRenderingHint(
                                    RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                            g.setRenderingHint(
                                    RenderingHints.KEY_TEXT_ANTIALIASING,
                                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                            Color bg = UiKit.bg(), text = UiKit.text();
                            g.setColor(
                                    Appearance.mix(
                                            isSelected() ? UiKit.accent() : text,
                                            bg,
                                            isSelected()
                                                    ? .13
                                                    : getModel().isRollover() ? .10 : .05));
                            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                            g.setColor(
                                    isSelected() ? UiKit.accent() : Appearance.mix(text, bg, .16));
                            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 18, 18);
                            if (hasFocus()) {
                                g.setColor(UiKit.accent());
                                g.drawRoundRect(4, 4, getWidth() - 9, getHeight() - 9, 14, 14);
                            }
                            g.setColor(Appearance.mix(preset.color(), bg, .2));
                            g.fillRoundRect(13, 15, 32, 32, 10, 10);
                            g.setColor(preset.color());
                            g.setFont(new Font("Segoe UI", Font.BOLD, 16));
                            String initial = preset.name().substring(0, 1);
                            g.drawString(
                                    initial, 29 - g.getFontMetrics().stringWidth(initial) / 2, 37);
                            g.setColor(text);
                            g.setFont(new Font("Segoe UI", Font.BOLD, 13));
                            String name = preset.name();
                            while (name.length() > 1
                                    && g.getFontMetrics().stringWidth(name) > getWidth() - 65) {
                                name = name.substring(0, name.length() - 1);
                            }
                            g.drawString(name.equals(preset.name()) ? name : name + "…", 55, 29);
                            g.setFont(new Font("Segoe UI", Font.PLAIN, 10));
                            g.setColor(Appearance.mix(text, bg, .62));
                            g.drawString(preset.executable(), 55, 46);
                            g.dispose();
                        }
                    };
            button.setContentAreaFilled(false);
            button.setBorderPainted(false);
            button.setFocusPainted(false);
            button.setOpaque(false);
            button.setPreferredSize(new Dimension(190, 66));
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.setToolTipText(preset.hint());
            button.getAccessibleContext().setAccessibleName("Associar " + preset.name());
            button.addActionListener(
                    e -> {
                        chosen.accept(preset);
                        select(preset.executable());
                    });
            buttons.put(preset, button);
            add(button);
        }
    }

    void select(String executable) {
        for (var entry : buttons.entrySet()) {
            entry.getValue().setSelected(entry.getKey().executable().equalsIgnoreCase(executable));
        }
        repaint();
    }
}

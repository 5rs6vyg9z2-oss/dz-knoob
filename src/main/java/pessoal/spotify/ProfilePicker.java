package pessoal.spotify;

import java.awt.*;
import java.util.LinkedHashMap;
import java.util.function.Consumer;

import javax.swing.*;

/** Seleção visual compartilhada pelo painel e pelo editor de perfis. */
final class ProfilePicker extends JPanel {
    private final java.util.Map<String, JToggleButton> buttons = new LinkedHashMap<>();

    ProfilePicker(boolean compact, Consumer<String> changed) {
        setOpaque(false);
        setLayout(new GridLayout(1, 3, compact ? 8 : 12, 0));
        ButtonGroup group = new ButtonGroup();
        for (int index = 0; index < ControlProfiles.NAMES.size(); index++) {
            String name = ControlProfiles.NAMES.get(index);
            int icon = index;
            JToggleButton button =
                    new JToggleButton(name) {
                        protected void paintComponent(Graphics graphics) {
                            Graphics2D g = (Graphics2D) graphics.create();
                            g.setRenderingHint(
                                    RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                            g.setRenderingHint(
                                    RenderingHints.KEY_TEXT_ANTIALIASING,
                                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                            boolean selected = isSelected();
                            Color accent = UiKit.accent(), text = UiKit.text(), bg = UiKit.bg();
                            g.setColor(
                                    Appearance.mix(
                                            selected ? accent : text,
                                            bg,
                                            selected ? .15 : getModel().isRollover() ? .11 : .055));
                            g.fillRoundRect(
                                    0,
                                    0,
                                    getWidth() - 1,
                                    getHeight() - 1,
                                    compact ? 16 : 20,
                                    compact ? 16 : 20);
                            g.setColor(
                                    Appearance.mix(
                                            selected ? accent : text, bg, selected ? .75 : .17));
                            g.setStroke(new BasicStroke(selected ? 1.5f : 1f));
                            g.drawRoundRect(
                                    1,
                                    1,
                                    getWidth() - 3,
                                    getHeight() - 3,
                                    compact ? 16 : 20,
                                    compact ? 16 : 20);
                            if (hasFocus()) {
                                g.setColor(accent);
                                g.drawRoundRect(4, 4, getWidth() - 9, getHeight() - 9, 14, 14);
                            }
                            int iconY = compact ? (getHeight() - 20) / 2 : 17;
                            g.setColor(selected ? accent : Appearance.mix(text, bg, .7));
                            drawIcon(g, icon, compact ? 12 : 16, iconY);
                            g.setColor(text);
                            g.setFont(new Font("Segoe UI", Font.BOLD, compact ? 12 : 15));
                            g.drawString(
                                    name,
                                    compact ? 40 : 48,
                                    compact
                                            ? (getHeight() + g.getFontMetrics().getAscent()) / 2 - 2
                                            : 33);
                            if (!compact) {
                                g.setFont(new Font("Segoe UI", Font.PLAIN, 12));
                                g.setColor(Appearance.mix(text, bg, .63));
                                g.drawString(
                                        new String[] {
                                                    "Som e reprodução",
                                                    "Seu espaço de jogo",
                                                    "Foco e produtividade"
                                                }
                                                [icon],
                                        16,
                                        62);
                            }
                            if (selected && !compact) {
                                g.setColor(accent);
                                g.fillOval(getWidth() - 28, 19, 12, 12);
                                g.setColor(bg);
                                g.setStroke(new BasicStroke(1.4f));
                                g.drawLine(getWidth() - 25, 25, getWidth() - 23, 27);
                                g.drawLine(getWidth() - 23, 27, getWidth() - 19, 23);
                            }
                            g.dispose();
                        }
                    };
            button.setContentAreaFilled(false);
            button.setBorderPainted(false);
            button.setFocusPainted(false);
            button.setOpaque(false);
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.setPreferredSize(new Dimension(compact ? 114 : 210, compact ? 44 : 82));
            button.setMinimumSize(new Dimension(compact ? 100 : 160, compact ? 44 : 82));
            button.setToolTipText(compact ? "Ativar perfil " + name : "Editar perfil " + name);
            button.getAccessibleContext()
                    .setAccessibleName((compact ? "Ativar perfil " : "Editar perfil ") + name);
            button.addActionListener(
                    e -> {
                        changed.accept(name);
                        repaint();
                    });
            group.add(button);
            buttons.put(name, button);
            add(button);
        }
        select(ControlProfiles.active());
    }

    void select(String name) {
        JToggleButton button = buttons.get(name);
        if (button != null) {
            button.setSelected(true);
            repaint();
        }
    }

    private static void drawIcon(Graphics2D g, int kind, int x, int y) {
        Graphics2D icon = (Graphics2D) g.create();
        icon.translate(x, y);
        icon.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (kind == 0) {
            icon.drawLine(8, 3, 8, 15);
            icon.drawLine(8, 3, 17, 1);
            icon.drawLine(17, 1, 17, 13);
            icon.fillOval(2, 13, 7, 5);
            icon.fillOval(11, 11, 7, 5);
        } else if (kind == 1) {
            icon.drawRoundRect(0, 5, 21, 13, 8, 8);
            icon.drawLine(5, 9, 5, 14);
            icon.drawLine(3, 12, 8, 12);
            icon.fillOval(13, 10, 3, 3);
            icon.fillOval(17, 13, 3, 3);
        } else {
            icon.drawRoundRect(1, 5, 20, 14, 4, 4);
            icon.drawRoundRect(7, 1, 8, 5, 3, 3);
            icon.drawLine(1, 11, 21, 11);
            icon.drawLine(10, 10, 12, 10);
            icon.drawLine(11, 10, 11, 13);
        }
        icon.dispose();
    }
}

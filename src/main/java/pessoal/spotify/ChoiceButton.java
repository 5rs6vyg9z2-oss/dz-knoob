package pessoal.spotify;

import java.awt.*;

import javax.swing.*;

/** Seleção por clique ou teclado, com destaque persistente na paleta atual. */
final class ChoiceButton extends JToggleButton {
    ChoiceButton(String title, String help, Runnable action) {
        super(title);
        setOpaque(false);
        setContentAreaFilled(false);
        setFocusPainted(false);
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setFont(new Font("Segoe UI", Font.BOLD, 12));
        setToolTipText(help);
        getAccessibleContext().setAccessibleDescription(help);
        addActionListener(e -> action.run());
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Color accent = UiKit.accent(), bg = UiKit.bg();
        g.setColor(
                Appearance.mix(
                        isSelected() ? accent : UiKit.text(),
                        bg,
                        isSelected() ? .22 : getModel().isRollover() ? .12 : .06));
        g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 18, 18);
        g.setColor(
                Appearance.mix(
                        isSelected() || hasFocus() ? accent : UiKit.text(),
                        bg,
                        isSelected() || hasFocus() ? .8 : .15));
        g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 18, 18);
        g.dispose();
        setForeground(isEnabled() ? UiKit.text() : UiKit.MUTED);
        super.paintComponent(graphics);
    }
}

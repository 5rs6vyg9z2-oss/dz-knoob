package pessoal.spotify;

import java.awt.*;

import javax.swing.*;

final class ProfileNotice {
    private static JWindow window;
    private static Timer dismiss;

    static void show(String name) {
        if (window != null) {
            window.dispose();
        }
        if (dismiss != null) {
            dismiss.stop();
        }
        window = new JWindow();
        window.setFocusableWindowState(false);
        window.setAlwaysOnTop(true);
        JPanel panel = UiKit.card();
        panel.setLayout(new BorderLayout(0, 8));
        panel.add(
                UiKit.label("MODO " + name.toUpperCase(java.util.Locale.ROOT), 18, UiKit.GREEN),
                BorderLayout.NORTH);
        WrappingLabel text =
                new WrappingLabel(
                        name.equals("Jogos")
                                ? "Jogos selecionado. Continue segurando para avançar na sequência."
                                : name.equals("Trabalho")
                                        ? "Trabalho selecionado. Não perturbe automático; nova pressão retorna por Jogos até Música."
                                        : "Música selecionada. Não perturbe desativado ao sair de Trabalho.",
                        13,
                        UiKit.WHITE);
        text.wrapWidth(330);
        panel.add(text);
        JPanel background = new JPanel(new BorderLayout());
        background.setBackground(UiKit.bg());
        background.add(panel);
        window.setContentPane(background);
        window.setSize(390, 140);
        Rectangle bounds =
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        window.setLocation(bounds.x + bounds.width - window.getWidth() - 18, bounds.y + 18);
        try {
            window.setShape(new java.awt.geom.RoundRectangle2D.Double(0, 0, 390, 140, 24, 24));
        } catch (UnsupportedOperationException ignored) {
        }
        window.setVisible(true);
        JWindow current = window;
        dismiss = new Timer(3500, e -> current.dispose());
        dismiss.setRepeats(false);
        dismiss.start();
    }
}

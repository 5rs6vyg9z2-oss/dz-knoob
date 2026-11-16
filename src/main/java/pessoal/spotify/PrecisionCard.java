package pessoal.spotify;

import java.awt.*;

import javax.swing.*;

/** Apenas opções clicáveis; os valores salvos anteriores continuam preservados. */
final class PrecisionCard extends JPanel {
    PrecisionCard(String heading, boolean volume, JSpinner model) {
        setOpaque(false);
        setLayout(new BorderLayout());
        JPanel card = UiKit.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        add(card);
        JPanel title = UiKit.clear();
        title.setLayout(new BorderLayout());
        title.add(UiKit.label(heading, 12, UiKit.WHITE), BorderLayout.WEST);
        JLabel amount = UiKit.label("", 25, UiKit.GREEN);
        title.add(amount, BorderLayout.EAST);
        card.add(title);
        card.add(Box.createVerticalStrut(16));
        JPanel presets = UiKit.clear();
        presets.setLayout(new GridLayout(1, volume ? 4 : 3, 6, 0));
        int[] values = volume ? new int[] {1, 2, 5, 10} : new int[] {200, 350, 500};
        String[] labels =
                volume
                        ? new String[] {"1%", "2%", "5%", "10%"}
                        : new String[] {"200 ms", "350 ms", "500 ms"};
        ButtonGroup group = new ButtonGroup();
        ChoiceButton[] buttons = new ChoiceButton[values.length];
        for (int i = 0; i < values.length; i++) {
            int value = values[i];
            ChoiceButton button =
                    new ChoiceButton(
                            labels[i],
                            value + (volume ? "% por giro" : " ms entre toques"),
                            () -> model.setValue(value));
            button.setBorder(BorderFactory.createEmptyBorder(12, 4, 12, 4));
            group.add(button);
            buttons[i] = button;
            presets.add(button);
        }
        card.add(presets);
        card.add(Box.createVerticalStrut(12));
        WrappingLabel help =
                new WrappingLabel(
                        volume
                                ? "Escolha quanto o volume muda por giro. Vale para Música e áudio de aplicativo."
                                : "200 ms: rápido · 350 ms: normal · 500 ms: tolerante. Reconhece dois ou três toques; não atrasa o giro.",
                        12,
                        UiKit.MUTED);
        help.wrapWidth(270);
        card.add(help);
        for (Component component : card.getComponents()) {
            if (component instanceof JComponent child) {
                child.setAlignmentX(LEFT_ALIGNMENT);
            }
        }
        Runnable refresh =
                () -> {
                    int value = (Integer) model.getValue();
                    group.clearSelection();
                    for (int i = 0; i < buttons.length; i++) {
                        buttons[i].setSelected(values[i] == value);
                        buttons[i].setEnabled(model.isEnabled());
                    }
                    amount.setText(value + (volume ? "%" : " ms"));
                    amount.setForeground(model.isEnabled() ? UiKit.GREEN : UiKit.MUTED);
                };
        model.addChangeListener(e -> refresh.run());
        model.addPropertyChangeListener("enabled", e -> refresh.run());
        refresh.run();
        addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        help.wrapWidth(Math.max(180, getWidth() - 42));
                    }
                });
    }
}

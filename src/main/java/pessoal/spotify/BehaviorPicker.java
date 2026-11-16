package pessoal.spotify;

import java.awt.*;

import javax.swing.*;

final class BehaviorPicker extends JPanel {
    BehaviorPicker(JComboBox<ControlProfiles.Behavior> model) {
        setOpaque(false);
        setLayout(new GridLayout(2, 2, 10, 10));
        var values = ControlProfiles.Behavior.values();
        String[] labels = {
            "Música e reprodução", "Páginas e abas", "Zoom e abas", "Áudio do aplicativo"
        };
        ButtonGroup group = new ButtonGroup();
        ChoiceButton[] buttons = new ChoiceButton[values.length];
        for (int i = 0; i < values.length; i++) {
            var value = values[i];
            ChoiceButton button =
                    new ChoiceButton(
                            labels[i], value.toString(), () -> model.setSelectedItem(value));
            button.setPreferredSize(new Dimension(220, 54));
            buttons[i] = button;
            group.add(button);
            add(button);
        }
        Runnable sync =
                () -> {
                    for (int i = 0; i < buttons.length; i++) {
                        buttons[i].setSelected(model.getSelectedItem() == values[i]);
                    }
                };
        model.addActionListener(e -> sync.run());
        sync.run();
    }
}

package pessoal.spotify;

import java.awt.*;
import java.awt.event.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class BindingPanel extends JPanel {
    private final KeyboardHook hook;
    private final JFrame owner;
    private final JLabel[] assigned = new JLabel[3];
    private final JLabel notice =
            UiKit.label(
                    "Teclas e botões escolhidos funcionam também com o painel fechado.",
                    12,
                    UiKit.MUTED);

    BindingPanel(JFrame owner, KeyboardHook hook) {
        this.owner = owner;
        this.hook = hook;
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        add(UiKit.label("TECLADO E MOUSE", 12, UiKit.GREEN));
        add(Box.createVerticalStrut(8));
        add(UiKit.label("Escolha seus botões.", 24, UiKit.WHITE));
        add(Box.createVerticalStrut(8));
        add(
                UiKit.label(
                        "Configure apenas a reprodução ou substitua as três funções do botão giratório.",
                        13,
                        UiKit.MUTED));
        add(Box.createVerticalStrut(18));
        String[] titles = {"Aumentar volume", "Diminuir volume", "Reprodução com múltiplos toques"};
        String[] descriptions = {
            "Cada toque aumenta o volume do player selecionado.",
            "Cada toque diminui o volume do player selecionado.",
            "1: pausa, abre e retoma  •  2: próxima  •  3: anterior"
        };
        for (int i = 0; i < 3; i++) {
            int index = i;
            JPanel row = UiKit.card();
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.setLayout(new BorderLayout(16, 8));
            JPanel description = UiKit.clear();
            description.setLayout(new BoxLayout(description, BoxLayout.Y_AXIS));
            description.add(UiKit.label(titles[i], 16, UiKit.WHITE));
            description.add(Box.createVerticalStrut(7));
            description.add(UiKit.label(descriptions[i], 12, UiKit.MUTED));
            row.add(description, BorderLayout.CENTER);
            JPanel controls = UiKit.clear();
            controls.setLayout(new BorderLayout(10, 0));
            assigned[i] = UiKit.label("", 14, UiKit.GREEN);
            assigned[i].setHorizontalAlignment(SwingConstants.CENTER);
            assigned[i].setPreferredSize(new Dimension(180, 40));
            controls.add(assigned[i], BorderLayout.CENTER);
            JButton configure = UiKit.button("Configurar", false, () -> capture(index));
            configure.setEnabled(hook != null);
            controls.add(configure, BorderLayout.EAST);
            row.add(controls, BorderLayout.EAST);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 110));
            add(row);
            add(Box.createVerticalStrut(12));
        }
        JPanel bottom = UiKit.clear();
        bottom.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottom.setMaximumSize(new Dimension(Integer.MAX_VALUE, 55));
        bottom.setLayout(new BorderLayout(10, 10));
        bottom.add(notice, BorderLayout.CENTER);
        JButton reset =
                UiKit.button("Restaurar botão giratório", false, () -> save(KeyBindings.DEFAULT));
        reset.setEnabled(hook != null);
        bottom.add(reset, BorderLayout.EAST);
        add(bottom);
        refresh();
    }

    private void refresh() {
        KeyBindings keys = hook == null ? KnobSettings.bindings() : hook.bindings();
        for (int i = 0; i < 3; i++) {
            assigned[i].setText(KeyBindings.name(keys.key(i)));
        }
    }

    void refreshAssignments() {
        refresh();
    }

    private void save(KeyBindings keys) {
        try {
            KnobSettings.bindings(keys);
            hook.bindings(keys);
            refresh();
            notice.setForeground(UiKit.GREEN);
            notice.setText("Botões salvos. Já pode usar seu novo controle.");
        } catch (Exception ex) {
            notice.setForeground(new Color(255, 163, 133));
            notice.setText(ex.getMessage());
        }
    }

    private void capture(int index) {
        if (hook == null) {
            return;
        }
        JDialog dialog = new JDialog(owner, "Configurar botão", true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel content = new JPanel(new BorderLayout(12, 18));
        content.setBackground(UiKit.bg());
        content.setBorder(new EmptyBorder(28, 28, 28, 28));
        JLabel title = UiKit.label("Pressione e solte a tecla ou botão do mouse", 20, UiKit.WHITE);
        content.add(title, BorderLayout.NORTH);
        String function =
                index == 0
                        ? "Aumentar volume"
                        : index == 1 ? "Diminuir volume" : "Reprodução com múltiplos toques";
        JLabel hint =
                UiKit.label(
                        "<html>Função: <b>"
                                + function
                                + "</b><br><br>Use uma tecla, botão central ou lateral do mouse.<br>Cliques esquerdo/direito e rolagem continuam normais. Esc cancela.</html>",
                        14,
                        UiKit.GREEN);
        content.add(hint, BorderLayout.CENTER);
        content.add(UiKit.button("Cancelar", false, dialog::dispose), BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.setSize(550, 260);
        dialog.setLocationRelativeTo(owner);
        Timer timeout =
                new Timer(
                        20000,
                        e -> {
                            notice.setText(
                                    "Nenhuma tecla escolhida. Clique em Configurar para tentar novamente.");
                            dialog.dispose();
                        });
        timeout.setRepeats(false);
        dialog.addWindowListener(
                new WindowAdapter() {
                    public void windowClosed(WindowEvent e) {
                        timeout.stop();
                        hook.cancelCapture();
                    }
                });
        hook.capture(
                key ->
                        SwingUtilities.invokeLater(
                                () -> {
                                    timeout.stop();
                                    dialog.dispose();
                                    if (key < 0) {
                                        return;
                                    }
                                    try {
                                        save(hook.bindings().replace(index, key));
                                    } catch (IllegalArgumentException ex) {
                                        notice.setForeground(new Color(255, 163, 133));
                                        notice.setText(ex.getMessage());
                                    }
                                }));
        timeout.start();
        dialog.setVisible(true);
    }
}

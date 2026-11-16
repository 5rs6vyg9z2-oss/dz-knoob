package pessoal.spotify;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;

import javax.swing.*;

/** Informações de atualização; a instalação fica sob responsabilidade da Store. */
final class UpdatePanel {
    private UpdatePanel() {}

    static void open(JFrame owner) {
        JDialog dialog = new JDialog(owner, "Atualizações", false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel body = UiKit.card();
        body.setLayout(new BorderLayout(0, 20));
        body.add(
                UiKit.label("DZ KnooB • versão " + AppUpdater.current(), 23, UiKit.WHITE),
                BorderLayout.NORTH);
        WrappingLabel explanation =
                new WrappingLabel(
                        "Instale e atualize o DZ KnooB pela Microsoft Store. Na Biblioteca da Store, procure atualizações. Suas configurações continuam neste computador. Se esta cópia foi instalada por um instalador antigo, abra a página do produto e instale a edição da Store.",
                        14,
                        UiKit.MUTED);
        explanation.wrapWidth(530);
        body.add(explanation, BorderLayout.CENTER);
        JPanel actions = UiKit.clear();
        actions.setLayout(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.add(UiKit.button("Privacidade", false, () -> openPrivacy(dialog)));
        actions.add(UiKit.button("Fechar", false, dialog::dispose));
        actions.add(
                UiKit.button(
                        "Abrir Microsoft Store",
                        true,
                        () -> {
                            try {
                                AppUpdater.openStore();
                            } catch (Exception failure) {
                                explanation.setText(failure.getMessage());
                            }
                        }));
        body.add(actions, BorderLayout.SOUTH);
        dialog.setContentPane(body);
        dialog.setSize(650, 330);
        dialog.setMinimumSize(new Dimension(520, 300));
        DialogStyle.install(dialog, "Atualizações pela Microsoft Store", true);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static void openPrivacy(java.awt.Window owner) {
        String policy;
        try (var input = UpdatePanel.class.getResourceAsStream("/privacy-policy.txt")) {
            if (input == null) {
                throw new java.io.IOException("Política indisponível.");
            }
            policy = new String(input.readNBytes(16384), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException failure) {
            policy =
                    "Entre em contato com dzd2711@outlook.com para consultar a política de privacidade.";
        }
        JDialog dialog = new JDialog(owner, "Privacidade", java.awt.Dialog.ModalityType.MODELESS);
        JTextArea text = new JTextArea(policy);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setBackground(UiKit.bg());
        text.setForeground(UiKit.WHITE);
        text.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 14));
        text.setBorder(javax.swing.BorderFactory.createEmptyBorder(20, 24, 20, 24));
        text.setCaretPosition(0);
        dialog.setContentPane(new JScrollPane(text));
        dialog.setSize(720, 560);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        DialogStyle.install(dialog, "Política de privacidade", true);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static void notifyIfAvailable(JFrame owner) {
        // A Store verifica atualizações sem consultas externas do aplicativo.
    }
}

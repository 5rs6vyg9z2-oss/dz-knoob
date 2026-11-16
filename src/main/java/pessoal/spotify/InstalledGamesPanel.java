package pessoal.spotify;

import java.awt.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

import javax.swing.*;

final class InstalledGamesPanel extends JPanel {
    private final JComboBox<InstalledGames.Game> games = new JComboBox<>();
    private final JComboBox<String> executables = new JComboBox<>();
    private final WrappingLabel notice =
            new WrappingLabel(
                    "Detecte os jogos instalados para escolher o áudio que o giro controla.",
                    12,
                    UiKit.MUTED);
    private boolean loading;

    InstalledGamesPanel(Consumer<String> chosen) {
        setOpaque(false);
        setLayout(new BorderLayout(0, 8));
        add(UiKit.label("JOGOS INSTALADOS NESTE PC", 11, UiKit.GREEN), BorderLayout.NORTH);
        JPanel controls = UiKit.clear();
        controls.setLayout(new GridLayout(0, 1, 8, 8));
        games.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        games.setBackground(UiKit.bg());
        games.setForeground(UiKit.WHITE);
        games.setPreferredSize(new Dimension(400, 38));
        games.getAccessibleContext().setAccessibleName("Jogo instalado");
        games.setRenderer(
                new DefaultListCellRenderer() {
                    public Component getListCellRendererComponent(
                            JList<?> list, Object item, int i, boolean selected, boolean focus) {
                        JLabel result =
                                (JLabel)
                                        super.getListCellRendererComponent(
                                                list, item, i, selected, focus);
                        result.putClientProperty("html.disable", Boolean.TRUE);
                        return result;
                    }
                });
        executables.setBackground(UiKit.bg());
        executables.setForeground(UiKit.WHITE);
        executables.getAccessibleContext().setAccessibleName("Executável do jogo que produz áudio");
        games.addActionListener(
                e -> {
                    executables.removeAllItems();
                    InstalledGames.Game game = (InstalledGames.Game) games.getSelectedItem();
                    if (game != null) {
                        for (String exe : game.executables()) {
                            executables.addItem(exe);
                        }
                    }
                });
        games.setMaximumRowCount(12);
        controls.add(field("Jogo instalado · abra a lista para ver todos", games));
        controls.add(field("Executável do jogo selecionado", executables));
        JPanel actions = UiKit.clear();
        actions.setLayout(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(UiKit.button("Detectar jogos", false, () -> load()));
        actions.add(
                UiKit.button(
                        "Escolher este jogo",
                        true,
                        () -> {
                            String exe = (String) executables.getSelectedItem();
                            if (exe == null) {
                                notice.setText("Detecte e selecione um jogo primeiro.");
                                return;
                            }
                            chosen.accept(exe);
                            notice.setText(
                                    "Jogo escolhido. Abra-o para que sua sessão de áudio fique disponível.");
                        }));
        controls.add(actions);
        add(controls, BorderLayout.CENTER);
        notice.wrapWidth(640);
        add(notice, BorderLayout.SOUTH);
        for (var game : InstalledGames.cached()) {
            games.addItem(game);
        }
        if (games.getItemCount() > 0) {
            notice.setText(
                    games.getItemCount()
                            + " jogos encontrados. Abra a primeira lista para escolher o jogo; a segunda mostra somente os executáveis dele.");
        }
    }

    private JPanel field(String title, JComponent input) {
        JPanel panel = UiKit.clear();
        panel.setLayout(new BorderLayout(0, 6));
        panel.add(UiKit.label(title, 12, UiKit.MUTED), BorderLayout.NORTH);
        panel.add(input, BorderLayout.CENTER);
        return panel;
    }

    public void addNotify() {
        super.addNotify();
        if (games.getItemCount() == 0) {
            load();
        }
    }

    private void load() {
        if (loading) {
            return;
        }
        loading = true;
        notice.setText("Lendo os jogos do Steam, Epic Games e Minecraft…");
        CompletableFuture.supplyAsync(InstalledGames::refresh)
                .whenComplete(
                        (found, error) ->
                                SwingUtilities.invokeLater(
                                        () -> {
                                            loading = false;
                                            if (error != null) {
                                                notice.setText(
                                                        "Não foi possível detectar. Você pode escolher o .exe manualmente no perfil.");
                                                return;
                                            }
                                            games.removeAllItems();
                                            for (var game : found) {
                                                games.addItem(game);
                                            }
                                            notice.setText(
                                                    found.isEmpty()
                                                            ? "Nenhum jogo detectado nesses instaladores. Use Buscar no computador para outro jogo."
                                                            : found.size()
                                                                    + " jogos encontrados. Abra a primeira lista para escolher o jogo; a segunda mostra somente os executáveis dele.");
                                        }));
    }
}

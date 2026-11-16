package pessoal.spotify;

import java.awt.*;
import java.time.format.DateTimeFormatter;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;

final class RequestMetricsPanel {
    static void open(ControlPanel owner, RequestMetrics metrics) {
        JDialog dialog = new JDialog(owner, "Requisições do Spotify", false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel body = UiKit.card();
        body.setLayout(new BorderLayout(0, 16));
        JPanel top = UiKit.clear();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel average = UiKit.label("", 23, UiKit.GREEN), today = UiKit.label("", 14, UiKit.WHITE);
        top.add(average);
        top.add(Box.createVerticalStrut(12));
        top.add(today);
        top.add(Box.createVerticalStrut(10));
        WrappingLabel help =
                new WrappingLabel(
                        "A média conta somente pedidos automáticos da Web API nos dias monitorados já encerrados. Cliques, giros, playlists e consultas feitas por ações do usuário ficam separados. Hoje é parcial. Dias com o programa fechado não são estimados. Histórico local de até 30 dias.",
                        12,
                        UiKit.MUTED);
        help.wrapWidth(650);
        top.add(help);
        body.add(top, BorderLayout.NORTH);
        DefaultTableModel rows =
                new DefaultTableModel(
                        new String[] {
                            "Dia", "Automáticos", "Usuário · excluídos", "Bloqueios automáticos"
                        },
                        0) {
                    public boolean isCellEditable(int row, int col) {
                        return false;
                    }
                };
        JTable table = new JTable(rows);
        table.setRowHeight(32);
        table.setBackground(UiKit.bg());
        table.setForeground(UiKit.WHITE);
        table.setGridColor(Appearance.mix(UiKit.WHITE, UiKit.bg(), .12));
        table.getTableHeader().setBackground(UiKit.bg());
        table.getTableHeader().setForeground(UiKit.GREEN);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setSelectionBackground(Appearance.mix(UiKit.GREEN, UiKit.bg(), .18));
        DefaultTableModel blockedRows =
                new DefaultTableModel(
                        new String[] {
                            "Horário",
                            "Origem",
                            "Motivo",
                            "Espera (s)",
                            "Auto no pedido",
                            "Usuário no pedido"
                        },
                        0) {
                    public boolean isCellEditable(int r, int c) {
                        return false;
                    }
                };
        JTable blockedTable = new JTable(blockedRows);
        blockedTable.setRowHeight(32);
        blockedTable.setBackground(UiKit.bg());
        blockedTable.setForeground(UiKit.WHITE);
        blockedTable.getTableHeader().setBackground(UiKit.bg());
        blockedTable.getTableHeader().setForeground(UiKit.GREEN);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Por dia", new JScrollPane(table));
        tabs.addTab("Bloqueios detalhados", new JScrollPane(blockedTable));
        body.add(tabs, BorderLayout.CENTER);
        JLabel note = UiKit.label("", 12, UiKit.MUTED);
        body.add(note, BorderLayout.SOUTH);
        Runnable refresh =
                () -> {
                    var summary = metrics.summary();
                    var current = summary.days().get(0);
                    average.setText(
                            summary.completedDays() == 0
                                    ? "Média diária: aguardando o primeiro dia encerrar"
                                    : String.format(
                                            java.util.Locale.forLanguageTag("pt-BR"),
                                            "Média diária automática: %.1f pedidos · %d dias",
                                            summary.dailyAverage(),
                                            summary.completedDays()));
                    today.setText(
                            "Hoje: "
                                    + current.automatic()
                                    + " automáticos · "
                                    + current.user()
                                    + " do usuário, fora da média");
                    rows.setRowCount(0);
                    for (var day : summary.days()) {
                        rows.addRow(
                                new Object[] {
                                    day.date().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                                            + (day.date().equals(summary.today())
                                                    ? " · parcial"
                                                    : ""),
                                    day.automatic(),
                                    day.user(),
                                    day.automaticLimited()
                                });
                    }
                    blockedRows.setRowCount(0);
                    var blocks = metrics.blocks();
                    for (int i = blocks.size() - 1; i >= 0; i--) {
                        var b = blocks.get(i);
                        blockedRows.addRow(
                                new Object[] {
                                    b.at().atZone(java.time.ZoneId.systemDefault())
                                            .format(DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")),
                                    b.automatic() ? "Automático" : "Usuário",
                                    b.reason(),
                                    b.retrySeconds(),
                                    b.automaticCount(),
                                    b.userCount()
                                });
                    }
                    note.setText(
                            summary.error().isEmpty()
                                    ? "Somente tentativas de rede contam. Cache e pedidos suspensos por limite não contam. Até 256 bloqueios em 30 dias. UNKNOWN: motivo não informado. Contagem no início do pedido."
                                    : summary.error());
                };
        refresh.run();
        Timer timer = new Timer(10000, e -> refresh.run());
        timer.start();
        dialog.addWindowListener(
                new java.awt.event.WindowAdapter() {
                    public void windowClosed(java.awt.event.WindowEvent e) {
                        timer.stop();
                    }
                });
        dialog.setContentPane(body);
        dialog.setSize(790, 560);
        DialogStyle.install(dialog, "Requisições do Spotify", true);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }
}

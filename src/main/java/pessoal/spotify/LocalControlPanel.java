package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Configuração sem código, sem credenciais e sem comandos executáveis. */
final class LocalControlPanel extends JPanel implements Scrollable {
    private final JComboBox<LocalControl.Window> target = new JComboBox<>();
    private final JComboBox<LocalControl.Shortcut>[] actions;
    private final WrappingLabel notice =
            new WrappingLabel(
                    "Pronto. Os controles padrão usam a mídia ativa e o volume geral do Windows.",
                    13,
                    UiKit.MUTED);

    @SuppressWarnings("unchecked")
    LocalControlPanel() {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(22, 22, 22, 22));
        add(UiKit.label("CONTROLE LOCAL • GRATUITO", 12, UiKit.GREEN));
        add(Box.createVerticalStrut(14));
        add(UiKit.label("O computador nas suas mãos.", 26, UiKit.WHITE));
        add(Box.createVerticalStrut(12));
        WrappingLabel help =
                new WrappingLabel(
                        "1. Abra o programa que deseja controlar. 2. Atualize a lista e escolha sua janela. 3. Escolha a ação de cada gesto e salve. Para mudar as teclas do teclado, abra Seus ajustes. Não exige Spotify, login ou internet.",
                        14,
                        UiKit.MUTED);
        help.wrapWidth(620);
        add(help);
        add(Box.createVerticalStrut(18));
        JPanel row = UiKit.clear();
        row.setLayout(new BorderLayout(12, 0));
        row.add(target, BorderLayout.CENTER);
        row.add(UiKit.button("Atualizar lista", false, this::refreshWindows), BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        add(row);
        add(Box.createVerticalStrut(18));
        target.addActionListener(
                e -> LocalControl.INSTANCE.target((LocalControl.Window) target.getSelectedItem()));
        target.setRenderer(
                (list, value, index, selected, focus) -> {
                    JLabel text = new JLabel();
                    text.putClientProperty("html.disable", Boolean.TRUE);
                    text.setText(value == null ? "Mídia ativa / volume do Windows" : value.title());
                    text.setOpaque(true);
                    text.setBackground(
                            selected ? list.getSelectionBackground() : list.getBackground());
                    text.setForeground(
                            selected ? list.getSelectionForeground() : list.getForeground());
                    text.setBorder(new EmptyBorder(8, 8, 8, 8));
                    return text;
                });
        actions = new JComboBox[5];
        String[] labels = {
            "Girar para aumentar", "Girar para diminuir", "1 toque", "2 toques", "3 toques"
        };
        LocalControl.Shortcut[] mapping = LocalControl.INSTANCE.mapping();
        JPanel grid = UiKit.clear();
        grid.setLayout(new GridLayout(5, 2, 12, 12));
        for (int i = 0; i < 5; i++) {
            grid.add(UiKit.label(labels[i], 14, UiKit.WHITE));
            actions[i] = new JComboBox<>(LocalControl.Shortcut.values());
            actions[i].setSelectedItem(mapping[i]);
            grid.add(actions[i]);
        }
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 250));
        add(grid);
        add(Box.createVerticalStrut(18));
        JPanel presets = UiKit.clear();
        presets.setLayout(new GridLayout(1, 3, 10, 0));
        presets.add(
                UiKit.button(
                        "Mídia / Windows",
                        false,
                        () ->
                                preset(
                                        LocalControl.Shortcut.VOLUME_UP,
                                        LocalControl.Shortcut.VOLUME_DOWN,
                                        LocalControl.Shortcut.PLAY,
                                        LocalControl.Shortcut.NEXT,
                                        LocalControl.Shortcut.PREVIOUS)));
        presets.add(
                UiKit.button(
                        "Zoom / abas",
                        false,
                        () ->
                                preset(
                                        LocalControl.Shortcut.ZOOM_IN,
                                        LocalControl.Shortcut.ZOOM_OUT,
                                        LocalControl.Shortcut.SPACE,
                                        LocalControl.Shortcut.TAB_NEXT,
                                        LocalControl.Shortcut.TAB_PREVIOUS)));
        presets.add(
                UiKit.button(
                        "Spotify no PC",
                        false,
                        () ->
                                preset(
                                        LocalControl.Shortcut.SPOTIFY_UP,
                                        LocalControl.Shortcut.SPOTIFY_DOWN,
                                        LocalControl.Shortcut.SPACE,
                                        LocalControl.Shortcut.NEXT,
                                        LocalControl.Shortcut.PREVIOUS)));
        presets.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        add(presets);
        add(Box.createVerticalStrut(16));
        notice.wrapWidth(620);
        add(notice);
        add(Box.createVerticalStrut(16));
        add(UiKit.button("Salvar controles", true, this::save));
        add(Box.createVerticalStrut(16));
        WrappingLabel limits =
                new WrappingLabel(
                        "Atenção: ações “Volume do Windows” alteram o volume geral. Ações “Mídia” vão para a sessão de mídia ativa do Windows, que pode ser outro player. Os demais atalhos trazem a janela escolhida para frente. Cada programa decide quais atalhos aceita; controles locais não removem anúncios nem restrições de contas gratuitas. Não controla celulares. A janela precisa estar aberta e deve ser escolhida novamente após fechar o programa.",
                        13,
                        UiKit.MUTED);
        limits.wrapWidth(620);
        add(limits);
        for (Component child : getComponents()) {
            if (child instanceof JComponent component) {
                component.setAlignmentX(LEFT_ALIGNMENT);
            }
        }
        addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent event) {
                        int width = Math.max(220, getWidth() - 44);
                        help.wrapWidth(width);
                        notice.wrapWidth(width);
                        limits.wrapWidth(width);
                    }
                });
        refreshWindows();
    }

    private void preset(LocalControl.Shortcut... values) {
        for (int i = 0; i < 5; i++) {
            actions[i].setSelectedItem(values[i]);
        }
        notice.setText(
                "Modelo selecionado. Escolha a janela quando necessário e clique em Salvar controles.");
    }

    private void save() {
        try {
            LocalControl.Shortcut[] chosen = new LocalControl.Shortcut[5];
            for (int i = 0; i < 5; i++) {
                chosen[i] = (LocalControl.Shortcut) actions[i].getSelectedItem();
            }
            LocalControl.INSTANCE.save(chosen);
            notice.setText("Controles salvos. Gire ou toque para usar as ações escolhidas.");
        } catch (Exception ex) {
            notice.setText("<html>" + UiKit.escape(ex.getMessage()) + "</html>");
        }
    }

    private void refreshWindows() {
        LocalControl.Window selected = LocalControl.INSTANCE.target();
        target.removeAllItems();
        target.addItem(null);
        for (LocalControl.Window window : LocalControl.windows()) {
            target.addItem(window);
        }
        if (selected != null) {
            for (int i = 1; i < target.getItemCount(); i++) {
                if (target.getItemAt(i).pid() == selected.pid()
                        && target.getItemAt(i).handle().equals(selected.handle())) {
                    target.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(780, 680);
    }

    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 24;
    }

    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(24, visible.height - 48);
    }

    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    void verifyUntrustedWindow() {
        LocalControl.Window window =
                new LocalControl.Window(
                        null, 0, "<html><img src='http://127.0.0.1:9/hostile-window'>");
        JLabel rendered =
                (JLabel)
                        target.getRenderer()
                                .getListCellRendererComponent(
                                        new JList<>(), window, 0, false, false);
        if (rendered.getClientProperty("html") != null
                || !Boolean.TRUE.equals(rendered.getClientProperty("html.disable"))) {
            throw new AssertionError("Título de janela interpretado como HTML");
        }
    }
}

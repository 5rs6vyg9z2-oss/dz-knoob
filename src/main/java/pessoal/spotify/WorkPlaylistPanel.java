package pessoal.spotify;

import java.awt.*;
import java.util.concurrent.ExecutorService;

import javax.swing.*;

/** Preferência explícita: salvar não inicia música nem ativa o perfil. */
final class WorkPlaylistPanel extends JPanel {
    private final ControlPanel owner;
    private final SpotifyApi api;
    private final ExecutorService worker;
    private final JLabel name = UiKit.label("", 20, UiKit.WHITE);
    private final WrappingLabel detail = new WrappingLabel("", 12, UiKit.MUTED);

    WorkPlaylistPanel(ControlPanel owner, SpotifyApi api, ExecutorService worker) {
        this.owner = owner;
        this.api = api;
        this.worker = worker;
        setOpaque(false);
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        JPanel title = UiKit.clear();
        title.setLayout(new BoxLayout(title, BoxLayout.Y_AXIS));
        title.add(UiKit.label("SUA TRILHA DE TRABALHO", 10, UiKit.GREEN));
        title.add(Box.createVerticalStrut(8));
        name.putClientProperty("html.disable", true);
        title.add(name);
        title.add(Box.createVerticalStrut(8));
        detail.wrapWidth(580);
        title.add(detail);
        add(title);
        JPanel buttons = UiKit.clear();
        buttons.setLayout(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(UiKit.button("Escolher playlist padrão", true, this::choose));
        add(buttons, BorderLayout.SOUTH);
        refresh();
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Appearance.mix(UiKit.accent(), UiKit.bg(), .085));
        g.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
        g.setColor(Appearance.mix(UiKit.accent(), UiKit.bg(), .25));
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
        g.dispose();
    }

    private void refresh() {
        name.setText(KnobSettings.workPlaylistName());
        detail.setText(
                KnobSettings.workPlaylist().isBlank()
                        ? "Escolha a playlist que combina com sua rotina. Salve uma playlist do Spotify para ela iniciar automaticamente ao entrar em Trabalho."
                        : "Ao entrar em Trabalho, esta playlist começa no Spotify selecionado e o Não perturbe é ativado. Você pode trocar sua escolha quando quiser.");
        revalidate();
        repaint();
    }

    void choose() {
        owner.open();
        long ticket = AppAccess.ticket();
        JDialog dialog = new JDialog(owner, "Playlist de Trabalho", false);
        JPanel body = UiKit.card();
        body.setLayout(new BorderLayout(0, 16));
        JPanel heading = UiKit.clear();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(UiKit.label("Sua rotina, sua playlist.", 25, UiKit.WHITE));
        WrappingLabel help =
                new WrappingLabel(
                        "Selecione um cartão ou cole o link da playlist do Spotify. Salvar define sua trilha padrão; a música só começa quando você entrar em Trabalho.",
                        13,
                        UiKit.MUTED);
        help.wrapWidth(800);
        heading.add(Box.createVerticalStrut(10));
        heading.add(help);
        body.add(heading, BorderLayout.NORTH);
        JTextField link = PlaylistUi.link(KnobSettings.workPlaylist());
        PlaylistLibrary library =
                new PlaylistLibrary(
                        api,
                        worker,
                        () ->
                                dialog.isDisplayable()
                                        && AppAccess.active()
                                        && ticket == AppAccess.ticket(),
                        link::setText,
                        () -> {
                            dialog.dispose();
                            owner.reauthorizeSpotify();
                        });
        body.add(library);
        JPanel bottom = UiKit.clear();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.add(
                UiKit.label(
                        "LINK DA PLAYLIST · OPCIONAL AO SELECIONAR UM CARTÃO", 10, UiKit.MUTED));
        bottom.add(Box.createVerticalStrut(8));
        bottom.add(link);
        WrappingLabel status =
                new WrappingLabel(
                        "Escolha atual: " + KnobSettings.workPlaylistName(), 12, UiKit.MUTED);
        status.wrapWidth(800);
        bottom.add(Box.createVerticalStrut(10));
        bottom.add(status);
        JPanel actions = UiKit.clear();
        actions.setLayout(new FlowLayout(FlowLayout.RIGHT));
        actions.add(UiKit.button("Cancelar", false, dialog::dispose));
        actions.add(
                UiKit.button(
                        "Usar no Trabalho",
                        true,
                        () -> {
                            try {
                                AppAccess.require(ticket);
                                String uri = SpotifyApi.playlistUri(link.getText());
                                var selected = library.selection();
                                String title =
                                        selected != null && selected.uri().equals(uri)
                                                ? selected.name()
                                                : "Minha playlist de trabalho";
                                KnobSettings.workPlaylist(title, uri);
                                refresh();
                                dialog.dispose();
                                owner.message("Playlist padrão de Trabalho salva: " + title, false);
                            } catch (Exception ex) {
                                status.setText(ex.getMessage());
                            }
                        }));
        bottom.add(actions);
        body.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(body);
        dialog.setSize(940, 750);
        dialog.setMinimumSize(new Dimension(700, 560));
        PlaylistUi.finish(dialog, "Playlist padrão de Trabalho");
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        if (api.connected() && !ControlMode.local()) {
            library.load(0);
        } else {
            status.setText(
                    "Conecte o Spotify Premium para carregar a biblioteca e iniciar automaticamente. Você também pode guardar um link para usar depois.");
        }
    }
}

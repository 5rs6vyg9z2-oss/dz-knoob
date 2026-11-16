package pessoal.spotify;

import java.awt.*;
import java.util.List;
import java.util.concurrent.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Players/fontes de áudio, login nos sites oficiais e capacidades reais. */
final class PlayersPanel extends JPanel implements Scrollable {
    private final JPanel players = UiKit.clear();
    private final WrappingLabel
            notice =
                    new WrappingLabel(
                            "Abra um player de música, Discord ou jogo e atualize a lista. Outros programas ficam fora da seleção.",
                            13,
                            UiKit.MUTED),
            selected = new WrappingLabel("Nenhum player selecionado", 16, UiKit.WHITE);
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "local-players");
                        t.setDaemon(true);
                        return t;
                    });

    interface ModeWriter {
        void save(boolean local, String account, long ticket) throws Exception;
    }

    private final ModeWriter modeWriter;
    private final Main.Action localPreset;
    private final SpotifyApi api;
    private final Runnable changed;
    private int generation;
    private boolean loading;
    private java.util.function.Consumer<String> quickFeedback;

    PlayersPanel(Runnable changed) {
        this(null, changed);
    }

    PlayersPanel(SpotifyApi api, Runnable changed) {
        this(api, changed, LoginDialog::useMode, () -> LocalControl.INSTANCE.audioPreset());
    }

    PlayersPanel(SpotifyApi api, Runnable changed, ModeWriter modeWriter, Main.Action localPreset) {
        this.api = api;
        this.changed = changed;
        this.modeWriter = modeWriter;
        this.localPreset = localPreset;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(24, 24, 24, 24));
        add(UiKit.label("MÚSICA, DISCORD E JOGOS", 12, UiKit.GREEN));
        add(Box.createVerticalStrut(12));
        add(UiKit.label("Escolha o áudio que você controla.", 28, UiKit.WHITE));
        add(Box.createVerticalStrut(12));
        WrappingLabel help =
                new WrappingLabel(
                        "1. Abra um serviço abaixo e faça login nele, se necessário. 2. Toque uma música por alguns segundos para criar a sessão de áudio. 3. Atualize e escolha Controlar. No Spotify Premium autorizado, o giro usa a API oficial e muda o volume interno. Nos demais players sem integração externa ativa, ajusta apenas a sessão de áudio.",
                        14,
                        UiKit.MUTED);
        help.wrapWidth(730);
        add(help);
        add(Box.createVerticalStrut(18));
        JPanel selection = UiKit.card();
        selection.setLayout(new BorderLayout(12, 10));
        selected.wrapWidth(480);
        selection.add(selected, BorderLayout.CENTER);
        selection.add(UiKit.button("Atualizar players", true, this::load), BorderLayout.EAST);
        selection.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
        add(selection);
        add(Box.createVerticalStrut(12));
        if (api != null) {
            add(
                    UiKit.button(
                            "Conectar / ativar API oficial do Spotify",
                            false,
                            this::activateSpotify));
        }
        add(Box.createVerticalStrut(10));
        add(
                UiKit.button(
                        "Usar Spotify local neste computador",
                        false,
                        () -> chooseLocal(PlayerProfile.spotifyPlayer())));
        add(Box.createVerticalStrut(14));
        notice.wrapWidth(730);
        add(notice);
        add(Box.createVerticalStrut(16));
        players.setLayout(new BoxLayout(players, BoxLayout.Y_AXIS));
        add(players);
        add(Box.createVerticalStrut(24));
        add(
                new InstalledGamesPanel(
                        exe -> {
                            try {
                                long ticket = AppAccess.ticket();
                                AppAccess.require(ticket);
                                var before = ControlProfiles.profile("Jogos");
                                ControlProfiles.save(
                                        "Jogos",
                                        new ControlProfiles.Profile(
                                                before.keys(),
                                                before.step(),
                                                before.interval(),
                                                exe,
                                                ControlProfiles.Behavior.APP_AUDIO),
                                        ControlProfiles.automatic());
                                ControlProfiles.select("Jogos");
                                notice.setText(
                                        "Perfil Jogos ativado. Abra o jogo; o giro e o widget ajustarão somente o áudio dele.");
                                changed.run();
                            } catch (Exception ex) {
                                error(ex.getMessage());
                            }
                        }));
        add(Box.createVerticalStrut(24));
        add(UiKit.label("ENTRAR NO SEU SERVIÇO", 12, UiKit.GREEN));
        add(Box.createVerticalStrut(14));
        JPanel services = UiKit.clear();
        services.setLayout(new GridLayout(0, 2, 14, 14));
        for (MusicServices.Service service : MusicServices.ALL) {
            JPanel card = UiKit.card();
            card.setLayout(new BorderLayout(12, 12));
            card.add(UiKit.label(service.name(), 18, UiKit.WHITE), BorderLayout.NORTH);
            WrappingLabel hint = new WrappingLabel(service.hint(), 12, UiKit.MUTED);
            hint.wrapWidth(310);
            card.add(hint, BorderLayout.CENTER);
            card.add(
                    UiKit.button(
                            "Abrir / entrar no serviço",
                            false,
                            () -> {
                                try {
                                    MusicServices.open(service);
                                    notice.setText(
                                            "Entre no serviço no navegador oficial, inicie uma faixa e clique em Atualizar players. DZ KnooB não recebe a senha nem verifica esse login.");
                                } catch (Exception ex) {
                                    error(ex.getMessage());
                                }
                            }),
                    BorderLayout.SOUTH);
            services.add(card);
        }
        services.setMaximumSize(new Dimension(Integer.MAX_VALUE, 680));
        add(services);
        add(Box.createVerticalStrut(18));
        WrappingLabel limits =
                new WrappingLabel(
                        "O DZ KnooB controla gratuitamente o áudio local, independentemente do plano do serviço. Isso não libera assinaturas, anúncios ou recursos pagos. Pausar e trocar faixas dependem dos controles que o player expõe ao Windows. Navegadores podem agrupar várias abas: nesse caso o volume vale para essa sessão do navegador. A barra interna do serviço pode permanecer igual. Spotify Connect/celulares continuam exclusivos da integração Spotify Premium. As APIs de YouTube, SoundCloud e MusicKit controlam players incorporados; abrir seus sites externos não autoriza uma integração de controle remoto.",
                        13,
                        UiKit.MUTED);
        limits.wrapWidth(730);
        add(limits);
        for (Component c : getComponents()) {
            if (c instanceof JComponent component) {
                component.setAlignmentX(LEFT_ALIGNMENT);
            }
        }
        addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        int width = Math.max(240, getWidth() - 48);
                        help.wrapWidth(width);
                        notice.wrapWidth(width);
                        limits.wrapWidth(width);
                    }
                });
    }

    void load() {
        if (loading || !AppAccess.active()) {
            return;
        }
        loading = true;
        int version = ++generation;
        long ticket = AppAccess.ticket();
        notice.setText("Detectando fontes de áudio e controles de mídia…");
        worker.submit(
                () -> {
                    try {
                        List<LocalPlayers.Player> found = LocalPlayers.list();
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    showPlayers(found);
                                    notice.setText(
                                            found.isEmpty()
                                                    ? "Nenhuma fonte disponível. Abra a música, Discord ou um jogo com áudio e atualize."
                                                    : "Escolha o player que receberá o giro e os cliques.");
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    error(ex.getMessage());
                                });
                    }
                });
    }

    private boolean current(int version, long ticket) {
        return version == generation && AppAccess.active() && ticket == AppAccess.generation();
    }

    void showPlayers(List<LocalPlayers.Player> found) {
        players.removeAll();
        LocalPlayers.Player active = LocalPlayers.chosen();
        selected.setText(
                active == null
                        ? "Escolha seu player abaixo"
                        : "<html>Controlando: " + UiKit.escape(active.name()) + "</html>");
        for (LocalPlayers.Player player : found) {
            JPanel row = UiKit.card();
            row.setLayout(new BorderLayout(16, 12));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 190));
            JPanel text = UiKit.clear();
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            text.add(
                    UiKit.label(
                            "<html>" + UiKit.escape(player.name()) + "</html>", 18, UiKit.WHITE));
            text.add(Box.createVerticalStrut(8));
            WrappingLabel title =
                    new WrappingLabel(
                            "<html>" + UiKit.escape(player.song()) + "</html>", 13, UiKit.MUTED);
            title.wrapWidth(440);
            text.add(title);
            text.add(Box.createVerticalStrut(8));
            WrappingLabel details =
                    new WrappingLabel(
                            (!ControlMode.local() && PlayerRouting.spotify(player)
                                            ? "API oficial • volume interno do Spotify"
                                            : player.detail()
                                                    + " • "
                                                    + (player.audio() == null
                                                            ? "Volume indisponível"
                                                            : player.audio().percent() + "%"))
                                    + " • "
                                    + (player.media() == null
                                            ? "Sem comandos de faixa"
                                            : "Controles de mídia disponíveis"),
                            12,
                            UiKit.GREEN);
            details.wrapWidth(440);
            text.add(details);
            row.add(text, BorderLayout.CENTER);
            JPanel actions = UiKit.clear();
            actions.setLayout(new GridLayout(2, 1, 0, 8));
            actions.add(UiKit.button("Controlar", true, () -> choose(player)));
            actions.add(
                    UiKit.button(
                            "Editar perfil",
                            false,
                            () ->
                                    PlayerProfile.edit(
                                            this,
                                            player,
                                            () -> {
                                                quickFeedback = null;
                                                changed.run();
                                                notice.setText(
                                                        "Perfil salvo. Nome e foto atualizados no painel.");
                                            })));
            row.add(actions, BorderLayout.EAST);
            row.setAlignmentX(LEFT_ALIGNMENT);
            players.add(row);
            players.add(Box.createVerticalStrut(12));
        }
        revalidate();
        repaint();
    }

    void chooseLocal(LocalPlayers.Player player) {
        if (loading || !AppAccess.active()) {
            return;
        }
        long ticket = AppAccess.ticket();
        generation++;
        try {
            AppAccess.require(ticket);
            localPreset.run();
            LocalPlayers.select(player);
            modeWriter.save(true, "Player: " + player.name(), ticket);
            PlayerProfile.display(player);
            selected.setText("Controle local: " + player.name());
            notice.setText(
                    "Controle local ativado. O giro altera só o áudio deste aplicativo e os cliques usam os controles de mídia do Windows. A API permanece em espera; este modo não controla o celular.");
            quickFeedback = null;
            changed.run();
        } catch (Exception ex) {
            error(ex.getMessage());
        }
    }

    void choose(LocalPlayers.Player player) {
        choose(player, null);
    }

    void choose(LocalPlayers.Player player, java.util.function.Consumer<String> feedback) {
        if (loading || !AppAccess.active()) {
            return;
        }
        quickFeedback = feedback;
        if (api != null && api.rateLimitSeconds() > 0) {
            chooseLocal(player);
            return;
        }
        long ticket = AppAccess.ticket();
        int version = ++generation;
        loading = true;
        notice.setText("Verificando a integração disponível…");
        worker.submit(
                () -> {
                    try {
                        AppAccess.require(ticket);
                        SpotifyApi.Profile profile =
                                PlayerRouting.spotify(player) && api != null && api.connected()
                                        ? api.profileData()
                                        : null;
                        PlayerRouting.Route route =
                                PlayerRouting.decide(
                                        player,
                                        api != null && api.connected(),
                                        profile == null ? "" : profile.plan(),
                                        api != null && api.playbackAuthorized());
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    try {
                                        if (route == PlayerRouting.Route.REAUTHORIZE) {
                                            throw new IllegalStateException(
                                                    "Spotify Premium vinculado apenas para perfil. Clique em Conectar / ativar API oficial para autorizar volume e reprodução.");
                                        }
                                        if (route == PlayerRouting.Route.UNCONFIRMED) {
                                            throw new IllegalStateException(
                                                    "O Spotify não informou seu plano. Reconecte a API oficial; não alteramos o volume do Windows como substituição.");
                                        }
                                        if (route == PlayerRouting.Route.SPOTIFY_API) {
                                            api.useComputer();
                                            modeWriter.save(
                                                    false, "Spotify: " + profile.name(), ticket);
                                            notice.setText(
                                                    "Spotify Premium • API oficial: volume interno e reprodução neste computador.");
                                        } else {
                                            modeWriter.save(
                                                    true, "Player: " + player.name(), ticket);
                                            localPreset.run();
                                            notice.setText(
                                                    "Controle local • áudio somente deste aplicativo. O serviço não possui uma integração oficial de controle externo ativa nesta versão.");
                                        }
                                        LocalPlayers.select(player);
                                        PlayerProfile.display(player);
                                        selected.setText(
                                                "<html>Controlando: "
                                                        + UiKit.escape(player.name())
                                                        + "</html>");
                                        quickFeedback = null;
                                        changed.run();
                                    } catch (Exception ex) {
                                        error(ex.getMessage());
                                    }
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    error(ex.getMessage());
                                });
                    }
                });
    }

    private void activateSpotify() {
        if (api == null || loading || !AppAccess.active()) {
            return;
        }
        String id = api.clientId();
        if (id.isBlank()) {
            id = JOptionPane.showInputDialog(this, "Client ID público do Spotify:");
            if (id == null) {
                return;
            }
        }
        String client = id.strip();
        long ticket = AppAccess.ticket();
        int version = ++generation;
        loading = true;
        notice.setText("Autorize volume e reprodução no navegador oficial do Spotify…");
        worker.submit(
                () -> {
                    try {
                        AppAccess.require(ticket);
                        if (!api.connected() || !api.playbackAuthorized()) {
                            api.login(client);
                        }
                        AppAccess.require(ticket);
                        SpotifyApi.Profile profile = api.profileData();
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    try {
                                        if (ControlMode.free(profile.plan())) {
                                            modeWriter.save(
                                                    true, "Spotify: " + profile.name(), ticket);
                                            localPreset.run();
                                            LocalPlayers.clear();
                                            PlayerProfile.display(PlayerProfile.spotifyPlayer());
                                            quickFeedback = null;
                                            changed.run();
                                            notice.setText(
                                                    "Sua conta é Free. Perfil vinculado; reprodução e volume disponíveis pelo controle local.");
                                            return;
                                        }
                                        if (!"premium".equalsIgnoreCase(profile.plan())) {
                                            throw new IllegalStateException(
                                                    "O Spotify não confirmou Premium. Verifique a conta; o volume do Windows não será usado como substituição.");
                                        }
                                        api.useComputer();
                                        modeWriter.save(
                                                false, "Spotify: " + profile.name(), ticket);
                                        LocalPlayers.clear();
                                        PlayerProfile.display(PlayerProfile.spotifyPlayer());
                                        quickFeedback = null;
                                        changed.run();
                                        selected.setText("Spotify • API oficial");
                                        notice.setText(
                                                "Conexão concluída. O giro ajusta o volume interno do Spotify pela API oficial.");
                                    } catch (Exception ex) {
                                        error(ex.getMessage());
                                    }
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!current(version, ticket)) {
                                        return;
                                    }
                                    loading = false;
                                    error(ex.getMessage());
                                });
                    }
                });
    }

    private void error(String text) {
        String message = text == null ? "Não foi possível completar a operação." : text;
        notice.setText("<html>" + UiKit.escape(message) + "</html>");
        if (quickFeedback != null) {
            var feedback = quickFeedback;
            quickFeedback = null;
            feedback.accept(message);
        }
    }

    void reset() {
        generation++;
        loading = false;
        LocalPlayers.clear();
        players.removeAll();
        selected.setText("Nenhum player selecionado");
        notice.setText("Atualize a lista para escolher seu player.");
        revalidate();
        repaint();
    }

    void close() {
        generation++;
        worker.shutdownNow();
    }

    void verifyUntrusted() {
        showPlayers(
                List.of(
                        new LocalPlayers.Player(
                                new AudioSessions.Source(
                                        "fixture",
                                        1,
                                        "<html><img src='http://127.0.0.1:9/hostile'>",
                                        1,
                                        50,
                                        false),
                                new MediaBridge.Session(
                                        "00000000000000000000000000000000",
                                        "fixture",
                                        "<html><object data='file:///C:/Windows/win.ini'>",
                                        "",
                                        false,
                                        true,
                                        false,
                                        false))));
        JPanel row = (JPanel) players.getComponent(0);
        JPanel labels =
                (JPanel) ((BorderLayout) row.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        for (Component child : labels.getComponents()) {
            if (child instanceof JLabel label && label.getText().contains("<img")) {
                throw new AssertionError("Título de player interpretado como HTML");
            }
        }
    }

    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(850, 680);
    }

    public int getScrollableUnitIncrement(Rectangle v, int o, int d) {
        return 24;
    }

    public int getScrollableBlockIncrement(Rectangle v, int o, int d) {
        return Math.max(24, v.height - 48);
    }

    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}

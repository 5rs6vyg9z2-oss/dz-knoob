package pessoal.spotify;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.function.*;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;

/** Interface Swing; todos os pedidos de rede ficam fora da thread da interface. */
final class ControlPanel extends JFrame {
    private static Color BG = new Color(10, 10, 10),
            CARD = new Color(22, 22, 22),
            TEXT = new Color(248, 248, 248),
            MUTED = new Color(162, 162, 162),
            GREEN = new Color(30, 215, 96);
    private final JLabel signatureFooter = label("DZ KnooB", 11, GREEN);
    private final JLabel status = label("Pronto para usar", 14, MUTED);
    private final JLabel hookStatus = label("", 14, GREEN);
    private final JCheckBox enabled = new JCheckBox("Usar controles do teclado e mouse");
    private final JComboBox<Integer> steps =
            new JComboBox<>(new Integer[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10});
    private final JComboBox<Integer> intervals =
            new JComboBox<>(new Integer[] {150, 200, 250, 350, 500, 700});
    private final JLabel clickHint = label("", 12, MUTED);
    private final JLabel accountNotice = label("", 15, TEXT);
    private final JPanel accountActions = new JPanel(new CardLayout());
    private final JButton connectButton;
    private final SpotifyApi api;
    private final PlaylistRecovery playlistRecovery = new PlaylistRecovery();
    private final KeyboardHook hook;
    private final ExecutorService requests;
    private final ExecutorService volumeRequests;
    private final IntSupplier currentStep;
    private final Consumer<Boolean> toggle;
    private boolean syncing;
    private JButton quickPlayerButton;
    private boolean detectingPlayers;
    private JScrollPane mainScroll;
    private JDialog settingsDialog, accountDialog;
    private AccountProfilePanel profilePanel;
    private final ProfileAvatar sidebarAvatar = new ProfileAvatar(72),
            headerAvatar = new ProfileAvatar(38);
    private final WrappingLabel profilePhrase =
            new WrappingLabel("Sua música encontra seu espaço no DZ KnooB.", 14, MUTED);
    private final JLabel headerIdentity = label("Escolha seu player", 13, GREEN);
    private final WrappingLabel sidebarIdentity = new WrappingLabel("Seu perfil", 17, TEXT);
    private final JLabel sidebarService = label("Seu controle pessoal", 12, MUTED);
    private SpotifyApi.Profile spotifyIdentity;
    private BufferedImage spotifyPhoto;
    private final JLabel headlineTitle = label("Seu espaço de música.", 30, TEXT);
    private DevicesPanel devicesPanel;
    private JDialog devicesDialog;
    private LivePlayerPanel livePlayer;
    private javax.swing.Timer playerRefreshOnce;
    private ProfilePicker controlProfilePicker;
    private ProfilesPanel controlProfilesEditor;

    void profileSelection(String name) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> profileSelection(name));
            return;
        }
        playlistRecovery.profileChanged(name);
        if (controlProfilePicker != null) {
            controlProfilePicker.select(name);
        }
        if (controlProfilesEditor != null) {
            controlProfilesEditor.followActive(name);
        }
    }

    private JPanel premiumPlayer, localPage;
    private VolumePanel volumePanel;
    private JPanel playbackRow;
    private final java.util.List<AbstractButton> remoteButtons = new java.util.ArrayList<>();
    private JDialog localDialog;
    private PlayersPanel playersPanel;
    private javax.swing.Timer profileDisplay;
    private JTabbedPane musicTabs;

    ControlPanel(
            SpotifyApi api,
            KeyboardHook hook,
            ExecutorService requests,
            ExecutorService volumeRequests,
            Runnable connect,
            Runnable device,
            Consumer<Boolean> toggle,
            IntConsumer setStep,
            IntSupplier currentStep) {
        super("DZ KnooB • Controle pessoal");
        setUndecorated(true);
        this.api = api;
        this.hook = hook;
        this.requests = requests;
        this.currentStep = currentStep;
        this.toggle = toggle;
        this.volumeRequests = volumeRequests;
        setDefaultCloseOperation(HIDE_ON_CLOSE);
        BufferedImage appIcon = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D iconGraphics = appIcon.createGraphics();
        iconGraphics.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        iconGraphics.setColor(GREEN);
        iconGraphics.fillOval(2, 2, 60, 60);
        iconGraphics.setColor(BG);
        iconGraphics.setFont(new Font("Segoe UI", Font.BOLD, 42));
        iconGraphics.drawString("K", 18, 47);
        iconGraphics.dispose();
        setIconImage(appIcon);
        JPanel root =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        super.paintComponent(graphics);
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setPaint(
                                new RadialGradientPaint(
                                        new java.awt.geom.Point2D.Float(getWidth(), 0),
                                        510,
                                        new float[] {0, 1},
                                        new Color[] {Appearance.mix(GREEN, BG, .10), BG}));
                        g.fillRect(0, 0, getWidth(), getHeight());
                        g.dispose();
                    }
                };
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(28, 32, 24, 32));
        JPanel hero = transparent();
        hero.setLayout(new BorderLayout(16, 0));
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 160));
        JPanel headline = transparent();
        headline.setLayout(new BoxLayout(headline, BoxLayout.Y_AXIS));
        JPanel brand = transparent();
        brand.setLayout(new FlowLayout(FlowLayout.LEFT, 0, 0));
        brand.add(headerAvatar);
        brand.add(Box.createHorizontalStrut(12));
        brand.add(headerIdentity);
        brand.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        headline.add(brand);
        headline.add(Box.createVerticalStrut(14));
        headline.add(headlineTitle);
        headline.add(Box.createVerticalStrut(10));
        headline.add(profilePhrase);
        hero.add(headline, BorderLayout.CENTER);
        hero.add(new GraffitiSignature(KnobSettings::signatureName, "DZ KnooB"), BorderLayout.EAST);
        root.add(hero);
        root.add(Box.createVerticalStrut(16));
        JPanel connection = card();
        connection.setLayout(new BorderLayout(12, 12));
        JPanel connectionText = transparent();
        connectionText.setLayout(new BoxLayout(connectionText, BoxLayout.Y_AXIS));
        connectionText.add(label("SESSÃO E CONEXÃO", 10, MUTED));
        connectionText.add(Box.createVerticalStrut(6));
        connectionText.add(accountNotice);
        connection.add(connectionText, BorderLayout.CENTER);
        connectButton = button("Conectar conta", connect, true);
        accountActions.setOpaque(false);
        accountActions.add(connectButton, "connect");
        JLabel linked = label("● CONTA VINCULADA", 12, GREEN);
        linked.setHorizontalAlignment(SwingConstants.CENTER);
        linked.setBorder(new EmptyBorder(12, 14, 12, 14));
        accountActions.add(linked, "linked");
        connection.add(accountActions, BorderLayout.EAST);
        root.add(connection);
        root.add(Box.createVerticalStrut(16));
        livePlayer = new LivePlayerPanel(api);
        JPanel player = new ReactivePlayerCard(livePlayer);
        player.setLayout(new BorderLayout(20, 0));

        JPanel playerControls = transparent();
        playerControls.setLayout(new BoxLayout(playerControls, BoxLayout.Y_AXIS));
        playerControls.add(livePlayer);
        playerControls.add(Box.createVerticalStrut(18));
        JPanel playback = transparent();
        playback.setLayout(new GridLayout(1, 3, 10, 0));
        playback.add(
                button(
                        "Anterior",
                        () ->
                                action(
                                        "Voltando música…",
                                        () -> ControlMode.clicks(api, 3),
                                        "Faixa anterior solicitada"),
                        false));
        playback.add(
                button(
                        "Pausar / retomar",
                        () ->
                                action(
                                        "Alterando reprodução…",
                                        () -> ControlMode.clicks(api, 1),
                                        "Reprodução alterada"),
                        true));
        playback.add(
                button(
                        "Próxima",
                        () ->
                                action(
                                        "Avançando música…",
                                        () -> ControlMode.clicks(api, 2),
                                        "Próxima faixa solicitada"),
                        false));
        playerControls.add(playback);
        ((JButton) playback.getComponent(0)).setIcon(mediaIcon(0));
        ((JButton) playback.getComponent(1)).setIcon(mediaIcon(1));
        ((JButton) playback.getComponent(2)).setIcon(mediaIcon(2));
        JPanel playlists = transparent();
        playlists.setLayout(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        playlists.add(button("Playlists da minha conta", this::choosePlaylist, false));
        playerControls.add(Box.createVerticalStrut(10));
        playerControls.add(playlists);
        player.add(playerControls, BorderLayout.CENTER);
        premiumPlayer = player;
        localPage = card();
        localPage.setLayout(new BoxLayout(localPage, BoxLayout.Y_AXIS));
        localPage.add(label("CONTROLE LOCAL • SEM PREMIUM", 12, GREEN));
        localPage.add(Box.createVerticalStrut(14));
        localPage.add(label("Seu player, sob seu controle.", 26, TEXT));
        localPage.add(Box.createVerticalStrut(14));
        WrappingLabel localHelp =
                new WrappingLabel(
                        "Selecione seu player para controlar volume, pausa e faixas. O áudio dos outros aplicativos permanece igual.",
                        14,
                        MUTED);
        localHelp.wrapWidth(650);
        localPage.add(localHelp);
        localPage.add(Box.createVerticalStrut(16));
        localPage.add(button("Escolher player de música", this::openLocal, true));
        JPanel localActions = transparent();
        localActions.setLayout(new GridLayout(1, 3, 12, 0));
        for (int count : new int[] {3, 1, 2}) {
            final int clicks = count;
            localActions.add(
                    button(
                            clicks == 1 ? "Pausar / retomar" : clicks == 2 ? "Próxima" : "Anterior",
                            () ->
                                    action(
                                            "Enviando comando local…",
                                            () -> ControlMode.clicks(api, clicks),
                                            "Comando local enviado"),
                            false));
        }
        localPage.add(Box.createVerticalStrut(14));
        localPage.add(localActions);
        volumePanel = new VolumePanel(api, volumeRequests, currentStep, this::message);
        api.volumeFeedback(volumePanel::confirmed);
        JPanel volumeCard = card();
        volumeCard.setLayout(new BorderLayout());
        volumeCard.setBorder(new EmptyBorder(0, 0, 0, 0));
        volumeCard.add(volumePanel);
        JPanel playbackPages = transparent();
        playbackPages.setLayout(new BoxLayout(playbackPages, BoxLayout.Y_AXIS));
        playbackPages.add(player);
        playbackPages.add(localPage);
        playbackRow = transparent();
        playbackRow.setLayout(new BorderLayout(16, 16));
        playbackRow.add(playbackPages, BorderLayout.CENTER);
        playbackRow.add(volumeCard, BorderLayout.EAST);
        root.add(playbackRow);
        root.add(Box.createVerticalStrut(16));
        JPanel settings = card();
        settings.setLayout(new BorderLayout(12, 12));
        JPanel left = transparent();
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        enabled.setBackground(CARD);
        enabled.setOpaque(false);
        enabled.setForeground(TEXT);
        enabled.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        enabled.addActionListener(
                e -> {
                    if (!syncing) {
                        toggle.accept(enabled.isSelected());
                        syncControls();
                    }
                });
        left.add(enabled);
        left.add(Box.createVerticalStrut(6));
        left.add(hookStatus);
        settings.add(left, BorderLayout.CENTER);
        JPanel right = transparent();
        right.setLayout(new GridLayout(1, 2, 14, 0));
        JPanel volumeSetting = transparent();
        volumeSetting.setLayout(new BoxLayout(volumeSetting, BoxLayout.Y_AXIS));
        volumeSetting.add(label("Passo do volume", 12, MUTED));
        volumeSetting.add(Box.createVerticalStrut(8));
        styleCombo(steps, "%");
        steps.setSelectedItem(currentStep.getAsInt());
        steps.addActionListener(
                e -> {
                    if (!syncing) {
                        setStep.accept((Integer) steps.getSelectedItem());
                    }
                });
        volumeSetting.add(steps);
        right.add(volumeSetting);
        JPanel clickSetting = transparent();
        clickSetting.setLayout(new BoxLayout(clickSetting, BoxLayout.Y_AXIS));
        clickSetting.add(label("Intervalo dos cliques", 12, MUTED));
        clickSetting.add(Box.createVerticalStrut(8));
        styleCombo(intervals, " ms");
        intervals.setSelectedItem(ClickSequence.intervalMs());
        intervals.addActionListener(
                e -> {
                    if (syncing) {
                        return;
                    }
                    int value = (Integer) intervals.getSelectedItem();
                    try {
                        KnobSettings.save(currentStep.getAsInt(), value);
                        ClickSequence.setIntervalMs(value);
                        message("Intervalo ajustado. O giro continua sem espera.", false);
                    } catch (Exception ex) {
                        message("Não foi possível salvar o intervalo: " + ex.getMessage(), true);
                    }
                    syncControls();
                });
        clickSetting.add(intervals);
        right.add(clickSetting);
        settings.add(right, BorderLayout.EAST);
        JPanel settingsPage = transparent();
        settingsPage.setLayout(new BoxLayout(settingsPage, BoxLayout.Y_AXIS));
        settingsPage.setBorder(new EmptyBorder(24, 24, 24, 24));
        settings.setAlignmentX(Component.LEFT_ALIGNMENT);
        settings.setMaximumSize(new Dimension(Integer.MAX_VALUE, 140));
        settingsPage.add(settings);
        settingsPage.add(Box.createVerticalStrut(24));
        controlProfilesEditor =
                new ProfilesPanel(
                        hook, this::syncControls, new WorkPlaylistPanel(this, api, requests));
        settingsPage.add(controlProfilesEditor);
        settingsPage.add(Box.createVerticalStrut(20));
        BindingPanel bindings = new BindingPanel(this, hook);
        settingsPage.add(bindings);
        settingsPage.add(Box.createVerticalStrut(12));
        JButton guide =
                button(
                        "Configurar knob ou atalhos",
                        () -> {
                            openKnobSetup(false);
                            bindings.refreshAssignments();
                        },
                        true);
        guide.setAlignmentX(Component.LEFT_ALIGNMENT);
        guide.setEnabled(hook != null);
        settingsPage.add(guide);
        settingsPage.add(Box.createVerticalStrut(20));
        JButton updatesButton =
                button("Verificar atualizações", () -> UpdatePanel.open(this), false);
        updatesButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        settingsPage.add(updatesButton);
        settingsPage.add(Box.createVerticalStrut(16));
        JButton metricsButton =
                button(
                        "Requisições do Spotify",
                        () -> RequestMetricsPanel.open(this, api.metrics()),
                        false);
        metricsButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        settingsPage.add(metricsButton);

        settingsDialog = sectionDialog("Seus ajustes", settingsPage, 960, 760);
        profilePanel = new AccountProfilePanel(api, this::openSpotify, connect, this::signOut);
        profilePanel.addProfileCustomization(this::openProfileCustomization);
        profilePanel.addAppearanceCustomization(() -> Appearance.edit(this, this::applyAppearance));
        profilePanel.onProfile(this::showProfileIdentity);
        accountDialog = sectionDialog("Sua conta Spotify", profilePanel, 960, 670);
        devicesPanel = new DevicesPanel(api, this::refreshPlayer);
        playersPanel =
                new PlayersPanel(
                        api,
                        () -> {
                            syncControls();
                            toggle.accept(ControlMode.ready(api));
                            refreshProfile();
                            var chosen = LocalPlayers.chosen();
                            if (chosen != null) {
                                message("Controlando: " + chosen.name(), false);
                            }
                        });
        musicTabs = new JTabbedPane();
        musicTabs.setFont(new Font("Segoe UI", Font.BOLD, 13));
        musicTabs.setForeground(TEXT);
        musicTabs.setBackground(BG);
        musicTabs.setUI(
                new javax.swing.plaf.basic.BasicTabbedPaneUI() {
                    protected void installDefaults() {
                        super.installDefaults();
                        tabInsets = new Insets(12, 18, 12, 18);
                        contentBorderInsets = new Insets(1, 1, 1, 1);
                    }

                    protected void paintTabBackground(
                            Graphics g,
                            int placement,
                            int index,
                            int x,
                            int y,
                            int w,
                            int h,
                            boolean selected) {
                        g.setColor(selected ? Appearance.mix(GREEN, BG, .22) : CARD);
                        g.fillRoundRect(x, y, w, h, 14, 14);
                    }

                    protected void paintTabBorder(
                            Graphics g,
                            int placement,
                            int index,
                            int x,
                            int y,
                            int w,
                            int h,
                            boolean selected) {}

                    protected void paintFocusIndicator(
                            Graphics g,
                            int placement,
                            Rectangle[] rects,
                            int index,
                            Rectangle iconRect,
                            Rectangle textRect,
                            boolean selected) {}

                    protected void paintContentBorder(
                            Graphics g, int placement, int selectedIndex) {
                        g.setColor(BG);
                        g.fillRect(
                                0,
                                rects.length > 0 ? rects[0].height + 2 : 40,
                                tabPane.getWidth(),
                                1);
                    }
                });
        musicTabs.addTab("Players neste computador", new JScrollPane(playersPanel));
        musicTabs.addTab("Onde tocar no Spotify • Premium", new JScrollPane(devicesPanel));
        localDialog = new JDialog(this, "Players e aparelhos", false);
        localDialog.setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);
        JPanel musicRoot = new JPanel(new BorderLayout());
        musicRoot.setBackground(BG);
        musicRoot.add(musicTabs);
        localDialog.setContentPane(musicRoot);
        localDialog.setSize(980, 780);
        localDialog.setMinimumSize(new Dimension(740, 480));
        DialogStyle.install(localDialog, "Players e aparelhos", false);
        devicesDialog = localDialog;
        musicTabs.addChangeListener(
                e -> {
                    if (devicesDialog.isShowing()
                            && musicTabs.getSelectedIndex() == 1
                            && !ControlMode.local()) {
                        devicesPanel.load();
                    }
                });
        JPanel quick = transparent();
        quick.setLayout(new FlowLayout(FlowLayout.LEFT));
        ProfilePicker profiles =
                new ProfilePicker(
                        true,
                        name -> {
                            try {
                                Main.forceProfile(name);
                                message("Perfil selecionado: " + name, false);
                            } catch (Exception ex) {
                                message(ex.getMessage(), true);
                            }
                        });
        controlProfilePicker = profiles;
        quick.add(label("Perfil", 12, MUTED));
        quick.add(profiles);
        quickPlayerButton = button("Trocar player", this::quickPlayer, false);
        quick.add(quickPlayerButton);
        JLabel activeProfile = label("", 12, GREEN);
        quick.add(activeProfile);
        profileDisplay =
                new javax.swing.Timer(
                        500,
                        e -> {
                            activeProfile.setText(
                                    "Em uso: "
                                            + Main.activeControlProfile()
                                            + (ControlProfiles.automatic() ? " • automático" : ""));
                        });
        profileDisplay.start();
        addWindowListener(
                new java.awt.event.WindowAdapter() {
                    public void windowClosed(java.awt.event.WindowEvent e) {
                        profileDisplay.stop();
                    }
                });
        root.add(quick);
        root.add(Box.createVerticalStrut(12));
        JPanel footer = transparent();
        footer.setLayout(new BorderLayout(16, 0));
        status.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        footer.setBorder(new EmptyBorder(4, 2, 4, 2));
        footer.add(status, BorderLayout.CENTER);
        JButton exitButton = button("Encerrar", () -> AppLifecycle.exit(0), false);
        exitButton.setToolTipText("Encerra o DZ KnooB e libera o botão do teclado");
        footer.add(exitButton, BorderLayout.EAST);
        root.add(footer);
        for (Component child : root.getComponents()) {
            if (child instanceof JComponent item) {
                item.setAlignmentX(LEFT_ALIGNMENT);
                item.setMaximumSize(
                        new Dimension(Integer.MAX_VALUE, item.getPreferredSize().height));
            }
        }
        ResponsiveSurface surface =
                new ResponsiveSurface(
                        root,
                        BG,
                        width -> {
                            int height = Math.max(148, Math.min(200, width / 7));
                            hero.setPreferredSize(new Dimension(0, height));
                            profilePhrase.wrapWidth(Math.max(150, width - 370));
                            livePlayer.responsiveSize(Math.max(420, width - 220));
                        });
        JScrollPane scroll =
                new JScrollPane(
                        surface,
                        JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                        JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        mainScroll = scroll;
        scroll.setBorder(null);
        scroll.getViewport().setBackground(BG);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        scroll.getVerticalScrollBar()
                .setUI(
                        new javax.swing.plaf.basic.BasicScrollBarUI() {
                            protected void configureScrollBarColors() {
                                thumbColor = new Color(57, 84, 70);
                                trackColor = BG;
                            }

                            protected JButton createDecreaseButton(int orientation) {
                                JButton button = new JButton();
                                button.setPreferredSize(new Dimension(0, 0));
                                return button;
                            }

                            protected JButton createIncreaseButton(int orientation) {
                                JButton button = new JButton();
                                button.setPreferredSize(new Dimension(0, 0));
                                return button;
                            }
                        });
        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(BG);
        JPanel sidebar =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        super.paintComponent(graphics);
                        graphics.setColor(Appearance.mix(TEXT, BG, .1));
                        graphics.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
                    }
                };
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(new Color(16, 16, 16));
        sidebar.setBorder(new EmptyBorder(28, 22, 24, 22));
        sidebar.setPreferredSize(new Dimension(232, 0));
        sidebarAvatar.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(sidebarAvatar);
        sidebar.add(Box.createVerticalStrut(12));
        sidebar.add(sidebarIdentity);
        sidebar.add(Box.createVerticalStrut(5));
        sidebar.add(sidebarService);
        sidebar.add(Box.createVerticalStrut(38));
        sidebar.add(label("NAVEGAÇÃO", 10, MUTED));
        sidebar.add(Box.createVerticalStrut(14));
        sidebar.add(navButton("Painel", true, () -> jumpTo(root, surface, scroll)));
        sidebar.add(Box.createVerticalStrut(10));
        sidebar.add(navButton("Seus ajustes", false, () -> showSection(settingsDialog)));
        sidebar.add(Box.createVerticalStrut(10));
        sidebar.add(navButton("Sua conta", false, this::openAccount));
        sidebar.add(Box.createVerticalStrut(10));
        JButton devicesNav = navButton("Players e aparelhos", false, this::openDevices);
        sidebar.add(devicesNav);
        sidebar.add(Box.createVerticalGlue());
        JButton testConnection = navButton("Testar conexão", false, this::refreshStatus);
        sidebar.add(testConnection);
        sidebar.add(Box.createVerticalStrut(18));
        sidebar.add(signatureFooter);
        shell.add(sidebar, BorderLayout.WEST);
        shell.add(scroll, BorderLayout.CENTER);
        JPanel compactNavigation = transparent();
        compactNavigation.setLayout(new FlowLayout(FlowLayout.CENTER, 8, 6));
        compactNavigation.add(button("Seus ajustes", () -> showSection(settingsDialog), false));
        compactNavigation.add(button("Sua conta", this::openAccount, false));
        compactNavigation.add(button("Players e aparelhos", this::openDevices, false));
        compactNavigation.add(button("Testar conexão", this::refreshStatus, false));
        compactNavigation.setVisible(false);
        shell.add(compactNavigation, BorderLayout.SOUTH);
        shell.addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        boolean show = shell.getWidth() >= 1030;
                        if (sidebar.isVisible() != show) {
                            sidebar.setVisible(show);
                            compactNavigation.setVisible(!show);
                            shell.revalidate();
                        }
                    }
                });
        setContentPane(shell);
        WindowChrome.install(this);
        Rectangle usableScreen =
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1120, usableScreen.width - 24), Math.min(850, usableScreen.height - 24));
        setMinimumSize(new Dimension(760, 520));
        setLocationRelativeTo(null);
        addWindowListener(
                new java.awt.event.WindowAdapter() {
                    public void windowActivated(java.awt.event.WindowEvent e) {
                        syncControls();
                    }
                });
        syncControls();
        status.setText(
                ControlMode.local()
                        ? "Escolha o player em Players e aparelhos. Giro: áudio só do aplicativo."
                        : api.connected()
                                ? "Autorização salva neste computador."
                                : "Conecte uma conta Spotify Premium para começar.");
        applyAppearance();
    }

    private void openAccount() {
        showSection(accountDialog);
        profilePanel.load();
    }

    void openKnobSetup(boolean firstLaunch) {
        if (hook == null || (firstLaunch && KnobSetup.completed())) {
            return;
        }
        Window owner = settingsDialog.isShowing() ? settingsDialog : this;
        KnobSetup guide = new KnobSetup(owner, hook, firstLaunch);
        if (firstLaunch) {
            guide.showGuide(this::openDevices);
        } else if (guide.showGuide()) {
            openDevices();
        }
    }

    private void refreshIdentity() {
        LocalPlayers.Player player = PlayerProfile.displayed();
        if (player == null) {
            player = LocalPlayers.chosen();
        }
        if (player == null && api.connected()) {
            player = PlayerProfile.spotifyPlayer();
        }
        boolean spotify =
                player == null
                        || player.audio() != null
                                && player.audio().executable().equalsIgnoreCase("spotify.exe")
                        || player.media() != null
                                && player.media()
                                        .app()
                                        .toLowerCase(java.util.Locale.ROOT)
                                        .contains("spotify");
        SpotifyApi.Profile profile = spotify ? spotifyIdentity : null;
        String service =
                player == null ? (api.connected() ? "Spotify" : "Seu player") : player.name();
        PlayerProfile.Identity manual = player == null ? null : PlayerProfile.get(player);
        if (manual != null) {
            service = manual.service();
            profile = new SpotifyApi.Profile(manual.name(), "", "", "");
        }
        BufferedImage photo =
                profile == spotifyIdentity ? spotifyPhoto : manual == null ? null : manual.photo();
        String title = profile == null ? service : profile.name();
        headerIdentity.setText(
                "<html>"
                        + UiKit.escape(title)
                        + "<br><span style='font-size:10px'>"
                        + UiKit.escape(service)
                        + "</span></html>");
        sidebarIdentity.wrapWidth(184);
        sidebarIdentity.setText("<html>" + UiKit.escape(title) + "</html>");
        sidebarService.setText("<html>" + UiKit.escape(service) + "</html>");
        headerIdentity.setToolTipText("<html>" + UiKit.escape(service) + "</html>");
        SpotifyApi.Profile avatarProfile =
                profile == null ? new SpotifyApi.Profile(title, "", "", "") : profile;
        sidebarAvatar.show(avatarProfile, photo);
        headerAvatar.show(avatarProfile, photo);
        getContentPane().revalidate();
        getContentPane().repaint();
        if (!spotify || manual != null) {
            profilePhrase.setText(
                    "<html>Seu áudio no "
                            + UiKit.escape(service)
                            + ", com o controle nas suas mãos.</html>");
        }
    }

    private void showProfileIdentity(SpotifyApi.Profile profile, BufferedImage image) {
        spotifyIdentity = profile;
        spotifyPhoto = image;
        refreshIdentity();
        if (profile != null
                && AppAccess.active()
                && !ControlMode.local()
                && ControlMode.free(profile.plan())) {
            try {
                LoginDialog.useLocal("Spotify: " + profile.name());
                devicesPanel.reset();
                devicesDialog.setVisible(false);
                syncControls();
                message(
                        "Sua conta Spotify é gratuita. Controles locais ativados; celulares disponíveis somente no modo Premium.",
                        false);
            } catch (Exception ex) {
                message("Não foi possível salvar o modo local.", true);
            }
        }
        if (profile == null) {
            profilePhrase.setText("Sua música encontra seu espaço no DZ KnooB.");
            refreshIdentity();
            return;
        }
        String[] starts = {
            "seu ritmo ganha vida",
            "cada giro acompanha sua vibe",
            "sua trilha encontra um novo lar",
            "a música segue seu jeito",
            "seu som fica nas suas mãos",
            "cada toque aproxima você da música"
        };
        String[] ends = {
            "com liberdade para ouvir.",
            "no compasso do seu dia.",
            "do seu jeito, em cada momento.",
            "para transformar sua rotina.",
            "com o controle que combina com você.",
            "onde sua próxima faixa começa."
        };
        String identity = profile.url().isBlank() ? profile.name() : profile.url();
        int hash = identity.hashCode();
        String phrase =
                profile.name()
                        + ", no DZ KnooB "
                        + starts[Math.floorMod(hash, starts.length)]
                        + ", "
                        + ends[Math.floorMod(hash / starts.length, ends.length)];
        profilePhrase.setText("<html>" + UiKit.escape(phrase) + "</html>");
        refreshIdentity();
        getContentPane().revalidate();
        getContentPane().repaint();
    }

    void verifyUntrustedProfile() {
        for (String name :
                new String[] {
                    "<html><img src='http://127.0.0.1:9/attack'>",
                    "<html><object data='file:///C:/Windows/win.ini'>",
                    "<html><script>alert(1)</script>",
                    "&<>\"'"
                }) {
            profilePanel.showProfile(
                    new SpotifyApi.Profile(
                            name, "premium", "", "https://open.spotify.com/user/fixture"),
                    null);
            String text = profilePhrase.getText();
            if (!sidebarAvatar.getToolTipText().contains(UiKit.escape(name))) {
                throw new AssertionError("HTML não confiável no tooltip do perfil");
            }
            if (!text.contains(UiKit.escape(name))
                    || text.toLowerCase(java.util.Locale.ROOT)
                            .matches("(?s).*<(img|object|script|iframe)[ >].*")) {
                throw new AssertionError("HTML não confiável no cabeçalho");
            }
        }
        profilePanel.reset();
        if (profilePhrase.getText().contains("127.0.0.1")) {
            throw new AssertionError("Perfil permaneceu após sair");
        }
    }

    private void applyAppearance() {
        signatureFooter.setText("DZ KnooB");
        BG = KnobSettings.color("background", 0x0a0a0a);
        TEXT = KnobSettings.color("text", 0xf8f8f8);
        GREEN = KnobSettings.color("accent", 0x1ed760);
        CARD = Appearance.mix(TEXT, BG, .05);
        MUTED = Appearance.mix(TEXT, BG, .65);
        Appearance.apply(getContentPane(), BG, TEXT, GREEN);
        livePlayer.refreshSpectrumLabel();
        getContentPane().revalidate();
        getContentPane().repaint();
        for (JDialog dialog :
                new JDialog[] {settingsDialog, accountDialog, devicesDialog, localDialog}) {
            if (dialog != null) {
                Appearance.apply(dialog.getContentPane(), BG, TEXT, GREEN);
                dialog.getContentPane().revalidate();
                dialog.repaint();
            }
        }
    }

    private JDialog sectionDialog(String title, JPanel content, int width, int height) {
        JDialog dialog = new JDialog(this, title, false);
        dialog.setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        dialog.setContentPane(scroll);
        dialog.setSize(width, height);
        dialog.setMinimumSize(new Dimension(650, 250));
        DialogStyle.install(dialog, title, false);
        return dialog;
    }

    private void showSection(JDialog dialog) {
        syncControls();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        dialog.toFront();
    }

    private void openProfileCustomization() {
        LocalPlayers.Player chosen = PlayerProfile.displayed();
        if (chosen == null) {
            chosen = LocalPlayers.chosen();
        }
        if (chosen == null && api.connected()) {
            chosen = PlayerProfile.spotifyPlayer();
        }
        if (chosen == null) {
            openLocal();
            message(
                    "Escolha o player e clique em Editar perfil. O Spotify vinculado usa nome e foto oficiais.",
                    false);
        } else {
            PlayerProfile.edit(this, chosen, this::syncControls);
        }
    }

    private void quickPlayer() {
        if (detectingPlayers || !AppAccess.active()) {
            return;
        }
        detectingPlayers = true;
        quickPlayerButton.setEnabled(false);
        long ticket = AppAccess.ticket();
        message("Procurando players abertos neste computador…", false);
        volumeRequests.submit(
                () -> {
                    try {
                        var found = LocalPlayers.list();
                        SwingUtilities.invokeLater(
                                () -> {
                                    detectingPlayers = false;
                                    quickPlayerButton.setEnabled(true);
                                    if (!AppAccess.active()
                                            || ticket != AppAccess.generation()
                                            || !isShowing()) {
                                        return;
                                    }
                                    JPopupMenu choices = new JPopupMenu();
                                    choices.setBackground(CARD);
                                    for (var player : found) {
                                        String capability =
                                                player.audio() != null
                                                        ? " • " + player.audio().percent() + "%"
                                                        : " • somente reprodução";
                                        JMenuItem item = new JMenuItem(player.name() + capability);
                                        item.putClientProperty("html.disable", Boolean.TRUE);
                                        item.setBackground(CARD);
                                        item.setForeground(TEXT);
                                        item.setBorder(new EmptyBorder(10, 14, 10, 14));
                                        item.addActionListener(
                                                e -> {
                                                    message(
                                                            "Conectando o controle a "
                                                                    + player.name()
                                                                    + "…",
                                                            false);
                                                    playersPanel.choose(
                                                            player, error -> message(error, true));
                                                });
                                        choices.add(item);
                                    }
                                    if (found.isEmpty()) {
                                        JMenuItem empty = new JMenuItem("Nenhum player detectado");
                                        empty.setEnabled(false);
                                        choices.add(empty);
                                        message(
                                                "Abra seu player, toque uma faixa e tente novamente. Em Players e aparelhos há instruções e serviços disponíveis.",
                                                false);
                                    }
                                    choices.addSeparator();
                                    JMenuItem all = new JMenuItem("Abrir Players e aparelhos…");
                                    all.addActionListener(e -> openLocal());
                                    choices.add(all);
                                    choices.show(
                                            quickPlayerButton, 0, quickPlayerButton.getHeight());
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    detectingPlayers = false;
                                    quickPlayerButton.setEnabled(true);
                                    if (AppAccess.active() && ticket == AppAccess.generation()) {
                                        message(ex.getMessage(), true);
                                    }
                                });
                    }
                });
    }

    void openLocal() {
        musicTabs.setSelectedIndex(0);
        showSection(localDialog);
        playersPanel.load();
    }

    void openDevices() {
        musicTabs.setSelectedIndex(ControlMode.local() ? 0 : 1);
        showSection(devicesDialog);
        if (ControlMode.local()) {
            playersPanel.load();
        } else {
            devicesPanel.load();
        }
    }

    void refreshPlayer() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshPlayer);
            return;
        }
        if (playerRefreshOnce == null) {
            playerRefreshOnce =
                    new javax.swing.Timer(
                            350,
                            e -> {
                                livePlayer.refresh(true);
                                if (volumePanel != null) {
                                    volumePanel.refresh();
                                }
                            });
            playerRefreshOnce.setRepeats(false);
        }
        playerRefreshOnce.restart();
    }

    void refreshProfile() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshProfile);
            return;
        }
        profilePanel.load();
    }

    @Override
    public void dispose() {
        if (profileDisplay != null) {
            profileDisplay.stop();
        }
        if (playersPanel != null) {
            playersPanel.close();
        }
        if (profilePanel != null) {
            profilePanel.close();
        }
        if (devicesPanel != null) {
            devicesPanel.close();
        }
        if (livePlayer != null) {
            livePlayer.close();
        }
        if (volumePanel != null) {
            volumePanel.close();
        }
        super.dispose();
    }

    private void signOut() {
        try {
            toggle.accept(false);
            WorkMode.leave();
            LoginDialog.logout();
            api.disconnect();
            profilePanel.reset();
            devicesPanel.reset();
            playersPanel.reset();
            livePlayer.showState(null);
            for (JDialog dialog :
                    new JDialog[] {settingsDialog, accountDialog, devicesDialog, localDialog}) {
                if (dialog != null) {
                    dialog.setVisible(false);
                }
            }
            setVisible(false);
            Thread login =
                    new Thread(
                            () -> {
                                try {
                                    if (!LoginDialog.authenticate(api)) {
                                        AppLifecycle.exit(0);
                                        return;
                                    }
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                toggle.accept(ControlMode.ready(api));
                                                open();
                                            });
                                } catch (Exception ex) {
                                    SwingUtilities.invokeLater(
                                            () -> {
                                                message(
                                                        "Não foi possível abrir o login: "
                                                                + ex.getMessage(),
                                                        true);
                                                setVisible(true);
                                            });
                                }
                            },
                            "knoob-sign-out");
            login.setDaemon(true);
            login.start();
        } catch (Exception ex) {
            message("Não foi possível sair: " + ex.getMessage(), true);
        }
    }

    private void openSpotify() {
        try {
            SpotifyClient.open();
        } catch (Exception ex) {
            message(ex.getMessage(), true);
        }
    }

    private static JLabel label(String text, int size, Color color) {
        JLabel result = new JLabel(text);
        result.setFont(new Font("Segoe UI", size >= 24 ? Font.BOLD : Font.PLAIN, size));
        result.setForeground(color);
        result.setAlignmentX(Component.LEFT_ALIGNMENT);
        return result;
    }

    private static JPanel transparent() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static JPanel card() {
        JPanel p =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(new Color(0, 0, 0, 45));
                        g.fillRoundRect(0, 3, getWidth(), getHeight() - 3, 24, 24);
                        g.setColor(Appearance.mix(TEXT, BG, .055));
                        g.fillRoundRect(0, 0, getWidth(), getHeight() - 2, 20, 20);
                        g.setColor(Appearance.mix(TEXT, BG, .13));
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 3, 20, 20);
                        g.dispose();
                    }
                };
        p.setOpaque(false);
        p.setBackground(CARD);
        p.setBorder(new EmptyBorder(18, 20, 18, 20));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static void styleCombo(JComboBox<Integer> combo, String suffix) {
        combo.setFont(new Font("Segoe UI", Font.BOLD, 14));
        combo.setBackground(new Color(35, 35, 35));
        combo.setForeground(TEXT);
        combo.setPreferredSize(new Dimension(140, 40));
        combo.setMaximumSize(new Dimension(160, 40));
        combo.setUI(
                new BasicComboBoxUI() {
                    protected JButton createArrowButton() {
                        JButton arrow = new JButton("⌄");
                        arrow.setBackground(new Color(35, 35, 35));
                        arrow.setForeground(TEXT);
                        arrow.setBorder(new EmptyBorder(0, 8, 0, 8));
                        arrow.setFocusPainted(false);
                        return arrow;
                    }
                });
        combo.setRenderer(
                (list, value, index, selected, focus) -> {
                    JLabel text = label(value + suffix, 14, TEXT);
                    text.setFont(text.getFont().deriveFont(14f * KnobSettings.fontScale() / 100));
                    text.setOpaque(true);
                    text.setBackground(
                            selected ? Appearance.mix(GREEN, CARD, .2) : CARD.brighter());
                    text.setBorder(new EmptyBorder(9, 12, 9, 12));
                    return text;
                });
    }

    private static JButton button(String title, Runnable action, boolean primary) {
        JButton b =
                new JButton(title) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color fill = primary ? GREEN : CARD.brighter();
                        if (getModel().isRollover()) {
                            fill = fill.brighter();
                        }
                        if (getModel().isPressed()) {
                            fill = fill.darker();
                        }
                        g.setColor(fill);
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                        if (!primary) {
                            g.setColor(Appearance.mix(TEXT, BG, .16));
                            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                        }
                        if (hasFocus()) {
                            g.setColor(GREEN);
                            g.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, 10, 10);
                        }
                        g.dispose();
                        super.paintComponent(graphics);
                    }
                };
        b.setContentAreaFilled(false);
        b.setOpaque(false);
        b.setFont(new Font("Segoe UI", Font.BOLD, 13));
        b.setForeground(primary ? Color.BLACK : TEXT);
        b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(12, 16, 12, 16));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        return b;
    }

    private static JButton navButton(String title, boolean primary, Runnable action) {
        JButton item =
                new JButton(title) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (primary || getModel().isRollover() || hasFocus()) {
                            g.setColor(
                                    Appearance.mix(
                                            primary ? GREEN : TEXT, BG, primary ? .12 : .07));
                            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                        }
                        if (primary) {
                            g.setColor(GREEN);
                            g.fillRoundRect(0, 12, 3, getHeight() - 24, 3, 3);
                        }
                        g.dispose();
                        super.paintComponent(graphics);
                    }
                };
        item.setContentAreaFilled(false);
        item.setOpaque(false);
        item.setFocusPainted(false);
        item.setForeground(primary ? GREEN : TEXT);
        item.setFont(new Font("Segoe UI", Font.BOLD, 13));
        item.setBorder(new EmptyBorder(12, 12, 12, 8));
        item.setIcon(navigationIcon(title));
        item.setIconTextGap(10);
        item.setToolTipText(title);
        item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        item.addActionListener(e -> action.run());
        item.setAlignmentX(Component.LEFT_ALIGNMENT);
        item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        item.setHorizontalAlignment(SwingConstants.LEFT);
        return item;
    }

    private static Icon navigationIcon(String title) {
        return new Icon() {
            public int getIconWidth() {
                return 16;
            }

            public int getIconHeight() {
                return 16;
            }

            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.translate(x, y);
                g.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(c.getForeground());
                g.setStroke(new BasicStroke(1.4f));
                switch (title) {
                    case "Painel" -> {
                        for (int row = 0; row < 2; row++) {
                            for (int col = 0; col < 2; col++) {
                                g.drawRoundRect(1 + col * 8, 1 + row * 8, 5, 5, 2, 2);
                            }
                        }
                    }
                    case "Sua conta" -> {
                        g.drawOval(5, 1, 6, 6);
                        g.drawArc(2, 9, 12, 10, 0, 180);
                    }
                    case "Seus ajustes" -> {
                        for (int row = 0; row < 3; row++) {
                            int yy = 3 + row * 5;
                            g.drawLine(1, yy, 15, yy);
                            g.fillOval(row == 1 ? 9 : 4, yy - 2, 4, 4);
                        }
                    }
                    case "Players e aparelhos" -> {
                        g.drawRoundRect(1, 2, 14, 10, 2, 2);
                        g.drawLine(8, 12, 8, 15);
                        g.drawLine(5, 15, 11, 15);
                    }
                    default -> {
                        g.drawOval(1, 1, 14, 14);
                        g.drawPolyline(new int[] {4, 7, 12}, new int[] {8, 11, 5}, 3);
                    }
                }
                g.dispose();
            }
        };
    }

    private static void jumpTo(JComponent target, ResponsiveSurface surface, JScrollPane scroll) {
        Point point = SwingUtilities.convertPoint(target, 0, 0, surface);
        int max = Math.max(0, surface.getHeight() - scroll.getViewport().getHeight());
        scroll.getViewport()
                .setViewPosition(new Point(0, Math.min(max, Math.max(0, point.y - 18))));
    }

    private static Icon mediaIcon(int type) {
        return new Icon() {
            public int getIconWidth() {
                return 19;
            }

            public int getIconHeight() {
                return 16;
            }

            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.translate(x, y);
                g.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(component.getForeground());
                if (type == 1) {
                    g.fillRoundRect(2, 2, 4, 12, 2, 2);
                    g.fillRoundRect(9, 2, 4, 12, 2, 2);
                } else {
                    if (type == 0) {
                        g.translate(18, 0);
                        g.scale(-1, 1);
                    }
                    g.fillPolygon(new int[] {2, 2, 12}, new int[] {2, 14, 8}, 3);
                    g.fillRoundRect(13, 2, 3, 12, 1, 1);
                }
                g.dispose();
            }
        };
    }

    void open() {
        profilePanel.load();
        syncControls();
        setVisible(true);
        WindowPresentation.show(this);
        refreshPlayer();
    }

    void syncControls() {
        syncing = true;
        boolean on = hook != null && hook.isEnabled();
        enabled.setSelected(on);
        hookStatus.setText(on ? "● Controle ativo" : "○ Controle desativado");
        steps.setSelectedItem(currentStep.getAsInt());
        intervals.setSelectedItem(ClickSequence.intervalMs());
        clickHint.setText(
                "Cliques: até "
                        + ClickSequence.intervalMs()
                        + " ms entre toques. Volume: sem espera artificial.");
        boolean linked = api.connected();
        accountNotice.setText(
                ControlMode.local()
                        ? (linked
                                ? "Modo gratuito • perfil Spotify vinculado"
                                : "Modo gratuito • perfil Spotify opcional")
                        : (linked ? "Conta já vinculada" : "Sua conta ainda não está vinculada"));
        if (musicTabs != null) {
            musicTabs.setEnabledAt(1, !ControlMode.local());
        }
        if (premiumPlayer != null) {
            premiumPlayer.setVisible(!ControlMode.local());
            localPage.setVisible(ControlMode.local());
            for (AbstractButton button : remoteButtons) {
                button.setEnabled(!ControlMode.local());
            }
        }
        ((CardLayout) accountActions.getLayout())
                .show(accountActions, linked ? "linked" : "connect");
        connectButton.setText(
                ControlMode.local() ? "Vincular foto Spotify (opcional)" : "Conectar conta");
        headlineTitle.setText(
                ControlMode.local() ? "Seu computador. Seu controle." : "Seu espaço de música.");
        if (ControlMode.local()) {
            livePlayer.showState(null);
        }
        refreshIdentity();
        syncing = false;
        if (volumePanel != null) {
            volumePanel.refresh();
        }
    }

    void reauthorizeSpotify() {
        connectButton.doClick();
    }

    void chooseWorkPlaylist() {
        new WorkPlaylistPanel(this, api, requests).choose();
    }

    void workEntered() {
        SwingUtilities.invokeLater(() -> WorkMode.request(api));
    }

    void musicReturned() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::musicReturned);
            return;
        }
        if (AppAccess.active() && Main.activeControlProfile().equals("Música")) {
            playlistRecovery.returnedToMusic(this, api, requests);
        }
    }

    void choosePlaylist() {
        showPlaylists(false);
    }

    void recoverPlaylist() {
        showPlaylists(true);
    }

    private void showPlaylists(boolean recovery) {
        if (!AppAccess.active() || ControlMode.local() || !api.connected()) {
            message("Conecte sua conta Spotify no modo Premium para escolher uma playlist.", true);
            return;
        }
        playlistRecovery.offer(this, api, requests, recovery);
    }

    void message(String text, boolean error) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> message(text, error));
            return;
        }
        status.setForeground(error ? new Color(255, 163, 133) : MUTED);
        status.setText(
                "<html><div style='width:320px'>"
                        + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        + "</div></html>");
        syncControls();
    }

    private void action(String pending, Main.Action action, String success) {
        action(requests, pending, action, success);
    }

    private void action(
            ExecutorService channel, String pending, Main.Action action, String success) {
        message(pending, false);
        if (!AppAccess.active()) {
            message("Entre no aplicativo para continuar.", true);
            return;
        }
        long ticket = AppAccess.ticket();
        channel.submit(
                () -> {
                    try {
                        AppAccess.require(ticket);
                        action.run();
                        message(success, false);
                        refreshPlayer();
                    } catch (Exception ex) {
                        System.err.println(ex.getMessage());
                        message(ex.getMessage(), true);
                    }
                });
    }

    private void refreshStatus() {
        message("Verificando conexão…", false);
        requests.submit(
                () -> {
                    try {
                        message(
                                ControlMode.local()
                                        ? "Modo local disponível sem internet. Configure sua janela e ações em Controles locais."
                                        : api.status(),
                                false);
                    } catch (Exception ex) {
                        System.err.println(ex.getMessage());
                        message(ex.getMessage(), true);
                    }
                });
    }

    static void preview() throws Exception {
        ThemePalette.verify();
        WindowChrome.verify();
        KnobSettings.load();
        AppearanceEditor.preview();
        ExecutorService requests = Executors.newSingleThreadExecutor();
        Path temporaryFolder = java.nio.file.Files.createTempDirectory("knob-ui-preview-");
        try {
            for (boolean local : new boolean[] {false, true}) {
                ControlMode.restore(local ? "Local: preview" : "Premium: preview");
                for (boolean linked : new boolean[] {false, true}) {
                    Path configuration =
                            temporaryFolder.resolve(
                                    "account-" + local + "-" + linked + ".properties");
                    if (linked) {
                        java.util.Properties fake = new java.util.Properties();
                        fake.setProperty("refresh_token", "preview-only");
                        try (var out = java.nio.file.Files.newOutputStream(configuration)) {
                            fake.store(out, "preview");
                        }
                    }
                    SpotifyApi api = new SpotifyApi(configuration);
                    SwingUtilities.invokeAndWait(
                            () -> {
                                ControlPanel panel =
                                        new ControlPanel(
                                                api, null, requests, requests, () -> {}, () -> {},
                                                v -> {}, v -> {}, () -> 2);
                                try {
                                    if (panel.connectButton.isVisible() == linked) {
                                        throw new AssertionError(
                                                "Botão de conexão visível no estado incorreto");
                                    }
                                    panel.livePlayer.showState(
                                            new SpotifyApi.NowPlaying(
                                                    "Sua música no Spotify",
                                                    "Nome do artista",
                                                    "",
                                                    "",
                                                    "Seu celular",
                                                    true,
                                                    75000,
                                                    210000,
                                                    55,
                                                    true,
                                                    System.nanoTime()));
                                    BufferedImage avatarFixture =
                                            new BufferedImage(96, 96, BufferedImage.TYPE_INT_RGB);
                                    Graphics2D ag = avatarFixture.createGraphics();
                                    ag.setColor(new Color(44, 170, 100));
                                    ag.fillRect(0, 0, 96, 96);
                                    ag.setColor(Color.WHITE);
                                    ag.fillOval(30, 14, 36, 36);
                                    ag.fillOval(16, 52, 64, 65);
                                    ag.dispose();
                                    if (linked) {
                                        panel.profilePanel.showProfile(
                                                new SpotifyApi.Profile(
                                                        "Perfil de demonstração",
                                                        local ? "free" : "premium",
                                                        "",
                                                        "https://open.spotify.com/user/fixture"),
                                                avatarFixture);
                                    }
                                    panel.addNotify();
                                    panel.validate();
                                    panel.volumePanel.verifyLayout();
                                    if (!BorderLayout.EAST.equals(
                                            ((BorderLayout) panel.playbackRow.getLayout())
                                                    .getConstraints(
                                                            panel.volumePanel.getParent()))) {
                                        throw new AssertionError("Volume saiu da lateral");
                                    }
                                    BufferedImage image =
                                            new BufferedImage(
                                                    panel.getContentPane().getWidth(),
                                                    panel.getContentPane().getHeight(),
                                                    BufferedImage.TYPE_INT_RGB);
                                    Graphics2D graphics = image.createGraphics();
                                    panel.getContentPane().printAll(graphics);
                                    graphics.dispose();
                                    ImageIO.write(
                                            image,
                                            "png",
                                            Path.of(
                                                            local
                                                                    ? (linked
                                                                            ? "ui-preview-local-linked.png"
                                                                            : "ui-preview-local.png")
                                                                    : (linked
                                                                            ? "ui-preview-linked.png"
                                                                            : "ui-preview.png"))
                                                    .toFile());
                                    System.out.println(
                                            "Interface renderizada: "
                                                    + image.getWidth()
                                                    + "x"
                                                    + image.getHeight());
                                    if (local) {
                                        panel.playersPanel.showPlayers(
                                                java.util.List.of(
                                                        new LocalPlayers.Player(
                                                                new AudioSessions.Source(
                                                                        "fixture",
                                                                        42,
                                                                        "Spotify.exe",
                                                                        1,
                                                                        55,
                                                                        false),
                                                                new MediaBridge.Session(
                                                                        "00000000000000000000000000000000",
                                                                        "Spotify",
                                                                        "Sua música de demonstração",
                                                                        "Seu artista",
                                                                        true,
                                                                        true,
                                                                        true,
                                                                        true)),
                                                        new LocalPlayers.Player(
                                                                new AudioSessions.Source(
                                                                        "browser",
                                                                        44,
                                                                        "chrome.exe",
                                                                        1,
                                                                        65,
                                                                        false),
                                                                new MediaBridge.Session(
                                                                        "11111111111111111111111111111111",
                                                                        "Chrome",
                                                                        "Música no navegador",
                                                                        "Outro artista",
                                                                        true,
                                                                        true,
                                                                        false,
                                                                        false))));
                                        panel.localDialog.addNotify();
                                        panel.localDialog.validate();
                                        BufferedImage localImage =
                                                new BufferedImage(
                                                        panel.localDialog
                                                                .getContentPane()
                                                                .getWidth(),
                                                        panel.localDialog
                                                                .getContentPane()
                                                                .getHeight(),
                                                        BufferedImage.TYPE_INT_RGB);
                                        Graphics2D lg = localImage.createGraphics();
                                        panel.localDialog.getContentPane().printAll(lg);
                                        lg.dispose();
                                        ImageIO.write(
                                                localImage,
                                                "png",
                                                Path.of("ui-preview-local-settings.png").toFile());
                                    }
                                    if (linked && !local) {
                                        panel.devicesPanel.showDevices(
                                                java.util.List.of(
                                                        new SpotifyApi.Device(
                                                                "pc",
                                                                "Seu computador",
                                                                "Computer",
                                                                false,
                                                                false,
                                                                true,
                                                                55),
                                                        new SpotifyApi.Device(
                                                                "phone",
                                                                "Seu celular",
                                                                "Smartphone",
                                                                true,
                                                                false,
                                                                false,
                                                                null)));
                                        panel.musicTabs.setSelectedIndex(1);
                                        panel.devicesDialog.addNotify();
                                        panel.devicesDialog.validate();
                                        BufferedImage deviceImage =
                                                new BufferedImage(
                                                        panel.devicesDialog
                                                                .getContentPane()
                                                                .getWidth(),
                                                        panel.devicesDialog
                                                                .getContentPane()
                                                                .getHeight(),
                                                        BufferedImage.TYPE_INT_RGB);
                                        Graphics2D dg = deviceImage.createGraphics();
                                        panel.devicesDialog.getContentPane().printAll(dg);
                                        dg.dispose();
                                        ImageIO.write(
                                                deviceImage,
                                                "png",
                                                Path.of("ui-preview-devices.png").toFile());
                                        panel.settingsDialog.addNotify();
                                        panel.settingsDialog.validate();
                                        BufferedImage settingsImage =
                                                new BufferedImage(
                                                        panel.settingsDialog
                                                                .getContentPane()
                                                                .getWidth(),
                                                        panel.settingsDialog
                                                                .getContentPane()
                                                                .getHeight(),
                                                        BufferedImage.TYPE_INT_RGB);
                                        Graphics2D settingsGraphics =
                                                settingsImage.createGraphics();
                                        panel.settingsDialog
                                                .getContentPane()
                                                .printAll(settingsGraphics);
                                        settingsGraphics.dispose();
                                        ImageIO.write(
                                                settingsImage,
                                                "png",
                                                Path.of("ui-preview-settings.png").toFile());
                                        panel.profilePanel.showProfile(
                                                new SpotifyApi.Profile(
                                                        "Seu nome no Spotify", "premium", "", ""),
                                                null);
                                        panel.accountDialog.addNotify();
                                        panel.accountDialog.validate();
                                        BufferedImage accountImage =
                                                new BufferedImage(
                                                        panel.accountDialog
                                                                .getContentPane()
                                                                .getWidth(),
                                                        panel.accountDialog
                                                                .getContentPane()
                                                                .getHeight(),
                                                        BufferedImage.TYPE_INT_RGB);
                                        Graphics2D accountGraphics = accountImage.createGraphics();
                                        panel.accountDialog
                                                .getContentPane()
                                                .printAll(accountGraphics);
                                        accountGraphics.dispose();
                                        ImageIO.write(
                                                accountImage,
                                                "png",
                                                Path.of("ui-preview-account.png").toFile());
                                        panel.setSize(1440, 900);
                                        panel.validate();
                                        BufferedImage large =
                                                new BufferedImage(
                                                        panel.getContentPane().getWidth(),
                                                        panel.getContentPane().getHeight(),
                                                        BufferedImage.TYPE_INT_RGB);
                                        Graphics2D largeGraphics = large.createGraphics();
                                        panel.getContentPane().printAll(largeGraphics);
                                        largeGraphics.dispose();
                                        ImageIO.write(
                                                large,
                                                "png",
                                                Path.of("ui-preview-fullscreen.png").toFile());
                                        panel.setSize(780, 560);
                                        panel.validate();
                                        JScrollPane scroll = panel.mainScroll;
                                        if (!scroll.getVerticalScrollBar().isVisible()) {
                                            throw new AssertionError(
                                                    "Janela baixa não oferece rolagem");
                                        }
                                        System.out.println(
                                                "Layout amplo e rolagem em janela baixa verificados.");
                                    }
                                } catch (Exception ex) {
                                    throw new RuntimeException(ex);
                                } finally {
                                    panel.dispose();
                                }
                            });
                }
            }
        } finally {
            ControlMode.restore("Premium: preview");
            requests.shutdownNow();
            try (var files = java.nio.file.Files.list(temporaryFolder)) {
                for (Path file : files.toList()) {
                    java.nio.file.Files.deleteIfExists(file);
                }
            }
            java.nio.file.Files.deleteIfExists(temporaryFolder);
        }
    }
}

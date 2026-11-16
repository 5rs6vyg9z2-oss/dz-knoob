package pessoal.spotify;

import java.awt.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Editor de um perfil: editar não ativa nem altera outro perfil. */
final class ProfilesPanel extends JPanel {
    private final KeyboardHook hook;
    private final Runnable changed;
    private final JComboBox<String> names =
            new JComboBox<>(ControlProfiles.NAMES.toArray(String[]::new));
    private final ProfilePicker picker =
            new ProfilePicker(false, name -> names.setSelectedItem(name));
    private final JComboBox<ControlProfiles.Behavior> behavior =
            new JComboBox<>(ControlProfiles.Behavior.values());
    private final JTextField executable = new JTextField();
    private final JSpinner step = new JSpinner(new SpinnerNumberModel(2, 1, 10, 1));
    private final JSpinner interval = new JSpinner(new SpinnerNumberModel(350, 100, 800, 25));
    private final JCheckBox automatic = new JCheckBox("Ativar troca automática por aplicativo");
    private final WrappingLabel description = new WrappingLabel("", 13, UiKit.MUTED);
    private final WrappingLabel notice = new WrappingLabel("", 13, UiKit.GREEN);
    private final JLabel keys = UiKit.label("", 12, UiKit.GREEN);
    private KeyBindings draftKeys;
    private AppPresets presets;
    private InstalledGamesPanel installedGames;

    void followActive(String name) {
        if (!java.util.Objects.equals(names.getSelectedItem(), name)) {
            names.setSelectedItem(name);
        } else {
            picker.select(name);
        }
    }

    private JComponent workPlaylist;

    ProfilesPanel(KeyboardHook hook, Runnable changed) {
        this(hook, changed, null);
    }

    ProfilesPanel(KeyboardHook hook, Runnable changed, JComponent workPlaylist) {
        this.workPlaylist = workPlaylist;
        this.hook = hook;
        this.changed = changed;
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
        setLayout(new BorderLayout());
        JPanel card = UiKit.card();
        card.setLayout(new GridBagLayout());
        add(card);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.gridy = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(0, 0, 12, 0);
        card.add(UiKit.label("Seu controle, em cada momento.", 22, UiKit.WHITE), g);
        g.gridy++;
        WrappingLabel intro =
                new WrappingLabel(
                        "Escolha um perfil, ajuste o comportamento e salve. Ativar aplica o perfil; trocar o nome abaixo apenas abre sua configuração.",
                        13,
                        UiKit.MUTED);
        intro.wrapWidth(680);
        card.add(intro, g);
        g.gridy++;
        card.add(field("ESCOLHA SEU PERFIL", picker), g);
        g.gridy++;
        card.add(field("O QUE O BOTÃO FAZ", new BehaviorPicker(behavior)), g);
        g.gridy++;
        description.wrapWidth(680);
        card.add(description, g);
        g.gridy++;
        if (workPlaylist != null) {
            card.add(workPlaylist, g);
            g.gridy++;
        }
        JPanel precision = UiKit.clear();
        precision.setLayout(new GridLayout(1, 2, 16, 0));
        precision.add(new PrecisionCard("Volume por giro", true, step));
        precision.add(new PrecisionCard("Intervalo entre toques", false, interval));
        card.add(precision, g);
        g.gridy++;
        WrappingLabel timing =
                new WrappingLabel(
                        "1% permite ajustes suaves; 10% muda o volume mais rapidamente. O tempo entre toques reconhece cliques duplos e triplos e não atrasa o giro. Segure: Música → Jogos (1,2 s) → Trabalho (2,4 s). Na próxima pressão: Trabalho → Jogos → Música. O Não perturbe ativa em Trabalho e desativa ao sair, sem abrir Configurações.",
                        12, UiKit.MUTED);
        timing.wrapWidth(680);
        card.add(timing, g);
        g.gridy++;
        presets =
                new AppPresets(
                        preset -> {
                            executable.setText(preset.executable());
                            behavior.setSelectedItem(
                                    preset.executable().equalsIgnoreCase("spotify.exe")
                                            ? ControlProfiles.Behavior.MUSIC
                                            : ControlProfiles.Behavior.APP_AUDIO);
                            notice.setText(
                                    "Aplicativo preenchido. Clique em Salvar perfil para confirmar.");
                        });
        presets.setPreferredSize(new Dimension(620, 218));
        presets.setMinimumSize(new Dimension(480, 218));
        card.add(field("APLICATIVOS PRONTOS · ESCOLHA PARA ASSOCIAR", presets), g);
        g.gridy++;
        installedGames =
                new InstalledGamesPanel(
                        exe -> {
                            executable.setText(exe);
                            behavior.setSelectedItem(ControlProfiles.Behavior.APP_AUDIO);
                            notice.setText(
                                    "Jogo escolhido. Salve e ative o perfil para controlar seu áudio.");
                        });
        card.add(installedGames, g);
        g.gridy++;
        executable
                .getDocument()
                .addDocumentListener(
                        new javax.swing.event.DocumentListener() {
                            private void sync() {
                                presets.select(executable.getText().strip());
                            }

                            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                                sync();
                            }

                            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                                sync();
                            }

                            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                                sync();
                            }
                        });
        JPanel app = UiKit.clear();
        app.setLayout(new BorderLayout(10, 0));
        app.add(executable, BorderLayout.CENTER);
        app.add(
                UiKit.button("Buscar no computador…", false, this::pickExecutable),
                BorderLayout.EAST);
        card.add(field("OUTRO APLICATIVO · NOME DO ARQUIVO .EXE", app), g);
        g.gridy++;
        WrappingLabel association =
                new WrappingLabel(
                        "Use um nome como spotify.exe ou discord.exe, ou escolha o arquivo do aplicativo. No comportamento Aplicativo, o giro ajusta somente o áudio desse programa. Abra-o para disponibilizar sua sessão de áudio.",
                        12,
                        UiKit.MUTED);
        association.wrapWidth(680);
        card.add(association, g);
        g.gridy++;
        automatic.setOpaque(false);
        automatic.setForeground(UiKit.WHITE);
        card.add(automatic, g);
        g.gridy++;
        WrappingLabel fallback =
                new WrappingLabel(
                        "Com a troca automática ativa, aplicativos associados usam seus próprios perfis. Nos demais, vale o perfil ativado manualmente. A opção é aplicada ao salvar.",
                        12,
                        UiKit.MUTED);
        fallback.wrapWidth(680);
        card.add(fallback, g);
        g.gridy++;
        keys.putClientProperty("html.disable", Boolean.TRUE);
        card.add(keys, g);
        g.gridy++;
        JPanel actions = UiKit.clear();
        actions.setLayout(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(UiKit.button("Salvar perfil", true, () -> save(false)));
        actions.add(UiKit.button("Salvar e ativar", false, () -> save(true)));
        JButton importKeys =
                UiKit.button(
                        "Copiar botões atuais",
                        false,
                        () -> {
                            draftKeys = hook == null ? KnobSettings.bindings() : hook.bindings();
                            showKeys();
                            notice.setText(
                                    "Botões copiados para este rascunho. Clique em Salvar perfil para confirmar.");
                        });
        actions.add(importKeys);
        card.add(actions, g);
        g.gridy++;
        notice.wrapWidth(680);
        card.add(notice, g);
        style(names);
        style(behavior);
        style(executable);
        style(step);
        style(interval);
        names.setSelectedItem(ControlProfiles.active());
        names.addActionListener(e -> loadDraft());
        behavior.addActionListener(e -> describe());
        loadDraft();
        addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        int width = Math.max(260, getWidth() - 48);
                        for (WrappingLabel label :
                                new WrappingLabel[] {
                                    intro, description, timing, association, fallback, notice
                                }) {
                            label.wrapWidth(width);
                        }
                    }
                });
    }

    private JPanel field(String label, JComponent input) {
        JPanel panel = UiKit.clear();
        panel.setLayout(new BorderLayout(0, 7));
        panel.add(UiKit.label(label, 10, UiKit.MUTED), BorderLayout.NORTH);
        panel.add(input, BorderLayout.CENTER);
        input.getAccessibleContext().setAccessibleName(label);
        return panel;
    }

    private static void style(JComponent input) {
        input.setBackground(new Color(28, 28, 28));
        input.setForeground(UiKit.WHITE);
        input.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        input.setPreferredSize(new Dimension(240, 38));
        if (input instanceof JTextField text) {
            text.setCaretColor(UiKit.GREEN);
            text.setBorder(
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(new Color(65, 65, 65)),
                            new EmptyBorder(8, 10, 8, 10)));
        }
        if (input instanceof JSpinner spinner) {
            JFormattedTextField text =
                    ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
            text.setBackground(new Color(28, 28, 28));
            text.setForeground(UiKit.WHITE);
            text.setCaretColor(UiKit.GREEN);
        }
    }

    private void loadDraft() {
        String selectedMode = (String) names.getSelectedItem();
        Main.selectHoldMode(selectedMode);
        installedGames.setVisible("Jogos".equals(selectedMode));
        if (workPlaylist != null) {
            workPlaylist.setVisible("Trabalho".equals(selectedMode));
        }
        revalidate();
        picker.select((String) names.getSelectedItem());
        var profile = ControlProfiles.profile((String) names.getSelectedItem());
        draftKeys = profile.keys();
        step.setValue(profile.step());
        interval.setValue(profile.interval());
        executable.setText(profile.executable());
        behavior.setSelectedItem(profile.behavior());
        automatic.setSelected(ControlProfiles.automatic());
        showKeys();
        describe();
        notice.setText(
                ControlProfiles.configured((String) names.getSelectedItem())
                        ? "Configuração salva carregada. Edite e salve quando estiver pronto."
                        : "Este perfil ainda usa os padrões. Personalize e salve para começar.");
    }

    private void showKeys() {
        keys.setText(
                "Botões do perfil: "
                        + KeyBindings.name(draftKeys.up())
                        + "  /  "
                        + KeyBindings.name(draftKeys.down())
                        + "  /  "
                        + KeyBindings.name(draftKeys.playback()));
    }

    private void describe() {
        ControlProfiles.Behavior value = (ControlProfiles.Behavior) behavior.getSelectedItem();
        description.setText(
                switch (value) {
                    case MUSIC ->
                            "Giro: volume do player escolhido. 1 toque: pausar/retomar; 2: próxima faixa; 3: anterior. Spotify Premium autorizado mantém a API oficial.";
                    case APP_AUDIO ->
                            "Giro: áudio somente do aplicativo escolhido. Um toque pausa/retoma se houver controles de mídia; em jogos e Discord, silencia/reativa o áudio. Não altera o microfone.";
                    case PAGES ->
                            "Modo gratuito, com o aplicativo associado em foco. Giro: página acima/abaixo. 1 toque: próxima aba; 2 ou 3: aba anterior.";
                    case ZOOM ->
                            "Modo gratuito, com o aplicativo associado em foco. Giro: aumentar/diminuir zoom. 1 toque: próxima aba; 2 ou 3: aba anterior. O programa precisa aceitar esses atalhos.";
                });
        step.setEnabled(
                value == ControlProfiles.Behavior.MUSIC
                        || value == ControlProfiles.Behavior.APP_AUDIO);
    }

    private void save(boolean activate) {
        try {
            step.commitEdit();
            interval.commitEdit();
            String name = (String) names.getSelectedItem();
            var profile =
                    new ControlProfiles.Profile(
                            draftKeys,
                            (Integer) step.getValue(),
                            (Integer) interval.getValue(),
                            executable.getText().strip(),
                            (ControlProfiles.Behavior) behavior.getSelectedItem());
            ControlProfiles.save(name, profile, automatic.isSelected());
            if (activate) {
                Main.forceProfile(name);
            }
            changed.run();
            notice.setForeground(UiKit.GREEN);
            notice.setText(
                    activate
                            ? "Perfil salvo e ativado. O player escolhido foi mantido."
                            : "Perfil salvo. Se ele estiver em uso, os novos ajustes serão aplicados automaticamente.");
        } catch (Exception ex) {
            notice.setForeground(new Color(255, 163, 133));
            notice.setText(
                    ex.getMessage() == null
                            ? "Revise os valores antes de salvar."
                            : ex.getMessage());
        }
    }

    private void pickExecutable() {
        ExecutablePicker.choose(
                this,
                name -> {
                    executable.setText(name);
                    behavior.setSelectedItem(
                            name.equalsIgnoreCase("spotify.exe")
                                    ? ControlProfiles.Behavior.MUSIC
                                    : ControlProfiles.Behavior.APP_AUDIO);
                    notice.setText(
                            "Aplicativo escolhido. Salve o perfil para confirmar a associação.");
                });
    }
}

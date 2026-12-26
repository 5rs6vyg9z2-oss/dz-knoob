package pessoal.spotify;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Configura três sinais locais sem alterar os atalhos até a confirmação. */
final class KnobSetup {
    private static final String[] ACTIONS = {"Aumentar volume", "Diminuir volume", "Reprodução"};
    private static final String[] KNOB_STEPS = {
        "Gire o knob uma vez para aumentar o volume.",
        "Gire o knob uma vez para diminuir o volume.",
        "Aperte e solte o knob uma vez."
    };

    private final KeyboardHook hook;
    private final boolean firstLaunch;
    private final JDialog dialog;
    private final JPanel body = UiKit.clear();
    private final JLabel title = UiKit.label("", 23, UiKit.WHITE);
    private final JLabel instructions = UiKit.label("", 14, UiKit.WHITE);
    private final JLabel feedback = UiKit.label("", 13, UiKit.GREEN);
    private final JPanel buttons = UiKit.clear();
    private final int[] selected = new int[3];
    private final Timer timeout;
    private int step;
    private int attempt;
    private boolean listening;
    private boolean useKnob;
    private boolean openPlayers;

    KnobSetup(Window owner, KeyboardHook hook, boolean firstLaunch) {
        this.hook = hook;
        this.firstLaunch = firstLaunch;
        dialog =
                new JDialog(
                        owner, "Configurar knob ou atalhos", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(
                new WindowAdapter() {
                    @Override
                    public void windowClosed(WindowEvent event) {
                        stopListening();
                    }
                });
        timeout =
                new Timer(
                        12000,
                        e -> {
                            stopListening();
                            prompt("Não reconhecemos o sinal. Tente de novo ou escolha teclas.");
                        });
        timeout.setRepeats(false);
        body.setLayout(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(22, 22, 22, 22));
        JPanel details = UiKit.clear();
        details.setLayout(new BorderLayout(0, 12));
        details.add(instructions, BorderLayout.CENTER);
        details.add(feedback, BorderLayout.SOUTH);
        body.add(title, BorderLayout.NORTH);
        body.add(details, BorderLayout.CENTER);
        buttons.setLayout(new FlowLayout(FlowLayout.LEFT, 8, 5));
        body.add(buttons, BorderLayout.SOUTH);
        JPanel background = new JPanel(new BorderLayout());
        background.setBackground(UiKit.bg());
        background.add(body);
        dialog.setContentPane(background);
        DialogStyle.install(dialog, "Configurar knob ou atalhos", true);
        intro();
        dialog.setSize(620, 330);
        dialog.setLocationRelativeTo(owner);
    }

    static boolean completed() {
        return Files.isRegularFile(marker(), LinkOption.NOFOLLOW_LINKS);
    }

    private static Path marker() {
        return AppPaths.config("knob-setup.done");
    }

    boolean showGuide() {
        try {
            dialog.setVisible(true);
            return openPlayers;
        } finally {
            stopListening();
        }
    }

    void showGuide(Runnable choosePlayer) {
        // O primeiro uso não pode manter Main.start esperando o assistente terminar.
        dialog.setModalityType(Dialog.ModalityType.MODELESS);
        dialog.addWindowListener(
                new WindowAdapter() {
                    @Override
                    public void windowClosed(WindowEvent event) {
                        if (openPlayers) {
                            choosePlayer.run();
                        }
                    }
                });
        dialog.setVisible(true);
        WindowPresentation.show(dialog);
    }

    private void intro() {
        page(
                "Como você quer controlar o áudio?",
                "Se o teclado tem um botão giratório de volume, gire e aperte quando o assistente pedir. "
                        + "Se não tem, você pode escolher três teclas que costuma usar pouco.",
                "");
        action("Testar meu knob", true, () -> begin(true));
        action("Meu teclado não tem knob", false, () -> begin(false));
        action(firstLaunch ? "Pular" : "Cancelar", false, this::skip);
    }

    private void begin(boolean knob) {
        useKnob = knob;
        step = 0;
        prompt("");
        if (knob) {
            listen();
        }
    }

    private void prompt(String message) {
        String directions =
                useKnob
                        ? KNOB_STEPS[step]
                        : "Escolha uma tecla pouco usada. Exemplos: Scroll Lock, F9 ou F10 se estiverem livres. "
                                + "Evite teclas que você usa para digitar, jogar ou acionar outros atalhos.";
        page((step + 1) + "/3 · " + ACTIONS[step], directions, message);
        action("Capturar sinal", true, this::listen);
        action(
                useKnob ? "Usar teclas" : "Voltar",
                false,
                useKnob ? () -> begin(false) : this::intro);
        action(firstLaunch ? "Pular" : "Cancelar", false, this::skip);
    }

    private void listen() {
        if (hook.isCapturing()) {
            feedback.setText("Já há outra captura em andamento. Termine-a antes de tentar.");
            return;
        }
        listening = true;
        int currentAttempt = ++attempt;
        page(
                (step + 1) + "/3 · " + ACTIONS[step],
                (useKnob ? KNOB_STEPS[step] : "Pressione e solte a tecla escolhida.")
                        + " Você tem 12 segundos. Esc cancela a captura.",
                "Aguardando sinal do teclado…");
        action(
                "Cancelar captura",
                false,
                () -> {
                    stopListening();
                    prompt("Captura cancelada.");
                });
        hook.capture(key -> SwingUtilities.invokeLater(() -> accept(currentAttempt, key)));
        timeout.restart();
    }

    private void stopListening() {
        timeout.stop();
        if (listening) {
            listening = false;
            attempt++;
            hook.cancelCapture();
        }
    }

    private void accept(int currentAttempt, int key) {
        if (!listening || currentAttempt != attempt || !dialog.isShowing()) {
            return;
        }
        listening = false;
        timeout.stop();
        if (key < 0) {
            prompt("Captura cancelada.");
            return;
        }
        if (!KeyBindings.allowed(key) || KeyBindings.mouse(key)) {
            prompt("Esse sinal não é uma tecla compatível. Escolha outra.");
            return;
        }
        for (int i = 0; i < step; i++) {
            if (selected[i] == key) {
                prompt("O mesmo sinal já está em outra função. Tente outro botão.");
                return;
            }
        }
        selected[step++] = key;
        if (step == selected.length) {
            review();
        } else {
            prompt("Reconhecido: " + KeyBindings.name(key));
        }
    }

    private void review() {
        page(
                "Confira seus controles",
                "Volume +: "
                        + KeyBindings.name(selected[0])
                        + "  •  Volume −: "
                        + KeyBindings.name(selected[1])
                        + "  •  Reprodução: "
                        + KeyBindings.name(selected[2])
                        + ". Um toque pausa ou retoma; dois avançam e três voltam no modo Música.",
                "");
        action("Salvar controles", true, this::save);
        action("Refazer", false, this::intro);
        action(firstLaunch ? "Pular" : "Cancelar", false, this::skip);
    }

    private void save() {
        try {
            KeyBindings keys = new KeyBindings(selected[0], selected[1], selected[2]);
            String profileName = ControlProfiles.active();
            if (ControlProfiles.configured(profileName)) {
                ControlProfiles.Profile profile = ControlProfiles.profile(profileName);
                ControlProfiles.save(
                        profileName,
                        new ControlProfiles.Profile(
                                keys,
                                profile.step(),
                                profile.interval(),
                                profile.executable(),
                                profile.behavior()),
                        ControlProfiles.automatic());
            } else {
                KnobSettings.bindings(keys);
            }
            hook.bindings(keys);
        } catch (Exception ex) {
            feedback.setText("Não foi possível salvar. Seus controles anteriores foram mantidos.");
            return;
        }
        String notice = "Você pode refazer esta configuração em Seus ajustes.";
        try {
            if (!completed()) {
                finishFirstLaunch();
            }
        } catch (java.io.IOException ex) {
            notice = "Não foi possível registrar a conclusão. O assistente pode abrir de novo.";
        }
        page(
                "Controles salvos",
                "Abra Players e aparelhos, escolha o player e toque uma faixa. No modo Música, "
                        + "gire ou use suas teclas para mudar o volume e dê um toque para pausar ou retomar.",
                notice);
        action(
                "Escolher player e testar",
                true,
                () -> {
                    openPlayers = true;
                    dialog.dispose();
                });
        action("Concluir", false, dialog::dispose);
    }

    private void skip() {
        try {
            if (firstLaunch) {
                finishFirstLaunch();
            }
            dialog.dispose();
        } catch (Exception ex) {
            feedback.setText(
                    "Não foi possível lembrar sua escolha. Tente novamente ou feche a janela.");
        }
    }

    private void finishFirstLaunch() throws java.io.IOException {
        SecureFiles.write(marker(), new byte[] {1});
    }

    private void page(String heading, String text, String message) {
        title.setText(heading);
        instructions.setText("<html><div style='width:435px'>" + text + "</div></html>");
        feedback.setText(message);
        buttons.removeAll();
        buttons.revalidate();
        buttons.repaint();
    }

    private void action(String text, boolean primary, Runnable run) {
        buttons.add(UiKit.button(text, primary, run));
        buttons.revalidate();
        buttons.repaint();
    }
}

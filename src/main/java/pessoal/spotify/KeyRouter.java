package pessoal.spotify;

import java.util.concurrent.BlockingQueue;
import java.util.function.IntConsumer;

/** Encaminhamento testável, sem rede nem acesso ao Windows dentro do callback. */
final class KeyRouter {
    private volatile KeyBindings bindings;
    private volatile boolean enabled;
    private final BlockingQueue<Integer> commands;
    private IntConsumer capture;
    private int capturedKey = -1;
    private boolean playbackDown;
    private long playbackStarted;
    private boolean held;
    private int holdStage;
    private int pressedPlaybackKey = -1;
    static final long HOLD_NANOS = 1_200_000_000L;

    synchronized void checkHold() {
        checkHold(System.nanoTime());
    }

    synchronized void checkHold(long now) {
        if (!enabled || capture != null || !playbackDown) {
            return;
        }
        if (holdStage == 0 && now - playbackStarted >= HOLD_NANOS) {
            held = true;
            holdStage = 1;
            commands.offer(2);
        }
        if (holdStage == 1 && now - playbackStarted >= HOLD_NANOS * 2) {
            holdStage = 2;
            commands.offer(3);
        }
    }

    KeyRouter(BlockingQueue<Integer> commands, KeyBindings bindings, boolean enabled) {
        this.commands = commands;
        this.bindings = bindings;
        this.enabled = enabled;
    }

    KeyBindings bindings() {
        return bindings;
    }

    synchronized void bindings(KeyBindings value) {
        bindings = value;
        commands.removeIf(command -> command == 0 || command == 1 || command == -1);
    }

    synchronized void enabled(boolean value) {
        enabled = value;
        playbackDown = false;
        commands.clear();
    }

    boolean enabled() {
        return enabled;
    }

    synchronized boolean capturing() {
        return capture != null;
    }

    synchronized void capture(IntConsumer result) {
        capture = result;
        capturedKey = -1;
        playbackDown = false;
        commands.clear();
    }

    synchronized void cancelCapture() {
        capture = null;
        capturedKey = -1;
        playbackDown = false;
    }

    synchronized boolean event(int key, boolean down) {
        return event(key, down, System.nanoTime());
    }

    synchronized boolean event(int key, boolean down, long now) {
        if (capture != null) {
            if (down && capturedKey == -1) {
                capturedKey = key;
            }
            if (!down && key == capturedKey) {
                IntConsumer result = capture;
                capture = null;
                capturedKey = -1;
                result.accept(key == 27 ? -1 : key);
            }
            return true;
        }
        if (!enabled) {
            return false;
        }
        if (key == bindings.playback() || playbackDown && key == pressedPlaybackKey) {
            if (down && !playbackDown) {
                playbackDown = true;
                pressedPlaybackKey = key;
                playbackStarted = now;
                held = false;
                holdStage = 0;
            }
            if (!down && playbackDown && key == pressedPlaybackKey) {
                checkHold(now);
                if (!held) {
                    commands.offer(0);
                    System.out.println(
                            "Botão do knob: pressão curta de "
                                    + Math.max(0, (now - playbackStarted) / 1_000_000)
                                    + " ms.");
                }
                playbackDown = false;
                pressedPlaybackKey = -1;
            }
            return true;
        }
        if (key == bindings.up() || key == bindings.down()) {
            if (down) {
                commands.offer(key == bindings.up() ? 1 : -1);
            }
            return true;
        }
        return false;
    }

    static void verify() {
        var queue = new java.util.concurrent.ArrayBlockingQueue<Integer>(20);
        KeyRouter router = new KeyRouter(queue, new KeyBindings(119, 120, 121), true);
        router.event(121, true);
        router.event(121, true);
        router.event(121, false);
        router.event(121, true);
        router.event(121, false);
        if (queue.size() != 2) {
            throw new AssertionError("Segurar tecla contou vários toques");
        }
        queue.clear();
        router.event(121, true, 0);
        router.checkHold(HOLD_NANOS - 1);
        if (!queue.isEmpty()) {
            throw new AssertionError("Troca antecipada");
        }
        router.checkHold(HOLD_NANOS);
        if (queue.poll() != 2) {
            throw new AssertionError("Jogos não reconhecido");
        }
        router.bindings(new KeyBindings(119, 120, 122));
        router.checkHold(HOLD_NANOS * 2 - 1);
        if (!queue.isEmpty()) {
            throw new AssertionError("Trabalho antecipado");
        }
        router.checkHold(HOLD_NANOS * 2);
        router.checkHold(HOLD_NANOS * 4);
        router.event(121, false, HOLD_NANOS * 4);
        if (queue.size() != 1 || queue.poll() != 3) {
            throw new AssertionError(
                    "Trabalho não reconhecido após troca de perfil, repetido ou contou clique curto");
        }
        router.bindings(new KeyBindings(119, 120, 121));
        router.event(121, true, 0);
        router.enabled(false);
        router.checkHold(HOLD_NANOS * 4);
        if (!queue.isEmpty()) {
            throw new AssertionError("Pressão sobreviveu à desativação");
        }
        router.enabled(true);
        router.event(119, true);
        router.event(120, true);
        if (queue.poll() != 1 || queue.poll() != -1) {
            throw new AssertionError("Volume personalizado incorreto");
        }
        if (router.event(65, true)) {
            throw new AssertionError("Tecla não configurada foi bloqueada");
        }
        router.enabled(false);
        final int[] captured = {0};
        router.capture(key -> captured[0] = key);
        router.event(122, true);
        router.event(122, true);
        if (captured[0] != 0) {
            throw new AssertionError("Captura não aguardou soltar a tecla");
        }
        router.event(122, false);
        if (captured[0] != 122 || !queue.isEmpty()) {
            throw new AssertionError("Captura acionou reprodução");
        }
        router.capture(key -> captured[0] = key);
        router.event(27, true);
        router.event(27, false);
        if (captured[0] != -1) {
            throw new AssertionError("Esc não cancelou captura");
        }
        try {
            new KeyBindings(119, 119, 121);
            throw new AssertionError("Teclas duplicadas aceitas");
        } catch (IllegalArgumentException expected) {
        }
        System.out.println(
                "Teclas personalizadas verificadas: roteamento, repetição, captura, cancelamento e conflitos.");
    }
}

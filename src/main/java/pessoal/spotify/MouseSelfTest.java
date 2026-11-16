package pessoal.spotify;

import java.util.concurrent.ArrayBlockingQueue;

final class MouseSelfTest {
    static void verify() {
        var queue = new ArrayBlockingQueue<Integer>(20);
        var router = new KeyRouter(queue, new KeyBindings(5, 6, 4), true);
        for (int message :
                new int[] {0x200, 0x201, 0x202, 0x203, 0x204, 0x205, 0x206, 0x20A, 0x20E}) {
            if (KeyboardHook.mouseButton(message, 0) != 0) {
                throw new AssertionError("Clique principal ou rolagem capturado");
            }
        }
        if (KeyboardHook.mouseButton(0x20B, 1 << 16) != 5
                || KeyboardHook.mouseButton(0x20C, 2 << 16) != 6
                || KeyboardHook.mouseButton(0x207, 0) != 4
                || KeyboardHook.mouseButton(0x20B, 3 << 16) != 0) {
            throw new AssertionError("Decodificação de botão incorreta");
        }
        router.event(5, true);
        router.event(5, false);
        router.event(6, true);
        router.event(6, false);
        router.event(4, true);
        router.event(4, true);
        router.event(4, false);
        if (queue.poll() != 1 || queue.poll() != -1 || queue.poll() != 0 || !queue.isEmpty()) {
            throw new AssertionError("Mouse acionou outra função ou repetiu toque");
        }
        router.enabled(false);
        if (router.event(5, true) || !queue.isEmpty()) {
            throw new AssertionError("Mouse bloqueado enquanto desativado");
        }
        int[] captured = {0};
        router.capture(key -> captured[0] = key);
        router.event(6, true);
        if (captured[0] != 0) {
            throw new AssertionError("Captura antes de soltar");
        }
        router.event(6, false);
        if (captured[0] != 6 || !queue.isEmpty()) {
            throw new AssertionError("Captura acionou controle");
        }
        router.capture(key -> captured[0] = key);
        router.event(27, true);
        router.event(27, false);
        if (captured[0] != -1) {
            throw new AssertionError("Escape não cancelou");
        }
        router.capture(key -> captured[0] = key);
        router.cancelCapture();
        if (router.event(4, true) || !queue.isEmpty()) {
            throw new AssertionError("Captura cancelada bloqueou mouse");
        }
        new KeyBindings(119, 5, 4);
        for (int forbidden : new int[] {1, 2, 3, 7, 27, 16, 17, 18}) {
            try {
                new KeyBindings(forbidden, 5, 6);
                throw new AssertionError("Botão reservado aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        System.out.println(
                "Mouse: botões central/laterais, teclas combinadas, captura, soltura, cancelamento e cliques/rolagem normais verificados.");
    }
}

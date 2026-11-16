package pessoal.spotify;

import java.awt.EventQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Encerramento nunca espera os hooks enquanto ocupa a thread da interface. */
final class AppLifecycle {
    private static final AtomicBoolean exiting = new AtomicBoolean();

    static void exit(int code) {
        if (!exiting.compareAndSet(false, true)) {
            return;
        }
        if (EventQueue.isDispatchThread()) {
            Thread worker = new Thread(() -> System.exit(code), "knoob-exit");
            worker.setDaemon(false);
            worker.start();
        } else {
            System.exit(code);
        }
    }
}

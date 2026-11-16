package pessoal.spotify;

/** Agrupa cliques sem executar pausa antes de reconhecer dois ou três cliques. */
final class ClickSequence {
    private static volatile int intervalMs = 350;

    static int intervalMs() {
        return intervalMs;
    }

    static void setIntervalMs(int value) {
        if (value < 100 || value > 800) {
            throw new IllegalArgumentException("Intervalo deve estar entre 100 e 800 ms.");
        }
        intervalMs = value;
    }

    private static long intervalNanos() {
        return intervalMs * 1_000_000L;
    }

    private int count;
    private long deadline;

    void click(long now) {
        count = Math.min(3, count + 1);
        deadline = count == 3 ? now : now + intervalNanos();
    }

    long remaining(long now) {
        return count == 0 ? Long.MAX_VALUE : Math.max(0, deadline - now);
    }

    int take(long now) {
        if (count == 0 || now < deadline) {
            return 0;
        }
        int result = count;
        clear();
        return result;
    }

    void clear() {
        count = 0;
        deadline = 0;
    }

    static void verify() {
        for (int clicks = 1; clicks <= 3; clicks++) {
            ClickSequence sequence = new ClickSequence();
            for (int i = 0; i < clicks; i++) {
                sequence.click(i * 100_000_000L);
            }
            if (clicks < 3
                    && sequence.take((clicks - 1) * 100_000_000L + intervalNanos() - 1) != 0) {
                throw new AssertionError("Comando executado antes do prazo");
            }
            if (sequence.take((clicks - 1) * 100_000_000L + (clicks == 3 ? 0 : intervalNanos()))
                    != clicks) {
                throw new AssertionError("Contagem incorreta");
            }
            if (sequence.take(Long.MAX_VALUE) != 0) {
                throw new AssertionError("Comando repetido");
            }
        }
        // Reproduz o clique duplo que era dividido pela janela anterior de 150 ms.
        ClickSequence naturalDouble = new ClickSequence();
        naturalDouble.click(0);
        if (naturalDouble.take(220_000_000L) != 0) {
            throw new AssertionError("Primeiro clique executado cedo demais");
        }
        naturalDouble.click(220_000_000L);
        if (naturalDouble.take(220_000_000L + intervalNanos()) != 2) {
            throw new AssertionError("Clique duplo com intervalo de 220 ms não reconhecido");
        }
        int previous = intervalMs();
        try {
            for (int interval : new int[] {150, 250, 350, 500}) {
                setIntervalMs(interval);
                ClickSequence configured = new ClickSequence();
                configured.click(0);
                if (configured.take(interval * 1_000_000L - 1) != 0
                        || configured.take(interval * 1_000_000L) != 1) {
                    throw new AssertionError("Intervalo configurado não respeitado");
                }
            }
        } finally {
            setIntervalMs(previous);
        }
        System.out.println("Cliques simples, duplos e triplos verificados.");
    }
}

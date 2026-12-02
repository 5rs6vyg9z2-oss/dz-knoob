package pessoal.spotify;

import java.util.concurrent.Executor;
import java.util.function.IntConsumer;

/** Só mantém um pedido de volume na fila; soma giros recebidos enquanto a API responde. */
final class CoalescedVolume {
    private final Executor executor;
    private final java.util.function.BiConsumer<Integer, Long> action;
    private final java.util.function.LongSupplier generation;
    private long pendingGeneration;
    private final java.util.function.LongSupplier context;
    private long pendingContext;
    private int pending;
    private boolean scheduled;

    CoalescedVolume(Executor executor, IntConsumer action) {
        this(executor, (change, epoch) -> action.accept(change), () -> 0);
    }

    CoalescedVolume(
            Executor executor,
            java.util.function.BiConsumer<Integer, Long> action,
            java.util.function.LongSupplier generation) {
        this(executor, action, generation, () -> 0);
    }

    CoalescedVolume(
            Executor executor,
            java.util.function.BiConsumer<Integer, Long> action,
            java.util.function.LongSupplier generation,
            java.util.function.LongSupplier context) {
        this.executor = executor;
        this.action = action;
        this.generation = generation;
        this.context = context;
    }

    synchronized void add(int delta) {
        long epoch = generation.getAsLong(), currentContext = context.getAsLong();
        if (epoch != pendingGeneration || currentContext != pendingContext) {
            pending = 0;
            pendingGeneration = epoch;
            pendingContext = currentContext;
        }
        pending += delta;
        if (!scheduled && pending != 0) {
            schedule();
        }
    }

    private void schedule() {
        scheduled = true;
        try {
            executor.execute(this::send);
        } catch (RuntimeException rejected) {
            scheduled = false;
            pending = 0;
            throw rejected;
        }
    }

    synchronized void clear() {
        pending = 0;
    }

    private void send() {
        int change;
        long epoch, expectedContext;
        synchronized (this) {
            change = pending;
            pending = 0;
            epoch = pendingGeneration;
            expectedContext = pendingContext;
        }
        try {
            if (change != 0
                    && epoch == generation.getAsLong()
                    && expectedContext == context.getAsLong()) {
                action.accept(change, epoch);
            }
        } finally {
            synchronized (this) {
                scheduled = false;
                // Vai para o fim da fila, permitindo que cliques já enfileirados sejam executados.
                if (pending != 0) {
                    schedule();
                }
            }
        }
    }

    static void verify() {
        java.util.ArrayDeque<Runnable> queue = new java.util.ArrayDeque<>();
        java.util.List<Integer> sent = new java.util.ArrayList<>();
        CoalescedVolume volume = new CoalescedVolume(queue::add, sent::add);
        volume.add(2);
        volume.add(2);
        volume.add(-1);
        if (queue.size() != 1) {
            throw new AssertionError("Pedidos duplicados na fila");
        }
        queue.remove().run();
        if (!sent.equals(java.util.List.of(3))) {
            throw new AssertionError("Giro não acumulado");
        }
        volume.add(2);
        volume.clear();
        queue.remove().run();
        if (sent.size() != 1) {
            throw new AssertionError("Giro desativado foi enviado");
        }
        long[] context = {0};
        var scoped =
                new CoalescedVolume(
                        queue::add, (delta, ticket) -> sent.add(delta), () -> 1, () -> context[0]);
        scoped.add(10);
        context[0]++;
        queue.remove().run();
        if (sent.size() != 1) {
            throw new AssertionError("Giro antigo enviado para novo perfil");
        }
        scoped.add(5);
        context[0]++;
        scoped.add(1);
        queue.remove().run();
        if (!sent.equals(java.util.List.of(3, 1))) {
            throw new AssertionError("Perfis misturaram giros");
        }
        boolean[] reject = {true};
        var recoverable =
                new CoalescedVolume(
                        task -> {
                            if (reject[0]) {
                                throw new java.util.concurrent.RejectedExecutionException(
                                        "fixture");
                            }
                            queue.add(task);
                        },
                        sent::add);
        try {
            recoverable.add(9);
            throw new AssertionError("Rejeição não foi propagada");
        } catch (java.util.concurrent.RejectedExecutionException expected) {
        }
        reject[0] = false;
        recoverable.add(2);
        if (queue.isEmpty()) {
            throw new AssertionError("Fila ficou permanentemente marcada como ocupada");
        }
        queue.remove().run();
        if (!sent.equals(java.util.List.of(3, 1, 2))) {
            throw new AssertionError("Comando rejeitado reapareceu após recuperação");
        }
        System.out.println(
                "Fila de volume sem pedidos redundantes e recuperação após rejeição verificadas.");
    }
}

package pessoal.spotify;

import java.nio.file.*;
import java.time.*;
import java.util.concurrent.*;

final class RequestMetricsSelfTest {
    private static final class Time extends Clock {
        Instant now = Instant.parse("2026-10-04T15:00:00Z");

        public ZoneId getZone() {
            return ZoneId.of("America/Sao_Paulo");
        }

        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        public Instant instant() {
            return now;
        }
    }

    static void verify() throws Exception {
        verifyBlocks();
        Path dir = Files.createTempDirectory("knoob-metrics-test"),
                file = dir.resolve("requests.properties");
        Time clock = new Time();
        RequestMetrics metrics = new RequestMetrics(file, clock);
        try {
            RequestMetrics.call(
                    true,
                    () -> {
                        for (int i = 0; i < 10; i++) {
                            metrics.begin();
                        }
                        return null;
                    });
            for (int i = 0; i < 100; i++) {
                metrics.begin();
            }
            if (metrics.summary().completedDays() != 0
                    || metrics.summary().days().get(0).automatic() != 10) {
                throw new AssertionError("Dia parcial entrou na média");
            }
            var old = RequestMetrics.call(true, metrics::begin);
            clock.now = clock.now.plus(Duration.ofDays(1));
            metrics.end(old, 429);
            RequestMetrics.call(
                    true,
                    () -> {
                        for (int i = 0; i < 20; i++) {
                            metrics.begin();
                        }
                        return null;
                    });
            for (int i = 0; i < 1000; i++) {
                metrics.begin();
            }
            clock.now = clock.now.plus(Duration.ofDays(1));
            var summary = metrics.summary();
            if (summary.completedDays() != 2
                    || summary.dailyAverage() != 15.5
                    || summary.days().get(2).automaticLimited() != 1) {
                throw new AssertionError("Usuário entrou na média ou mudança de dia falhou");
            }
            try {
                RequestMetrics.call(
                        true,
                        () -> {
                            throw new IllegalStateException("fixture");
                        });
            } catch (IllegalStateException expected) {
            }
            if (metrics.begin().automatic()) {
                throw new AssertionError("Origem vazou após erro");
            }
            ExecutorService threads = Executors.newFixedThreadPool(4);
            try {
                var tasks = new java.util.ArrayList<Future<?>>();
                for (int n = 0; n < 4; n++) {
                    tasks.add(
                            threads.submit(
                                    () ->
                                            RequestMetrics.system(
                                                    () -> {
                                                        for (int i = 0; i < 100; i++) {
                                                            metrics.begin();
                                                        }
                                                    })));
                }
                for (var task : tasks) {
                    task.get(2, TimeUnit.SECONDS);
                }
            } finally {
                threads.shutdownNow();
            }
            if (metrics.summary().days().get(0).automatic() != 400) {
                throw new AssertionError("Concorrência perdeu pedidos");
            }
            metrics.flush();
            var reloaded = new RequestMetrics(file, clock).summary();
            if (reloaded.dailyAverage() != 15.5
                    || reloaded.days().get(0).automatic() != 400
                    || reloaded.days().get(0).user() != 1) {
                throw new AssertionError("Histórico não persistiu");
            }
            String stored = Files.readString(file);
            if (stored.contains("token") || stored.contains("http")) {
                throw new AssertionError("Dados pessoais no histórico");
            }
            clock.now = clock.now.plus(Duration.ofDays(29));
            if (metrics.summary().days().size() != 2 || metrics.summary().dailyAverage() != 400) {
                throw new AssertionError("Dia na borda dos 30 dias foi excluído cedo");
            }
            metrics.flush();
            if (new RequestMetrics(file, clock).summary().dailyAverage() != 400) {
                throw new AssertionError("Retenção não persistiu");
            }
            clock.now = clock.now.plus(Duration.ofDays(1));
            if (metrics.summary().days().stream().anyMatch(day -> day.automatic() > 0)) {
                throw new AssertionError("Dados com 30 dias completos foram mantidos");
            }
            System.out.println(
                    "Média diária: usuário excluído, dia parcial, virada de data, concorrência, reabertura e retenção verificados.");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    private static void verifyBlocks() throws Exception {
        Path folder = Files.createTempDirectory("knoob-blocks-test"),
                file = folder.resolve("metrics.properties");
        Time time = new Time();
        RequestMetrics metrics = new RequestMetrics(file, time);
        try {
            var attempt = RequestMetrics.call(true, metrics::begin);
            metrics.begin();
            metrics.end(attempt, 429, "QUOTA_EXCEEDED", 20348);
            var block = metrics.blocks().get(0);
            if (!block.automatic()
                    || block.automaticCount() != 1
                    || block.userCount() != 0
                    || block.retrySeconds() != 20348
                    || !block.reason().equals("QUOTA_EXCEEDED")) {
                throw new AssertionError("Diagnóstico incorreto");
            }
            metrics.end(metrics.begin(), 429, "https://secret.invalid/token", Long.MAX_VALUE);
            metrics.flush();
            var restored = new RequestMetrics(file, time);
            if (restored.blocks().size() != 2
                    || restored.blocks().get(1).retrySeconds() != 604800
                    || !restored.blocks().get(1).reason().equals("UNKNOWN")
                    || Files.readString(file).contains("secret.invalid")) {
                throw new AssertionError("Persistência ou privacidade");
            }
            for (int i = 0; i < 300; i++) {
                metrics.end(metrics.begin(), 429, "UNKNOWN", 5);
            }
            if (metrics.blocks().size() != 256) {
                throw new AssertionError("Histórico sem limite");
            }
            metrics.flush();
            if (new RequestMetrics(file, time).blocks().size() != 256) {
                throw new AssertionError("Histórico truncado ao carregar");
            }
            time.now = time.now.plus(Duration.ofDays(30));
            if (!metrics.blocks().isEmpty()) {
                throw new AssertionError("Retenção excedida");
            }
            metrics.flush();
            if (!new RequestMetrics(file, time).blocks().isEmpty()) {
                throw new AssertionError("Bloqueios antigos reapareceram");
            }
            System.out.println(
                    "Bloqueios: horário, origem, contagem no pedido, motivo permitido, espera limitada, persistência e retenção verificados.");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(folder);
        }
    }
}

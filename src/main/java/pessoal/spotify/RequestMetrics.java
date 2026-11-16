package pessoal.spotify;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Contadores locais da Web API; não guarda URLs, tokens ou dados de conta. */
final class RequestMetrics {
    private static final int RETENTION_DAYS = 30;
    private static final int MAX_BLOCK_EVENTS = 256;
    private static final long MAX_COUNT = 1_000_000_000L;
    private static final long MAX_RETRY_SECONDS = 604800;
    private static final ThreadLocal<Boolean> AUTOMATIC = ThreadLocal.withInitial(() -> false);

    static <T> T call(boolean automatic, Callable<T> action) throws Exception {
        boolean before = AUTOMATIC.get();
        AUTOMATIC.set(automatic);
        try {
            return action.call();
        } finally {
            AUTOMATIC.set(before);
        }
    }

    static void system(Runnable action) {
        boolean before = AUTOMATIC.get();
        AUTOMATIC.set(true);
        try {
            action.run();
        } finally {
            AUTOMATIC.set(before);
        }
    }

    record Attempt(LocalDate date, boolean automatic, long automaticCount, long userCount) {}

    record Day(
            LocalDate date, long automatic, long user, long automaticLimited, long userLimited) {}

    record Summary(
            LocalDate today,
            List<Day> days,
            double dailyAverage,
            int completedDays,
            String error) {}

    record Block(
            Instant at,
            LocalDate requestDate,
            boolean automatic,
            String reason,
            long retrySeconds,
            long automaticCount,
            long userCount) {}

    private final java.util.ArrayDeque<Block> blocks = new java.util.ArrayDeque<>();

    private static String safeReason(String reason) {
        return Set.of("QUOTA_EXCEEDED", "RATE_LIMIT_EXCEEDED")
                        .contains(reason == null ? "" : reason)
                ? reason
                : "UNKNOWN";
    }

    synchronized java.util.List<Block> blocks() {
        rotate();
        return java.util.List.copyOf(blocks);
    }

    synchronized long retryDeadlineMillis() {
        rotate();
        long deadline = 0;
        for (Block block : blocks) {
            deadline = Math.max(deadline, block.at().toEpochMilli() + block.retrySeconds() * 1000);
        }
        return deadline > clock.millis() ? deadline : 0;
    }

    private static final class Counts {
        long automatic, user, automaticLimited, userLimited;
    }

    private final Path file;
    private final Clock clock;
    private final TreeMap<LocalDate, Counts> days = new TreeMap<>();
    private volatile String error = "";
    private ScheduledExecutorService writer;
    private final Object flushLock = new Object();

    RequestMetrics(Path file) {
        this(file, Clock.systemDefaultZone());
    }

    RequestMetrics(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
        load();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private void rotate() {
        rotate(today());
    }

    private void rotate(LocalDate now) {
        days.headMap(now.minusDays(RETENTION_DAYS - 1), false).clear();
        days.tailMap(now, false).clear();
        days.computeIfAbsent(now, d -> new Counts());
        blocks.removeIf(
                b ->
                        b.at().atZone(clock.getZone())
                                        .toLocalDate()
                                        .isBefore(now.minusDays(RETENTION_DAYS - 1))
                                || b.at().isAfter(clock.instant()));
    }

    synchronized Attempt begin() {
        LocalDate day = today();
        rotate(day);
        Counts c = days.get(day);
        boolean automatic = AUTOMATIC.get();
        if (automatic) {
            c.automatic = Math.min(MAX_COUNT, c.automatic + 1);
        } else {
            c.user = Math.min(MAX_COUNT, c.user + 1);
        }
        return new Attempt(day, automatic, c.automatic, c.user);
    }

    synchronized void end(Attempt attempt, int status) {
        end(attempt, status, "UNKNOWN", 0);
    }

    synchronized void end(Attempt attempt, int status, String reason, long retrySeconds) {
        if (status != 429) {
            return;
        }
        rotate();
        Counts c = days.get(attempt.date());
        if (c == null) {
            return;
        }
        if (attempt.automatic()) {
            c.automaticLimited = Math.min(MAX_COUNT, c.automaticLimited + 1);
        } else {
            c.userLimited = Math.min(MAX_COUNT, c.userLimited + 1);
        }
        blocks.addLast(
                new Block(
                        clock.instant(),
                        attempt.date(),
                        attempt.automatic(),
                        safeReason(reason),
                        Math.max(0, Math.min(MAX_RETRY_SECONDS, retrySeconds)),
                        attempt.automaticCount(),
                        attempt.userCount()));
        while (blocks.size() > MAX_BLOCK_EVENTS) {
            blocks.removeFirst();
        }
        if (writer != null && !writer.isShutdown()) {
            writer.execute(this::flush);
        }
    }

    synchronized Summary summary() {
        LocalDate now = today();
        rotate(now);
        List<Day> result = new ArrayList<>();
        long sum = 0;
        int complete = 0;
        for (var e : days.descendingMap().entrySet()) {
            Counts c = e.getValue();
            result.add(new Day(e.getKey(), c.automatic, c.user, c.automaticLimited, c.userLimited));
            if (e.getKey().isBefore(now)) {
                sum += c.automatic;
                complete++;
            }
        }
        return new Summary(
                now,
                List.copyOf(result),
                complete == 0 ? 0 : (double) sum / complete,
                complete,
                error);
    }

    synchronized void start() {
        if (writer != null) {
            return;
        }
        rotate();
        writer =
                Executors.newSingleThreadScheduledExecutor(
                        r -> {
                            Thread t = new Thread(r, "knoob-request-metrics");
                            t.setDaemon(true);
                            return t;
                        });
        writer.scheduleWithFixedDelay(this::flush, 0, 60, TimeUnit.SECONDS);
        Runtime.getRuntime().addShutdownHook(new Thread(this::flush, "knoob-save-metrics"));
    }

    void flush() {
        synchronized (flushLock) {
            flushNow();
        }
    }

    private void flushNow() {
        Properties values = snapshotProperties();
        try (var output = new java.io.ByteArrayOutputStream()) {
            values.store(output, "DZ KnooB - contadores diarios locais da Web API Spotify");
            SecureFiles.write(file, output.toByteArray());
            error = "";
        } catch (Exception failure) {
            if (error.isEmpty()) {
                System.err.println("Não foi possível salvar os contadores de requisições.");
            }
            error = "Não foi possível salvar o histórico neste computador.";
        }
    }

    private synchronized Properties snapshotProperties() {
        rotate();
        Properties values = new Properties();
        for (var entry : days.entrySet()) {
            String prefix = entry.getKey() + ".";
            Counts counts = entry.getValue();
            values.setProperty(prefix + "auto", Long.toString(counts.automatic));
            values.setProperty(prefix + "user", Long.toString(counts.user));
            values.setProperty(prefix + "auto429", Long.toString(counts.automaticLimited));
            values.setProperty(prefix + "user429", Long.toString(counts.userLimited));
        }
        int index = 0;
        for (Block block : blocks) {
            values.setProperty("block." + index++, encodeBlock(block));
        }
        return values;
    }

    private static String encodeBlock(Block block) {
        return String.join(
                "|",
                Long.toString(block.at().toEpochMilli()),
                block.requestDate().toString(),
                Boolean.toString(block.automatic()),
                block.reason(),
                Long.toString(block.retrySeconds()),
                Long.toString(block.automaticCount()),
                Long.toString(block.userCount()));
    }

    private void loadBlocks(Properties values) {
        for (int index = 0; index < MAX_BLOCK_EVENTS; index++) {
            String encoded = values.getProperty("block." + index);
            if (encoded == null || encoded.length() > 200) {
                continue;
            }
            try {
                Block block = decodeBlock(encoded);
                if (block != null) {
                    blocks.addLast(block);
                }
            } catch (RuntimeException invalidEntry) {
                // Um registro inválido não deve descartar os demais dias do histórico.
            }
        }
        rotate();
    }

    private Block decodeBlock(String encoded) {
        String[] fields = encoded.split(java.util.regex.Pattern.quote("|"), -1);
        if (fields.length != 7) {
            return null;
        }
        Instant timestamp = Instant.ofEpochMilli(Long.parseLong(fields[0]));
        LocalDate requestDate = LocalDate.parse(fields[1]);
        String automaticFlag = fields[2];
        String reason = fields[3];
        long retrySeconds = Long.parseLong(fields[4]);
        long automaticCount = Long.parseLong(fields[5]);
        long userCount = Long.parseLong(fields[6]);
        boolean validOrigin = automaticFlag.equals("true") || automaticFlag.equals("false");
        boolean validCounts = validCount(automaticCount) && validCount(userCount);
        boolean validRetry = retrySeconds >= 0 && retrySeconds <= MAX_RETRY_SECONDS;
        boolean validDate = !requestDate.isAfter(timestamp.atZone(clock.getZone()).toLocalDate());
        if (!validOrigin
                || !validCounts
                || !validRetry
                || !validDate
                || !safeReason(reason).equals(reason)) {
            return null;
        }
        return new Block(
                timestamp,
                requestDate,
                Boolean.parseBoolean(automaticFlag),
                reason,
                retrySeconds,
                automaticCount,
                userCount);
    }

    private static boolean validCount(long count) {
        return count >= 0 && count <= MAX_COUNT;
    }

    private void load() {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(file, 131072))) {
            Properties values = new Properties();
            values.load(in);
            loadBlocks(values);
            for (String key : values.stringPropertyNames()) {
                if (!key.matches("\\d{4}-\\d{2}-\\d{2}\\.(auto|user|auto429|user429)")) {
                    continue;
                }
                LocalDate date = LocalDate.parse(key.substring(0, 10));
                if (date.isAfter(today()) || date.isBefore(today().minusDays(RETENTION_DAYS - 1))) {
                    continue;
                }
                long count = Long.parseLong(values.getProperty(key));
                if (count < 0 || count > MAX_COUNT) {
                    continue;
                }
                Counts c = days.computeIfAbsent(date, d -> new Counts());
                switch (key.substring(11)) {
                    case "auto" -> c.automatic = count;
                    case "user" -> c.user = count;
                    case "auto429" -> c.automaticLimited = count;
                    case "user429" -> c.userLimited = count;
                }
            }
        } catch (Exception ex) {
            error = "Não foi possível ler o histórico anterior.";
        }
    }
}

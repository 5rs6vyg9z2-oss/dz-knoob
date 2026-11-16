package pessoal.spotify;

import com.google.gson.*;
import com.sun.jna.Native;
import com.sun.jna.win32.StdCallLibrary;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Ponte local fixa para a API de mídia Windows. Somente JSON, sem interpolação de comandos. */
final class MediaBridge {
    record Session(
            String key,
            String app,
            String title,
            String artist,
            boolean playing,
            boolean toggle,
            boolean next,
            boolean previous) {}

    private static Process process;
    private static BufferedWriter writer;
    private static BlockingQueue<String> responses;

    private interface WindowsPaths extends StdCallLibrary {
        WindowsPaths INSTANCE = Native.load("kernel32", WindowsPaths.class);

        int GetWindowsDirectoryW(char[] path, int count);
    }

    private static final class PlayerError extends IllegalStateException {
        PlayerError(String message) {
            super(message);
        }
    }

    private static synchronized JsonObject request(String op, String key, Long ticket)
            throws Exception {
        if (!Set.of("list", "toggle", "next", "previous").contains(op)
                || key != null && !key.matches("[a-f0-9]{32}")) {
            throw new IllegalArgumentException("Comando de mídia inválido.");
        }
        if (ticket != null) {
            AppAccess.require(ticket);
        }
        if (process == null || !process.isAlive()) {
            start();
        }
        if (ticket != null) {
            AppAccess.require(ticket);
        }
        JsonObject input = new JsonObject();
        input.addProperty("op", op);
        if (key != null) {
            input.addProperty("key", key);
        }
        try {
            synchronized (AppAccess.class) {
                if (ticket != null) {
                    AppAccess.require(ticket);
                }
                writer.write(input.toString());
                writer.newLine();
                writer.flush();
            }
            String output = responses.poll(20, TimeUnit.SECONDS);
            if (output == null || output.equals("!closed")) {
                throw new IllegalStateException("A detecção de mídia do Windows não respondeu.");
            }
            return response(output);
        } catch (PlayerError ex) {
            throw ex;
        } catch (Exception ex) {
            close();
            throw ex;
        }
    }

    private static void start() throws Exception {
        close();
        byte[] script;
        try (var in = MediaBridge.class.getResourceAsStream("/native/media-bridge.ps1")) {
            if (in == null) {
                throw new IllegalStateException("Ponte de mídia ausente.");
            }
            script = in.readNBytes(65537);
        }
        if (script.length > 65536) {
            throw new IllegalStateException("Ponte de mídia inválida.");
        }
        Path file = AppPaths.config("media-bridge.ps1");
        SecureFiles.write(file, script);
        // Windows PowerShell 5 interpreta UTF-8 corretamente quando há BOM.
        byte[] bytes = new byte[script.length + 3];
        bytes[0] = (byte) 0xef;
        bytes[1] = (byte) 0xbb;
        bytes[2] = (byte) 0xbf;
        System.arraycopy(script, 0, bytes, 3, script.length);
        SecureFiles.write(file, bytes);
        char[] windows = new char[32768];
        if (WindowsPaths.INSTANCE.GetWindowsDirectoryW(windows, windows.length) == 0) {
            throw new IllegalStateException("Pasta Windows indisponível.");
        }
        Path executable =
                Path.of(
                        Native.toString(windows),
                        "System32",
                        "WindowsPowerShell",
                        "v1.0",
                        "powershell.exe");
        process =
                new ProcessBuilder(
                                executable.toString(),
                                "-NoLogo",
                                "-NoProfile",
                                "-NonInteractive",
                                "-ExecutionPolicy",
                                "Bypass",
                                "-File",
                                file.toString())
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
        writer =
                new BufferedWriter(
                        new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        responses = new ArrayBlockingQueue<>(4);
        Process current = process;
        BlockingQueue<String> queue = responses;
        Thread reader =
                new Thread(
                        () -> {
                            try (var input =
                                    new BufferedReader(
                                            new InputStreamReader(
                                                    current.getInputStream(),
                                                    StandardCharsets.UTF_8))) {
                                String line;
                                while ((line = boundedLine(input)) != null) {
                                    if (!queue.offer(line)) {
                                        break;
                                    }
                                }
                            } catch (Exception ignored) {
                            } finally {
                                queue.offer("!closed");
                                current.destroy();
                            }
                        },
                        "windows-media-bridge");
        reader.setDaemon(true);
        reader.start();
    }

    static String boundedLine(Reader reader) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int n; (n = reader.read()) != -1; ) {
            if (n == '\n') {
                return line.toString();
            }
            if (n != '\r') {
                line.append((char) n);
            }
            if (line.length() > 262144) {
                throw new IOException("Resposta de mídia excessiva.");
            }
        }
        return line.isEmpty() ? null : line.toString();
    }

    private static boolean flag(JsonObject value, String name) {
        JsonElement field = value.get(name);
        if (field == null || !field.isJsonPrimitive() || !field.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalStateException("Resposta de mídia inválida.");
        }
        return field.getAsBoolean();
    }

    private static String text(JsonObject value, String name, int limit) {
        JsonElement field = value.get(name);
        if (field == null || !field.isJsonPrimitive() || !field.getAsJsonPrimitive().isString()) {
            throw new IllegalStateException("Texto de mídia inválido.");
        }
        String text = field.getAsString();
        if (text.length() > limit || text.indexOf('\0') >= 0) {
            throw new IllegalStateException("Texto de mídia excessivo ou inválido.");
        }
        return text;
    }

    private static JsonObject response(String output) {
        JsonObject value = HttpJson.object(output);
        if (!flag(value, "ok")) {
            throw new PlayerError(
                    value.has("error")
                            ? text(value, "error", 1024)
                            : "Falha ao controlar o player.");
        }
        return value;
    }

    private static List<Session> sessions(JsonObject value) {
        JsonElement field = value.get("sessions");
        if (field == null || !field.isJsonArray()) {
            throw new IllegalStateException("Lista de players inválida.");
        }
        JsonArray items = field.getAsJsonArray();
        if (items.size() > 128) {
            throw new IllegalStateException("Lista de players excessiva.");
        }
        List<Session> result = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (JsonElement item : items) {
            if (!item.isJsonObject()) {
                throw new IllegalStateException("Player inválido.");
            }
            JsonObject p = item.getAsJsonObject();
            String key = text(p, "key", 32);
            if (!key.matches("[a-f0-9]{32}") || !keys.add(key)) {
                throw new IllegalStateException("Player inválido ou duplicado.");
            }
            result.add(
                    new Session(
                            key,
                            text(p, "app", 1024),
                            text(p, "title", 4096),
                            text(p, "artist", 4096),
                            flag(p, "playing"),
                            flag(p, "toggle"),
                            flag(p, "next"),
                            flag(p, "previous")));
        }
        return List.copyOf(result);
    }

    static List<Session> list() throws Exception {
        return sessions(request("list", null, null));
    }

    static void command(Session target, int clicks, long ticket) throws Exception {
        if (clicks < 1 || clicks > 3 || target == null) {
            throw new IllegalArgumentException("Player ou clique inválido.");
        }
        ControlMode.requireLocalMedia(target, ticket);
        request(clicks == 1 ? "toggle" : clicks == 2 ? "next" : "previous", target.key(), ticket);
        AppAccess.require(ticket);
    }

    static synchronized void close() {
        if (process != null) {
            process.destroy();
        }
        process = null;
        writer = null;
        responses = null;
    }

    static void verify() throws Exception {
        for (String malformed :
                List.of(
                        "{\"ok\":\"true\"}",
                        "{\"ok\":1}",
                        "{\"ok\":null}",
                        "{\"ok\":[]}",
                        "{\"ok\":false,\"error\":{}}")) {
            try {
                response(malformed);
                throw new AssertionError("Tipo hostil aceito");
            } catch (IllegalStateException expected) {
            }
        }
        JsonObject valid = new JsonObject();
        valid.addProperty("key", "0".repeat(32));
        valid.addProperty("app", "Spotify.exe");
        valid.addProperty("title", "Faixa");
        valid.addProperty("artist", "Artista");
        for (String name : List.of("playing", "toggle", "next", "previous")) {
            valid.addProperty(name, true);
        }
        JsonArray entries = new JsonArray();
        entries.add(valid);
        JsonObject value = new JsonObject();
        value.add("sessions", entries);
        if (sessions(value).size() != 1) {
            throw new AssertionError("Sessão válida recusada");
        }
        entries.add(valid);
        try {
            sessions(value);
            throw new AssertionError("Player duplicado aceito");
        } catch (IllegalStateException expected) {
        }
        entries.remove(1);
        for (String name : List.of("playing", "toggle", "next", "previous")) {
            JsonObject bad = valid.deepCopy();
            bad.addProperty(name, "true");
            JsonArray list = new JsonArray();
            list.add(bad);
            value.add("sessions", list);
            try {
                sessions(value);
                throw new AssertionError("Booleano falso aceito");
            } catch (IllegalStateException expected) {
            }
        }
        for (String name : List.of("app", "title", "artist")) {
            JsonObject bad = valid.deepCopy();
            bad.addProperty(name, "x".repeat(4097));
            JsonArray list = new JsonArray();
            list.add(bad);
            value.add("sessions", list);
            try {
                sessions(value);
                throw new AssertionError("Metadado excessivo aceito");
            } catch (IllegalStateException expected) {
            }
        }
        for (String op : List.of("cmd.exe", "Invoke-Expression", "list;whoami", "../secret")) {
            try {
                request(op, null, null);
                throw new AssertionError("Ação de ponte hostil aceita");
            } catch (IllegalArgumentException expected) {
            }
        }
        for (String key :
                List.of(
                        "a\n{}",
                        "../secret",
                        "javascript:alert(1)",
                        "0000000000000000000000000000000;")) {
            try {
                request("next", key, null);
                throw new AssertionError("Identificador hostil aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        if (!boundedLine(new StringReader("{\"ok\":true}\r\n")).equals("{\"ok\":true}")) {
            throw new AssertionError("Leitura da ponte inválida");
        }
        try {
            boundedLine(new StringReader("x".repeat(262145)));
            throw new AssertionError("Resposta excessiva aceita");
        } catch (IOException expected) {
        }
        AppAccess.logout();
        try {
            command(new Session("0".repeat(32), "fixture", "", "", false, true, true, true), 1, 0);
            throw new AssertionError("Comando sem sessão aceito");
        } catch (IllegalStateException expected) {
        }
        System.out.println(
                "Ponte de mídia: comandos e identificadores hostis, limite de resposta e sessão encerrada bloqueados.");
    }
}

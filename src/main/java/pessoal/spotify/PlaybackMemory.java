package pessoal.spotify;

import com.google.gson.*;

import java.nio.file.*;
import java.util.Properties;

/** Última reprodução observada neste computador, sem credenciais. */
final class PlaybackMemory {
    private final Path file;
    private final Properties values = new Properties();

    PlaybackMemory(Path file) throws Exception {
        this.file = file;
        if (Files.exists(file)) {
            try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(file, 65536))) {
                values.load(in);
            }
        }
    }

    synchronized void remember(JsonObject player) {
        JsonObject item =
                player.has("item") && player.get("item").isJsonObject()
                        ? player.getAsJsonObject("item")
                        : null;
        if (item == null || !item.has("uri") || item.get("uri").isJsonNull()) {
            return;
        }
        String uri = item.get("uri").getAsString();
        if (!validUri(uri)) {
            return;
        }
        long position =
                player.has("progress_ms") && !player.get("progress_ms").isJsonNull()
                        ? player.get("progress_ms").getAsLong()
                        : 0;
        values.setProperty("uri", uri);
        values.setProperty("position_ms", Long.toString(Math.max(0, position)));
        JsonObject context =
                player.has("context") && player.get("context").isJsonObject()
                        ? player.getAsJsonObject("context")
                        : null;
        values.setProperty(
                "context",
                context != null && context.has("uri") && !context.get("uri").isJsonNull()
                        ? context.get("uri").getAsString()
                        : "");
        try {
            try (var out = new java.io.ByteArrayOutputStream()) {
                values.store(out, "Ultima reproducao deste computador");
                SecureFiles.write(file, out.toByteArray());
            }
        } catch (Exception ex) {
            System.err.println("Não foi possível guardar a reprodução: " + ex.getMessage());
        }
    }

    synchronized JsonObject restore(boolean context) {
        String uri = values.getProperty("uri", "");
        if (!validUri(uri)) {
            return null;
        }
        JsonObject body = new JsonObject();
        String source = values.getProperty("context", "");
        if (context && source.matches("spotify:(playlist|album):[A-Za-z0-9]{1,128}")) {
            body.addProperty("context_uri", source);
            JsonObject offset = new JsonObject();
            offset.addProperty("uri", uri);
            body.add("offset", offset);
        } else {
            JsonArray uris = new JsonArray();
            uris.add(uri);
            body.add("uris", uris);
        }
        try {
            body.addProperty(
                    "position_ms",
                    Math.max(0, Long.parseLong(values.getProperty("position_ms", "0"))));
        } catch (NumberFormatException ex) {
            body.addProperty("position_ms", 0);
        }
        return body;
    }

    private static boolean validUri(String uri) {
        return uri.matches("spotify:(track|episode):[A-Za-z0-9]{1,128}");
    }

    synchronized void clear() throws Exception {
        values.clear();
        Files.deleteIfExists(file);
    }
}

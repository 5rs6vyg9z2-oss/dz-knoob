import com.sun.jna.platform.win32.Crypt32Util;

import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.prefs.Preferences;

/** Provas de regressão com dados sintéticos; nunca envia controles a um player real. */
class AuditNewFlows {
    static Object call(
            Class<?> type, Object target, String name, Class<?>[] signature, Object... args)
            throws Exception {
        Method method = type.getDeclaredMethod(name, signature);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    public static void main(String[] args) throws Exception {
        List<String> findings = new ArrayList<>();
        Class<?> players = Class.forName("pessoal.spotify.LocalPlayers");
        if ((boolean)
                call(
                        players,
                        null,
                        "matches",
                        new Class[] {String.class, String.class},
                        "maliciousSpotify.exe",
                        "spotify.exe")) {
            findings.add("Identificador de mídia com nome parecido foi associado ao Spotify");
        }
        Class<?> media = Class.forName("pessoal.spotify.MediaBridge$Session");
        Constructor<?> mc = media.getDeclaredConstructors()[0];
        mc.setAccessible(true);
        Object impostor =
                mc.newInstance(
                        "0".repeat(32),
                        "SpotifyAB.SpotifyMusic_evil",
                        "",
                        "",
                        false,
                        true,
                        true,
                        true);
        Class<?> player = Class.forName("pessoal.spotify.LocalPlayers$Player");
        Constructor<?> pc = player.getDeclaredConstructors()[0];
        pc.setAccessible(true);
        Object fake = pc.newInstance(null, impostor);
        Class<?> routing = Class.forName("pessoal.spotify.PlayerRouting");
        if ((boolean) call(routing, null, "spotify", new Class[] {player}, fake)) {
            findings.add("Prefixo de pacote falso foi identificado como Spotify");
        }
        Path
                dir =
                        Files.createTempDirectory(
                                Path.of("packaging").toAbsolutePath(), "audit-session-"),
                file = dir.resolve("session.bin");
        Class<?> remembered = Class.forName("pessoal.spotify.RememberedLogin");
        Constructor<?> constructor = remembered.getDeclaredConstructor(Path.class);
        constructor.setAccessible(true);
        Object session = constructor.newInstance(file);
        String key = (String) call(remembered, session, "key", new Class[] {});
        Preferences prefs = Preferences.userRoot().node("pessoal/spotfy-knoob/login");
        try {
            call(remembered, session, "save", new Class[] {String.class}, "Local: old fixture");
            byte[] old = Files.readAllBytes(file);
            String nonce = UUID.randomUUID().toString();
            prefs.put(key + ".pending", nonce);
            prefs.flush();
            Files.write(
                    file,
                    Crypt32Util.cryptProtectData(
                            ("Spotfy KnooB session v3\n" + nonce + "\nPremium: new fixture")
                                    .getBytes(StandardCharsets.UTF_8)));
            if (!call(remembered, session, "account", new Class[] {})
                    .equals("Premium: new fixture")) {
                throw new AssertionError("Fixture de queda não foi reconhecida");
            }
            Files.write(file, old);
            if (!((String) call(remembered, session, "account", new Class[] {})).isEmpty()) {
                findings.add(
                        "Após recuperar um login novo, cópia do login antigo ainda foi aceita");
            }
        } finally {
            call(remembered, session, "clear", new Class[] {});
            Files.deleteIfExists(file);
            Files.delete(dir);
            prefs.remove(key);
            prefs.remove(key + ".pending");
            prefs.flush();
        }
        if (findings.isEmpty()) {
            System.out.println(
                    "Auditoria das regressões: identidades falsas recusadas e rollback de login substituído bloqueado.");
        } else {
            findings.forEach(System.out::println);
            throw new AssertionError(
                    findings.size() + " fragilidades reproduzidas em fixtures isoladas");
        }
    }
}

package pessoal.spotify;

import java.nio.file.*;
import java.util.*;

/** Regressões de autorização nos caminhos offline e na sinalização da bandeja. */
final class RecoverySecuritySelfTest {
    private static int checks;

    private static void check(boolean value) {
        checks++;
        if (!value) {
            throw new AssertionError("Recuperação insegura");
        }
    }

    private static void deny(Main.Action action) throws Exception {
        checks++;
        try {
            action.run();
            throw new AssertionError("Ação hostil aceita");
        } catch (IllegalStateException | IllegalArgumentException expected) {
        }
    }

    static void verify() throws Exception {
        try {
            AppAccess.resume();
            long old = AppAccess.ticket();
            ControlMode.restore("Premium: fixture");
            AppAccess.logout();
            AppAccess.resume();
            long ticket = AppAccess.ticket();
            ControlMode.networkLost(old);
            check(!ControlMode.localTransport());
            ControlMode.networkLost(ticket);
            check(!ControlMode.localTransport());
            ControlMode.networkRestored(old);
            check(!ControlMode.localTransport());
            AudioSessions.Source
                    chrome = new AudioSessions.Source("fixture", 1, "chrome.exe", 1, 50, false),
                    spotify = new AudioSessions.Source("fixture", 2, "Spotify.exe", 1, 50, false);
            deny(() -> ControlMode.requireLocalAudio(chrome, ticket));
            deny(() -> ControlMode.requireLocalAudio(spotify, ticket));
            for (String app :
                    List.of(
                            "Chrome.exe",
                            "maliciousSpotify.exe",
                            "SpotifyAB.SpotifyMusic_evil",
                            "SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Evil")) {
                var media =
                        new MediaBridge.Session(
                                "0".repeat(32), app, "", "", false, true, true, true);
                deny(() -> ControlMode.requireLocalMedia(media, ticket));
                check(!LocalPlayers.matches(app, "spotify.exe"));
            }
            for (String app :
                    List.of(
                            "Spotify",
                            "Spotify.exe",
                            "SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify")) {
                var media =
                        new MediaBridge.Session(
                                "0".repeat(32), app, "", "", false, true, true, true);
                deny(() -> ControlMode.requireLocalMedia(media, ticket));
                check(LocalPlayers.matches(app, "spotify.exe"));
            }
            ControlMode.restore("Local: fixture");
            ControlMode.requireLocalAudio(chrome, ticket);
            checks++;
            AppAccess.logout();
            deny(() -> ControlMode.requireLocalAudio(spotify, ticket));
            deny(() -> LocalPlayers.spotifyClicks(1, ticket));
            deny(() -> LocalPlayers.spotifyVolume(2, ticket));
            check(!LocalPlayers.matches("notchrome.exe", "chrome.exe"));
            check(LocalPlayers.matches("chrome.exe", "chrome.exe"));
        } finally {
            AppAccess.logout();
            ControlMode.restore("Premium: fixture");
        }
        Path folder = Files.createTempDirectory("knoob-reopen-hostile"),
                file = folder.resolve("open.request");
        try {
            for (byte[] hostile :
                    List.of(
                            new byte[0],
                            new byte[] {0},
                            new byte[] {1, 1},
                            "cmd.exe /c whoami".getBytes(),
                            new byte[65536])) {
                SecureFiles.write(file, hostile);
                check(!ReopenRequest.take(file));
                check(!Files.exists(file));
            }
            SecureFiles.write(file, new byte[] {1});
            check(ReopenRequest.take(file));
            check(!ReopenRequest.take(file));
            Files.createDirectory(file);
            check(!ReopenRequest.take(file));
            check(Files.isDirectory(file));
            Files.delete(file);
        } finally {
            Files.deleteIfExists(file);
            Files.delete(folder);
        }
        RememberedLogin.verifyCrashRecovery();
        System.out.println(
                "Segurança da recuperação: "
                        + checks
                        + " verificações; conta antiga, player errado, identificadores falsos, logout e pedidos hostis de reabertura bloqueados.");
    }
}

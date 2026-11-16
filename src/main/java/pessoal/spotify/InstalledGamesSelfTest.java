package pessoal.spotify;

import java.nio.file.*;
import java.util.*;

final class InstalledGamesSelfTest {
    static void verify() throws Exception {
        Path root = Files.createTempDirectory("knoob-games-test-");
        try {
            Path apps = Files.createDirectories(root.resolve("steamapps"));
            Path game = Files.createDirectories(apps.resolve("common/Fixture/bin"));
            Files.write(game.resolve("Fixture-Win64-Shipping.exe"), new byte[0]);
            Files.write(game.resolve("uninstall.exe"), new byte[0]);
            Files.writeString(
                    apps.resolve("appmanifest_1.acf"),
                    "\"name\" \"Fixture\" \"installdir\" \"Fixture\"");
            Files.writeString(
                    apps.resolve("appmanifest_2.acf"),
                    "\"name\" \"Outside\" \"installdir\" \"../../outside\"");
            Files.createDirectories(root.resolve("outside"));
            Files.write(root.resolve("outside/Outside.exe"), new byte[0]);
            List<InstalledGames.Game> found = new ArrayList<>();
            InstalledGames.scanSteam(root, found);
            if (found.size() != 1
                    || !found.get(0).executables().equals(List.of("Fixture-Win64-Shipping.exe"))) {
                throw new AssertionError("Steam: escape de diretório ou instalador incluído");
            }
            Path manifests = Files.createDirectories(root.resolve("epic"));
            var json = new com.google.gson.JsonObject();
            json.addProperty("DisplayName", "Epic fixture");
            json.addProperty("InstallLocation", game.toString());
            json.addProperty("LaunchExecutable", "Fixture-Win64-Shipping.exe");
            Files.writeString(manifests.resolve("valid.item"), json.toString());
            json.addProperty("LaunchExecutable", "../../../../../outside/Outside.exe");
            Files.writeString(manifests.resolve("hostile.item"), json.toString());
            found.clear();
            InstalledGames.scanEpic(manifests, found);
            if (found.size() != 1) {
                throw new AssertionError("Epic: escape de diretório aceito");
            }
            if (!LocalPlayers.supportedAudio("discord.exe")
                    || !LocalPlayers.supportedAudio("spotify.exe")
                    || LocalPlayers.supportedAudio("notepad.exe")
                    || LocalPlayers.supportedAudio("setup.exe")) {
                throw new AssertionError("Filtro de aplicativos incorreto");
            }
            if (ControlProfiles.Behavior.valueOf("APP_AUDIO")
                    != ControlProfiles.Behavior.APP_AUDIO) {
                throw new AssertionError();
            }
            System.out.println(
                    "GAMES_OK: Steam/Epic, executáveis, filtro de música/Discord e rejeição de caminhos externos verificados.");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }
}

package pessoal.spotify;

import com.google.gson.*;
import com.sun.jna.platform.win32.*;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Inventário local limitado; lê manifests e nomes de arquivos, nunca inicia programas. */
final class InstalledGames {
    record Game(String name, List<String> executables, String launch) {
        Game(String name, List<String> executables) {
            this(name, executables, "");
        }

        public String toString() {
            return name;
        }
    }

    private static volatile List<Game> cached = List.of();
    private static volatile boolean scanned;

    static List<Game> cached() {
        return cached;
    }

    static synchronized List<Game> refresh() {
        List<Game> result = new ArrayList<>();
        Set<Path> libraries = new LinkedHashSet<>();
        try {
            String steam =
                    Advapi32Util.registryGetStringValue(
                            WinReg.HKEY_CURRENT_USER, "Software\\Valve\\Steam", "SteamPath");
            Path root = Path.of(steam).toAbsolutePath().normalize();
            libraries.add(root);
            Path folders = root.resolve("steamapps/libraryfolders.vdf");
            if (Files.isRegularFile(folders, LinkOption.NOFOLLOW_LINKS)) {
                Matcher m = Pattern.compile("\"path\"\\s*\"([^\"]+)\"").matcher(read(folders));
                while (m.find() && libraries.size() < 32) {
                    libraries.add(
                            Path.of(m.group(1).replace("\\\\", "\\")).toAbsolutePath().normalize());
                }
            }
        } catch (Exception ignored) {
        }
        for (Path library : libraries) {
            scanSteam(library, result);
        }
        String data = System.getenv("ProgramData");
        if (data != null) {
            scanEpic(Path.of(data, "Epic/EpicGamesLauncher/Data/Manifests"), result);
        }
        String roaming = System.getenv("APPDATA");
        if (roaming != null
                && Files.isDirectory(
                        Path.of(roaming, ".minecraft/versions"), LinkOption.NOFOLLOW_LINKS)) {
            result.add(new Game("Minecraft Java", List.of("javaw.exe")));
        }
        Map<String, Game> unique = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Game game : result) {
            unique.putIfAbsent(game.name(), game);
        }
        cached = List.copyOf(unique.values());
        scanned = true;
        return cached;
    }

    static List<Game> list() {
        return scanned ? cached : refresh();
    }

    static boolean contains(String executable) {
        return cached.stream()
                .anyMatch(g -> g.executables().stream().anyMatch(executable::equalsIgnoreCase));
    }

    static String read(Path path) throws Exception {
        if (Files.isSymbolicLink(path)
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || Files.size(path) > 1_048_576) {
            throw new IllegalArgumentException("Manifest inválido");
        }
        return new String(
                SecureFiles.read(path, 1_048_576), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String value(String content, String key) {
        Matcher m =
                Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*\"([^\"]{1,240})\"")
                        .matcher(content);
        return m.find() ? m.group(1) : "";
    }

    static void scanSteam(Path root, List<Game> out) {
        Path apps = root.resolve("steamapps");
        try (var paths = Files.list(apps)) {
            for (Path file :
                    paths.filter(p -> p.getFileName().toString().matches("appmanifest_\\d+\\.acf"))
                            .limit(300)
                            .toList()) {
                try {
                    String content = read(file),
                            name = value(content, "name"),
                            folder = value(content, "installdir");
                    Path base = apps.resolve("common").toAbsolutePath().normalize(),
                            game = base.resolve(folder).normalize();
                    if (name.isBlank()
                            || folder.isBlank()
                            || !game.startsWith(base)
                            || game.equals(base)) {
                        continue;
                    }
                    List<String> exes = executables(game);
                    if (!exes.isEmpty()
                            && !name.toLowerCase(Locale.ROOT)
                                    .matches(
                                            ".*(redistributable|wallpaper engine|dedicated server|sdk).*$")) {
                        out.add(
                                new Game(
                                        label(name),
                                        exes,
                                        "steam://rungameid/"
                                                + file.getFileName()
                                                        .toString()
                                                        .replace("appmanifest_", "")
                                                        .replace(".acf", "")));
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    static void scanEpic(Path manifests, List<Game> out) {
        try (var paths = Files.list(manifests)) {
            for (Path file :
                    paths.filter(p -> p.getFileName().toString().endsWith(".item"))
                            .limit(300)
                            .toList()) {
                try {
                    JsonObject data = HttpJson.object(read(file));
                    String name = data.get("DisplayName").getAsString(),
                            location = data.get("InstallLocation").getAsString(),
                            launch = data.get("LaunchExecutable").getAsString();
                    Path base = Path.of(location).toAbsolutePath().normalize(),
                            exe = base.resolve(launch).normalize();
                    if (!exe.startsWith(base)
                            || !Files.isRegularFile(exe, LinkOption.NOFOLLOW_LINKS)
                            || Files.isSymbolicLink(exe)) {
                        continue;
                    }
                    String filename = exe.getFileName().toString();
                    if (ControlProfiles.validExecutable(filename) && !name.isBlank()) {
                        out.add(
                                new Game(
                                        label(name),
                                        List.of(filename),
                                        data.has("AppName")
                                                ? "com.epicgames.launcher://apps/"
                                                        + java.net.URLEncoder.encode(
                                                                data.get("AppName").getAsString(),
                                                                java.nio.charset.StandardCharsets
                                                                        .UTF_8)
                                                        + "?action=launch&silent=true"
                                                : ""));
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String label(String name) {
        String value = name.replaceAll("[\\p{Cntrl}]", "");
        return value.substring(0, Math.min(100, value.length()));
    }

    private static List<String> executables(Path folder) throws Exception {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(folder)) {
            return List.of();
        }
        try (var paths = Files.walk(folder, 4)) {
            return paths.limit(3000)
                    .filter(
                            p ->
                                    Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)
                                            && !Files.isSymbolicLink(p))
                    .map(p -> p.getFileName().toString())
                    .filter(
                            n ->
                                    ControlProfiles.validExecutable(n)
                                            && n.toLowerCase(Locale.ROOT).endsWith(".exe")
                                            && !n.toLowerCase(Locale.ROOT)
                                                    .matches(
                                                            ".*(unins|setup|crash|redistribut|vcredist|vc_redist|dxsetup|anticheat|unitycrash|installer|bootstrapper|cefsubprocess|crs-handler|crs-video|^eac\\.exe$|^splashscreen\\.exe$).*"))
                    .distinct()
                    .sorted(
                            Comparator.comparing(
                                            (String n) ->
                                                    !n.toLowerCase(Locale.ROOT)
                                                            .contains("shipping"))
                                    .thenComparing(String::compareToIgnoreCase))
                    .limit(64)
                    .toList();
        }
    }
}

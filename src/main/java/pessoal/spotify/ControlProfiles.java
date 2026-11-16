package pessoal.spotify;

import java.nio.file.*;
import java.util.*;

/** Perfis locais: somente preferências, nunca credenciais ou comandos executáveis. */
final class ControlProfiles {
    enum Behavior {
        MUSIC("Música: volume e reprodução"),
        PAGES("Navegação: páginas e abas"),
        ZOOM("Trabalho: zoom e abas"),
        APP_AUDIO("Aplicativo: somente seu áudio");
        final String label;

        Behavior(String label) {
            this.label = label;
        }

        public String toString() {
            return label;
        }
    }

    record Profile(KeyBindings keys, int step, int interval, String executable, Behavior behavior) {
        Profile(KeyBindings keys, int step, int interval, String executable) {
            this(keys, step, interval, executable, Behavior.MUSIC);
        }

        Profile {
            if (keys == null
                    || behavior == null
                    || step < 1
                    || step > 10
                    || interval < 100
                    || interval > 800
                    || !validExecutable(executable)
                    || behavior != Behavior.MUSIC && executable.isBlank()) {
                throw new IllegalArgumentException(
                        "Perfil inválido. Esse comportamento exige escolher um aplicativo .exe.");
            }
        }
    }

    static final List<String> NAMES = List.of("Música", "Jogos", "Trabalho");
    private static final Properties values = new Properties();
    private static long revision;

    static boolean validExecutable(String name) {
        return name != null
                && (name.isEmpty()
                        || name.matches("(?i)[A-Za-z0-9 _.-]{1,100}\\.exe")
                                && !name.contains(".."));
    }

    static synchronized void load() throws Exception {
        values.clear();
        Path file = AppPaths.config("control-profiles.properties");
        if (Files.exists(file)) {
            try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(file, 16384))) {
                values.load(in);
            }
        }
        for (String name : NAMES) {
            profile(name);
        }
        revision++;
    }

    private static String prefix(String name) {
        int index = NAMES.indexOf(name);
        if (index < 0) {
            throw new IllegalArgumentException("Perfil desconhecido.");
        }
        return "profile." + index + ".";
    }

    static synchronized Profile profile(String name) {
        String p = prefix(name);
        if (!values.containsKey(p + "up")) {
            return new Profile(KeyBindings.DEFAULT, 2, 350, "");
        }
        try {
            return new Profile(
                    new KeyBindings(
                            Integer.parseInt(values.getProperty(p + "up")),
                            Integer.parseInt(values.getProperty(p + "down")),
                            Integer.parseInt(values.getProperty(p + "play"))),
                    Integer.parseInt(values.getProperty(p + "step")),
                    Integer.parseInt(values.getProperty(p + "interval")),
                    values.getProperty(p + "exe", ""),
                    Behavior.valueOf(values.getProperty(p + "behavior", "MUSIC")));
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Configuração do perfil inválida.", ex);
        }
    }

    static synchronized String active() {
        String name = values.getProperty("active", "Música");
        return NAMES.contains(name) ? name : "Música";
    }

    static synchronized boolean automatic() {
        return Boolean.parseBoolean(values.getProperty("automatic", "false"));
    }

    static synchronized long revision() {
        return revision;
    }

    static synchronized boolean configured(String name) {
        return values.containsKey(prefix(name) + "up");
    }

    static synchronized String resolve(String executable) {
        return resolve(
                executable,
                automatic(),
                active(),
                NAMES.stream().map(ControlProfiles::profile).toList());
    }

    static String resolve(
            String executable, boolean automatic, String fallback, List<Profile> profiles) {
        if (automatic && executable != null && !executable.isBlank()) {
            for (int i = 0; i < profiles.size(); i++) {
                if (profiles.get(i).executable().equalsIgnoreCase(executable)) {
                    return NAMES.get(i);
                }
            }
        }
        return fallback;
    }

    static synchronized void save(String name, Profile profile, boolean automatic)
            throws Exception {
        String p = prefix(name);
        for (String other : NAMES) {
            if (!other.equals(name)
                    && !profile.executable().isEmpty()
                    && profile(other).executable().equalsIgnoreCase(profile.executable())) {
                throw new IllegalArgumentException(
                        "Esse aplicativo já está associado a outro perfil.");
            }
        }
        Properties before = new Properties();
        before.putAll(values);
        values.setProperty(p + "up", "" + profile.keys().up());
        values.setProperty(p + "down", "" + profile.keys().down());
        values.setProperty(p + "play", "" + profile.keys().playback());
        values.setProperty(p + "step", "" + profile.step());
        values.setProperty(p + "interval", "" + profile.interval());
        values.setProperty(p + "exe", profile.executable());
        values.setProperty(p + "behavior", profile.behavior().name());
        values.setProperty("automatic", "" + automatic);
        try {
            persist();
            revision++;
        } catch (Exception ex) {
            values.clear();
            values.putAll(before);
            throw ex;
        }
    }

    static synchronized void select(String name) throws Exception {
        prefix(name);
        String before = values.getProperty("active");
        values.setProperty("active", name);
        try {
            persist();
            revision++;
        } catch (Exception ex) {
            if (before == null) {
                values.remove("active");
            } else {
                values.setProperty("active", before);
            }
            throw ex;
        }
    }

    private static void persist() throws Exception {
        try (var out = new java.io.ByteArrayOutputStream()) {
            values.store(out, "Perfis DZ KnooB");
            SecureFiles.write(AppPaths.config("control-profiles.properties"), out.toByteArray());
        }
    }

    static void verify() {
        var music = new Profile(new KeyBindings(119, 120, 121), 1, 200, "spotify.exe");
        var game = new Profile(new KeyBindings(122, 123, 124), 5, 500, "game.exe");
        var work = new Profile(KeyBindings.DEFAULT, 2, 350, "");
        var profiles = List.of(music, game, work);
        if (!resolve("SPOTIFY.EXE", true, "Trabalho", profiles).equals("Música")
                || !resolve("game.exe", true, "Música", profiles).equals("Jogos")
                || !resolve("unknown.exe", true, "Trabalho", profiles).equals("Trabalho")
                || !resolve("spotify.exe", false, "Jogos", profiles).equals("Jogos")) {
            throw new AssertionError("Roteamento de perfil incorreto");
        }
        for (String hostile :
                List.of("../game.exe", "C:\\game.exe", "game.exe;whoami", "game.exe\n", "a..exe")) {
            if (validExecutable(hostile)) {
                throw new AssertionError("Executável hostil aceito");
            }
        }
        for (int bad : new int[] {0, 11, -1, Integer.MAX_VALUE}) {
            try {
                new Profile(KeyBindings.DEFAULT, bad, 350, "");
                throw new AssertionError("Passo inválido aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        for (int bad : new int[] {0, 99, 801}) {
            try {
                new Profile(KeyBindings.DEFAULT, 2, bad, "");
                throw new AssertionError("Intervalo inválido aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        var queue = new java.util.concurrent.ArrayBlockingQueue<Integer>(10);
        var router = new KeyRouter(queue, music.keys(), true);
        router.event(119, true);
        router.bindings(game.keys());
        if (!queue.isEmpty() || router.event(119, true)) {
            throw new AssertionError("Evento antigo preservado");
        }
        router.event(122, true);
        if (queue.poll() != 1) {
            throw new AssertionError("Novo perfil não aplicado");
        }
        if (music.step() != 1
                || music.interval() != 200
                || game.step() != 5
                || game.interval() != 500) {
            throw new AssertionError("Volume e cliques misturados");
        }
        System.out.println(
                "Perfis: troca manual/automática, fallback, passo independente, eventos antigos e entradas hostis verificados.");
    }
}

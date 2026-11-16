package pessoal.spotify;

import java.util.*;

/** Associação explícita entre áudio e mídia; sem fallback para um player diferente. */
final class LocalPlayers {
    record Player(AudioSessions.Source audio, MediaBridge.Session media) {
        String name() {
            return audio != null ? audio.name() : media.app();
        }

        String song() {
            return media == null
                    ? "O aplicativo não fornece nome da faixa"
                    : media.title().isBlank()
                            ? "Player aberto, sem faixa informada"
                            : media.title();
        }

        String detail() {
            return audio == null
                    ? "Reprodução disponível • volume ainda sem sessão de áudio"
                    : audio.browser()
                            ? "Áudio do navegador • pode incluir outras abas"
                            : audio.state() == 1
                                    ? "Áudio ativo neste computador"
                                    : "Sessão de áudio disponível, mesmo pausada";
        }
    }

    private static volatile Player chosen;

    static Player chosen() {
        return chosen;
    }

    static void clear() {
        chosen = null;
    }

    static void select(Player player) {
        if (player == null) {
            throw new IllegalArgumentException("Escolha um player detectado.");
        }
        try {
            Properties p = new Properties();
            p.setProperty("exe", player.audio() == null ? "" : player.audio().executable());
            p.setProperty("app", player.media() == null ? "" : player.media().app());
            try (var out = new java.io.ByteArrayOutputStream()) {
                p.store(out, "Player local escolhido");
                SecureFiles.write(AppPaths.config("selected-player.properties"), out.toByteArray());
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Não foi possível salvar o player escolhido.", ex);
        }
        chosen = player;
    }

    static Player spotifyTarget() throws Exception {
        List<Player> matches = list().stream().filter(PlayerRouting::spotify).toList();
        if (matches.size() != 1) {
            throw new IllegalStateException(
                    "Abra o Spotify neste computador. Não foi encontrada uma única sessão local para controlar.");
        }
        return matches.get(0);
    }

    static void spotifyVolume(int delta, long ticket) throws Exception {
        AppAccess.require(ticket);
        Player target = spotifyTarget();
        AppAccess.require(ticket);
        if (target.audio() == null) {
            throw new IllegalStateException(
                    "Spotify ainda não disponibilizou uma sessão de áudio local.");
        }
        AudioSessions.adjust(target.audio(), delta, ticket);
    }

    static void spotifyClicks(int count, long ticket) throws Exception {
        if (count < 1 || count > 3) {
            throw new IllegalArgumentException("Sequência inválida.");
        }
        AppAccess.require(ticket);
        if (!SpotifyClient.hasWindow()) {
            SpotifyClient.open();
        }
        Player target;
        try {
            target = spotifyTarget();
        } catch (IllegalStateException ex) {
            AppAccess.require(ticket);
            SpotifyClient.open();
            long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
            while (true) {
                AppAccess.require(ticket);
                try {
                    target = spotifyTarget();
                    break;
                } catch (IllegalStateException missing) {
                    if (System.nanoTime() >= until) {
                        throw new IllegalStateException(
                                "Spotify aberto. Aguarde o player disponibilizar a reprodução local e tente novamente.");
                    }
                    Thread.sleep(300);
                }
            }
        }
        AppAccess.require(ticket);
        if (target.media() == null) {
            throw new IllegalStateException(
                    "Spotify ainda não disponibilizou seus controles locais ao Windows.");
        }
        MediaBridge.command(target.media(), count, ticket);
    }

    static boolean matches(String app, String exe) {
        String id = app.toLowerCase(Locale.ROOT),
                name = exe.toLowerCase(Locale.ROOT).replaceFirst("\\.exe$", "");
        if (name.equals("spotify")) {
            return PlayerRouting.spotifySession(
                    new MediaBridge.Session("", app, "", "", false, false, false, false));
        }
        String token =
                name.equals("msedge")
                        ? "(?:msedge|microsoftedge)"
                        : java.util.regex.Pattern.quote(name);
        return id.matches(".*(?:^|[.!_\\\\/])" + token + "(?:$|[.!_\\\\/]).*");
    }

    static List<Player> list() throws Exception {
        InstalledGames.list();
        List<AudioSessions.Source> audio = AudioSessions.list();
        List<MediaBridge.Session> media;
        try {
            media = MediaBridge.list();
        } catch (Exception ex) {
            media = List.of();
            System.err.println("Sessões de mídia: " + ex.getMessage());
        }
        List<Player> result = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (AudioSessions.Source source : audio) {
            List<MediaBridge.Session> matching =
                    media.stream().filter(s -> matches(s.app(), source.executable())).toList();
            MediaBridge.Session session = matching.size() == 1 ? matching.get(0) : null;
            if (session != null) {
                used.add(session.key());
            }
            if (session != null || supportedAudio(source.executable())) {
                result.add(new Player(source, session));
            }
        }
        for (MediaBridge.Session session : media) {
            if (!used.contains(session.key())) {
                result.add(new Player(null, session));
            }
        }
        result.sort(
                Comparator.comparing(
                                (Player p) ->
                                        !p.name().toLowerCase(Locale.ROOT).contains("spotify"))
                        .thenComparing(Player::name));
        return List.copyOf(result);
    }

    static boolean supportedAudio(String exe) {
        return InstalledGames.contains(exe)
                || AppPresets.ALL.stream().anyMatch(p -> p.executable().equalsIgnoreCase(exe))
                || Set.of(
                                "music.ui.exe",
                                "microsoft.media.player.exe",
                                "winamp.exe",
                                "foobar2000.exe",
                                "aimp.exe")
                        .contains(exe.toLowerCase(Locale.ROOT));
    }

    static void applicationClicks(String exe, int count) throws Exception {
        long ticket = AppAccess.ticket();
        AudioSessions.Source source = AudioSessions.application(exe);
        List<Player> choices =
                list().stream().filter(p -> AudioSessions.same(p.audio(), source)).toList();
        if (choices.size() == 1 && choices.get(0).media() != null) {
            MediaBridge.command(choices.get(0).media(), count, ticket);
            return;
        }
        if (count == 1) {
            AudioSessions.toggleMute(source, ticket);
        } else {
            throw new IllegalStateException(
                    "Esse aplicativo permite ajustar e silenciar o áudio, mas não expõe controles de faixa.");
        }
    }

    static Player target() throws Exception {
        Player selected = chosen;
        String
                exe =
                        selected == null || selected.audio() == null
                                ? ""
                                : selected.audio().executable(),
                app = selected == null || selected.media() == null ? "" : selected.media().app();
        if (selected == null
                && java.nio.file.Files.exists(AppPaths.config("selected-player.properties"))) {
            Properties p = new Properties();
            try (var in =
                    new java.io.ByteArrayInputStream(
                            SecureFiles.read(
                                    AppPaths.config("selected-player.properties"), 16384))) {
                p.load(in);
            }
            exe = p.getProperty("exe", "");
            app = p.getProperty("app", "");
        }
        final String wantedExe = exe, wantedApp = app;
        List<Player> choices = list();
        List<Player> matches =
                choices.stream()
                        .filter(
                                p ->
                                        !wantedExe.isBlank()
                                                ? p.audio() != null
                                                        && p.audio()
                                                                .executable()
                                                                .equalsIgnoreCase(wantedExe)
                                                : !wantedApp.isBlank()
                                                        && p.media() != null
                                                        && p.media().app().equals(wantedApp))
                        .toList();
        if (matches.isEmpty() && wantedExe.equalsIgnoreCase("spotify.exe")) {
            matches = choices.stream().filter(PlayerRouting::spotify).toList();
        }
        if (wantedExe.isBlank() && wantedApp.isBlank()) {
            matches = choices.stream().filter(PlayerRouting::spotify).toList();
        }
        if (matches.size() != 1) {
            throw new IllegalStateException(
                    "O player escolhido não está disponível ou há várias sessões dele. Abra-o e selecione a sessão em Players e aparelhos.");
        }
        chosen = matches.get(0);
        return chosen;
    }

    private static boolean spotifySelected() throws Exception {
        Player selected = chosen;
        if (selected != null) {
            return PlayerRouting.spotify(selected);
        }
        java.nio.file.Path file = AppPaths.config("selected-player.properties");
        if (!java.nio.file.Files.exists(file)) {
            return true;
        }
        Properties p = new Properties();
        try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(file, 16384))) {
            p.load(in);
        }
        String exe = p.getProperty("exe", ""), app = p.getProperty("app", "");
        return exe.equalsIgnoreCase("spotify.exe")
                || exe.isBlank()
                        && (app.isBlank()
                                || PlayerRouting.spotifySession(
                                        new MediaBridge.Session(
                                                "", app, "", "", false, false, false, false)));
    }

    static int volume(int delta) throws Exception {
        long ticket = AppAccess.ticket();
        Player selected = target();
        AppAccess.require(ticket);
        if (selected.audio() == null) {
            throw new IllegalStateException(
                    "O player ainda não criou uma sessão de áudio. Toque uma faixa por alguns segundos e atualize a lista.");
        }
        return AudioSessions.adjust(selected.audio(), delta, ticket);
    }

    static void clicks(int count) throws Exception {
        long ticket = AppAccess.ticket();
        Player selected;
        try {
            selected = target();
        } catch (IllegalStateException ex) {
            if (spotifySelected()) {
                spotifyClicks(count, ticket);
                return;
            }
            throw ex;
        }
        if (PlayerRouting.spotify(selected)) {
            spotifyClicks(count, ticket);
            return;
        }
        if (selected.media() == null) {
            throw new IllegalStateException(
                    "O aplicativo não expõe controles de reprodução ao Windows. Use seus controles próprios; o volume por aplicativo continua disponível.");
        }
        MediaBridge.command(selected.media(), count, ticket);
    }
}

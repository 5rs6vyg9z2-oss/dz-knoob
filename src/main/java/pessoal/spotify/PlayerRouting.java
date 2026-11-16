package pessoal.spotify;

/** A aparência manual nunca concede acesso a uma API. */
final class PlayerRouting {
    enum Route {
        SPOTIFY_API,
        LOCAL_AUDIO,
        REAUTHORIZE,
        UNCONFIRMED
    }

    static boolean savedSpotify(String account) {
        return "Local: Player: Spotify".equalsIgnoreCase(account)
                || "Local: Player: spotify.exe".equalsIgnoreCase(account);
    }

    static boolean spotify(LocalPlayers.Player player) {
        if (player == null) {
            return false;
        }
        if (player.audio() != null && player.audio().executable().equalsIgnoreCase("spotify.exe")) {
            return true;
        }
        return spotifySession(player.media());
    }

    static boolean spotifySession(MediaBridge.Session session) {
        if (session == null) {
            return false;
        }
        String id = session.app();
        return id.equalsIgnoreCase("Spotify")
                || id.equalsIgnoreCase("Spotify.exe")
                || id.equalsIgnoreCase("SpotifyAB.SpotifyMusic_zpdnekdrzrea0")
                || id.equalsIgnoreCase("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify");
    }

    static Route decide(
            LocalPlayers.Player player,
            boolean connected,
            String plan,
            boolean playbackAuthorized) {
        if (!spotify(player) || !connected) {
            return Route.LOCAL_AUDIO;
        }
        if (ControlMode.free(plan)) {
            return Route.LOCAL_AUDIO;
        }
        if (!"premium".equalsIgnoreCase(plan)) {
            return Route.UNCONFIRMED;
        }
        return playbackAuthorized ? Route.SPOTIFY_API : Route.REAUTHORIZE;
    }

    static void verify() {
        LocalPlayers.Player spotify = PlayerProfile.spotifyPlayer(),
                browser =
                        new LocalPlayers.Player(
                                new AudioSessions.Source("fixture", 1, "chrome.exe", 1, 50, false),
                                null);
        if (decide(spotify, true, "premium", true) != Route.SPOTIFY_API
                || decide(spotify, true, "premium", false) != Route.REAUTHORIZE
                || decide(spotify, true, "free", true) != Route.LOCAL_AUDIO
                || decide(spotify, true, "unknown", true) != Route.UNCONFIRMED
                || decide(browser, true, "premium", true) != Route.LOCAL_AUDIO
                || decide(spotify, false, "premium", true) != Route.LOCAL_AUDIO) {
            throw new AssertionError("Roteamento incorreto");
        }
        if (!savedSpotify("Local: Player: Spotify")
                || savedSpotify("Local: Player: Chrome")
                || savedSpotify("Local: Este computador")
                || savedSpotify("Local: Player: Spotify falso")) {
            throw new AssertionError("Migração mudou outro destino");
        }
        System.out.println(
                "Roteamento: Spotify Premium autorizado usa API; Free usa áudio local; escopo de perfil e plano desconhecido não concedem controle oficial.");
    }
}

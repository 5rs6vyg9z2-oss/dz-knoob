package pessoal.spotify;

import java.net.URI;

/** Regressões sem navegador real, sessão pessoal, tokens ou chamadas ao Spotify. */
class VerifySpotifyLogin {
    public static void main(String[] args) throws Exception {
        String saved = "a".repeat(32), override = "b".repeat(32), bundled = "c".repeat(32);
        if (!SpotifyAuthorization.clientId(saved, override, bundled).equals(saved)
                || !SpotifyAuthorization.clientId("", override, bundled).equals(override)
                || !SpotifyAuthorization.clientId(" ", "", bundled).equals(bundled)
                || !SpotifyAuthorization.clientId("inválido", "${unresolved}", "").isEmpty()) {
            throw new AssertionError("Resolução do identificador público do aplicativo falhou");
        }
        URI valid = URI.create("https://accounts.spotify.com/authorize?client_id=fixture");
        int[] calls = {0, 0};
        SpotifyAuthorization.open(valid, value -> calls[0]++, value -> calls[1]++);
        if (calls[0] != 1 || calls[1] != 0) {
            throw new AssertionError("Abertura bem-sucedida repetiu a autorização");
        }
        SpotifyAuthorization.open(
                valid,
                value -> {
                    throw new UnsupportedOperationException();
                },
                value -> calls[1]++);
        if (calls[1] != 1) {
            throw new AssertionError("Falha do Java não usou abertura nativa do Windows");
        }
        for (String url :
                new String[] {
                    "http://accounts.spotify.com/authorize",
                    "https://accounts.spotify.com.evil.test/authorize",
                    "https://user@accounts.spotify.com/authorize",
                    "https://accounts.spotify.com:8443/authorize",
                    "https://accounts.spotify.com/authorize#fragment"
                }) {
            try {
                SpotifyAuthorization.open(
                        URI.create(url),
                        value -> {
                            throw new AssertionError("URL inválida abriu");
                        },
                        value -> {
                            throw new AssertionError("URL inválida abriu");
                        });
                throw new AssertionError("URL inválida aceita");
            } catch (IllegalArgumentException expected) {
            }
        }
        System.out.println(
                "SPOTIFY_LOGIN_OK: configuração pública, fallback do navegador e rejeição de URLs inválidas.");
    }
}

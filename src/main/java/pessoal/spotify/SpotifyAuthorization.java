package pessoal.spotify;

import com.sun.jna.platform.win32.Shell32;

import java.awt.Desktop;
import java.net.URI;
import java.util.Properties;

/** Identificação pública do aplicativo e abertura do consentimento oficial por PKCE. */
final class SpotifyAuthorization {
    private static final String BUNDLED_CLIENT = bundledClient();

    private static String bundledClient() {
        Properties values = new Properties();
        try (var input =
                SpotifyAuthorization.class.getResourceAsStream("/app-version.properties")) {
            if (input != null) {
                values.load(input);
            }
        } catch (java.io.IOException ignored) {
            // Um pacote sem configuração continua oferecendo o controle local.
        }
        return values.getProperty("spotify.clientId", "");
    }

    static String clientId(String saved) {
        return clientId(saved, System.getProperty("knoob.spotifyClientId", ""), BUNDLED_CLIENT);
    }

    static String clientId(String saved, String override, String bundled) {
        for (String candidate : new String[] {saved, override, bundled}) {
            if (candidate != null && candidate.strip().matches("[a-fA-F0-9]{32}")) {
                return candidate.strip();
            }
        }
        return "";
    }

    interface Opener {
        void open(URI uri) throws Exception;
    }

    static void open(URI uri) throws Exception {
        open(
                uri,
                value -> {
                    if (!Desktop.isDesktopSupported()
                            || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                        throw new IllegalStateException("Navegador indisponível pelo Java.");
                    }
                    Desktop.getDesktop().browse(value);
                },
                value -> {
                    var result =
                            Shell32.INSTANCE.ShellExecute(
                                    null, "open", value.toASCIIString(), null, null, 1);
                    if (result == null || result.longValue() <= 32) {
                        throw new IllegalStateException(
                                "O Windows não conseguiu abrir seu navegador. Use Copiar link.");
                    }
                });
    }

    static void open(URI uri, Opener primary, Opener fallback) throws Exception {
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !"accounts.spotify.com".equalsIgnoreCase(uri.getHost())
                || !"/authorize".equals(uri.getPath())
                || uri.getUserInfo() != null
                || uri.getFragment() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) {
            throw new IllegalArgumentException("Endereço de autorização Spotify inválido.");
        }
        try {
            primary.open(uri);
        } catch (Exception unavailable) {
            fallback.open(uri);
        }
    }
}

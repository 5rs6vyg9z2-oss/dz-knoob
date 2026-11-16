package pessoal.spotify;

import java.awt.Desktop;
import java.net.URI;
import java.util.*;

/** URLs oficiais fixas: nenhuma senha ou assinatura é recebida pelo DZ KnooB. */
final class MusicServices {
    record Service(String name, String url, String hint) {}

    static final List<Service> ALL =
            List.of(
                    new Service(
                            "Spotify",
                            "https://open.spotify.com/",
                            "Free ou Premium • controle local; API requer Premium"),
                    new Service(
                            "YouTube Music",
                            "https://music.youtube.com/",
                            "Login Google no serviço • controles locais"),
                    new Service(
                            "YouTube",
                            "https://www.youtube.com/",
                            "Conta e plano definidos no YouTube • controles locais"),
                    new Service(
                            "SoundCloud",
                            "https://soundcloud.com/",
                            "Entre na conta no site oficial • controles locais"),
                    new Service(
                            "Deezer",
                            "https://www.deezer.com/",
                            "Plano e disponibilidade definidos pelo serviço"),
                    new Service(
                            "TIDAL",
                            "https://listen.tidal.com/",
                            "Assinatura definida pelo serviço • controles locais"),
                    new Service(
                            "Apple Music",
                            "https://music.apple.com/",
                            "Conta Apple e assinatura no serviço • controles locais"),
                    new Service(
                            "Amazon Music",
                            "https://music.amazon.com/",
                            "Conta Amazon e plano no serviço • controles locais"));

    static void open(Service service) throws Exception {
        if (!ALL.contains(service)) {
            throw new IllegalArgumentException("Serviço inválido.");
        }
        URI uri = URI.create(service.url());
        if (!uri.getScheme().equals("https") || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("URL inválida.");
        }
        Desktop.getDesktop().browse(uri);
    }

    static void verify() {
        for (Service service : ALL) {
            if (!service.url().startsWith("https://")
                    || URI.create(service.url()).getUserInfo() != null) {
                throw new AssertionError("Serviço inseguro");
            }
        }
        for (String value :
                List.of(
                        "file:///C:/Windows/win.ini",
                        "javascript:alert(1)",
                        "https://evil.example/")) {
            try {
                open(new Service("fake", value, ""));
                throw new AssertionError("Serviço externo aceito");
            } catch (IllegalArgumentException expected) {
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        }
        System.out.println("Serviços: URLs oficiais fixas e entradas externas recusadas.");
    }
}

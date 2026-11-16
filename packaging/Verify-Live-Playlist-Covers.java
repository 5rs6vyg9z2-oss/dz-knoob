import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.nio.file.*;

import javax.imageio.ImageIO;

class VerifyLivePlaylistCovers {
    public static void main(String[] args) throws Exception {
        Class<?> a = Class.forName("pessoal.spotify.SpotifyApi");
        var ctor = a.getDeclaredConstructor(Path.class);
        ctor.setAccessible(true);
        Object api = ctor.newInstance(Path.of("config/spotify.properties"));
        var connect = a.getDeclaredMethod("connectSaved");
        connect.setAccessible(true);
        connect.invoke(api);
        var playlists = a.getDeclaredMethod("playlists", int.class);
        playlists.setAccessible(true);
        Object page = playlists.invoke(api, 0);
        var items = page.getClass().getDeclaredMethod("items");
        items.setAccessible(true);
        var imageLoader =
                Class.forName("pessoal.spotify.MediaImages")
                        .getDeclaredMethod("load", String.class);
        imageLoader.setAccessible(true);
        int fetched = 0;
        for (Object playlist : (java.util.List<?>) items.invoke(page)) {
            var image = playlist.getClass().getDeclaredMethod("image");
            image.setAccessible(true);
            String url = (String) image.invoke(playlist);
            if (url.isBlank()) {
                continue;
            }
            BufferedImage bitmap = (BufferedImage) imageLoader.invoke(null, url);
            if (bitmap != null) {
                fetched++;
                if (fetched == 1) {
                    ImageIO.write(
                            bitmap, "png", Path.of("target/real-playlist-cover.png").toFile());
                }
            }
            if (fetched == 3) {
                break;
            }
        }
        if (fetched == 0) {
            throw new AssertionError("Nenhuma capa real carregada");
        }
        System.out.println(
                "REAL_PLAYLIST_COVERS_OK: "
                        + fetched
                        + " capas da biblioteca carregadas; nenhum token exportado.");
    }
}

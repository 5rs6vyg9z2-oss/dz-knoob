package pessoal.spotify;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.nio.file.*;

import javax.imageio.ImageIO;

class VerifyPlaylistImages {
    public static void main(String[] args) throws Exception {
        int checks = 0;
        for (String bad :
                new String[] {
                    "http://i.scdn.co/image/a",
                    "https://i.scdn.co.evil.example/image/a",
                    "https://evil.example/i.scdn.co/a",
                    "https://i.scdn.co@evil.example/a",
                    "https://127.0.0.1/a",
                    "file:///C:/Windows/a",
                    "https://i.scdn.co:8888/a",
                    "https://i.scdn.co/a#fragment",
                    "https://evilspotifycdn.com/a",
                    "https://i.scdn.co/a\r\nX: evil"
                }) {
            boolean allowed;
            try {
                allowed = MediaImages.allowed(URI.create(bad));
            } catch (IllegalArgumentException ex) {
                allowed = false;
            }
            if (allowed) {
                throw new AssertionError(bad);
            }
            checks++;
        }
        for (String good :
                new String[] {
                    "https://i.scdn.co/image/a",
                    "https://mosaic.scdn.co/a",
                    "https://image-cdn-ak.spotifycdn.com/image/a"
                }) {
            if (!MediaImages.allowed(URI.create(good))) {
                throw new AssertionError();
            }
            checks++;
        }
        var result =
                HttpJson.object(
                        "{\"images\":[{\"url\":\"https://evil.example/a\",\"width\":300},{\"url\":\"https://i.scdn.co/image/large\",\"width\":640},{\"url\":\"https://i.scdn.co/image/small\",\"width\":300}]}");
        if (!SpotifyApi.playlistImage(result).endsWith("small")) {
            throw new AssertionError("Capa escolhida incorreta");
        }
        checks++;
        if (!SpotifyApi.playlistImage(HttpJson.object("{\"images\":null}")).isEmpty()) {
            throw new AssertionError();
        }
        checks++;
        if (MediaImages.decode(new byte[2000001]) != null) {
            throw new AssertionError("Limite de bytes ignorado");
        }
        checks++;
        if (MediaImages.decode(new byte[] {1, 2, 3}) != null) {
            throw new AssertionError("Imagem inválida aceita");
        }
        checks++;
        for (int side : new int[] {32, 2100}) {
            BufferedImage source = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = source.createGraphics();
            g.setColor(new Color(30, 215, 96));
            g.fillRect(0, 0, side, side);
            g.setColor(Color.BLACK);
            g.fillOval(5, 5, side - 10, side - 10);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(source, "png", out);
            var image = MediaImages.decode(out.toByteArray());
            if ((side == 32) != (image != null)) {
                throw new AssertionError("Limite de pixels incorreto");
            }
            checks++;
            if (side == 32) {
                var card =
                        PlaylistUi.row(
                                new SpotifyApi.Playlist(
                                        "Night Drive",
                                        "Sua conta",
                                        "spotify:playlist:0123456789ABCDEFGHIJKL"),
                                true,
                                false,
                                image);
                card.setSize(230, 300);
                BufferedImage rendered = new BufferedImage(230, 300, BufferedImage.TYPE_INT_RGB);
                Graphics2D paint = rendered.createGraphics();
                card.paint(paint);
                paint.dispose();
                ImageIO.write(rendered, "png", Path.of("playlist-cover.png").toFile());
            }
        }
        System.out.println(
                "PLAYLIST_IMAGES_OK: "
                        + checks
                        + " verificações de URLs, capas, decodificação e limites.");
    }
}

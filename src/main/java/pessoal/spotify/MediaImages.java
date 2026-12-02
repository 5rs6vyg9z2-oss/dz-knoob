package pessoal.spotify;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

final class MediaImages {
    private static final HttpClient CLIENT =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    static BufferedImage load(String url) throws Exception {
        if (url.isBlank()) {
            return null;
        }
        URI uri = URI.create(url);
        if (!allowed(uri)) {
            return null;
        }
        var response =
                CLIENT.send(
                        HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).GET().build(),
                        HttpJson.bytes(2_000_000));
        return response.statusCode() != 200 ? null : decode(response.body());
    }

    static boolean allowed(URI uri) {
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || host == null
                || uri.getRawUserInfo() != null
                || uri.getFragment() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)
                || uri.toString().length() > 4096) {
            return false;
        }
        host = host.toLowerCase(java.util.Locale.ROOT);
        return host.endsWith(".scdn.co") || host.endsWith(".spotifycdn.com");
    }

    static BufferedImage decode(byte[] bytes) throws Exception {
        if (bytes.length > 2_000_000) {
            return null;
        }
        try (ImageInputStream input =
                ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                return null;
            }
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0
                        || height <= 0
                        || width > 4096
                        || height > 4096
                        || (long) width * height > 4_000_000) {
                    return null;
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }
}

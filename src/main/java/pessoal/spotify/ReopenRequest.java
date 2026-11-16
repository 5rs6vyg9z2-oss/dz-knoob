package pessoal.spotify;

import java.nio.file.*;

/** Um único byte significa abrir a janela. Conteúdo externo nunca vira comando. */
final class ReopenRequest {
    static boolean take(Path file) {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            byte[] data = SecureFiles.read(file, 1);
            return data.length == 1 && data[0] == 1;
        } catch (Exception invalid) {
            return false;
        } finally {
            try {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                        || Files.isSymbolicLink(file)) {
                    Files.deleteIfExists(file);
                }
            } catch (Exception ignored) {
                /* Não registrar repetidamente uma entrada hostil. */
            }
        }
    }
}

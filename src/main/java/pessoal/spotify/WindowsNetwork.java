package pessoal.spotify;

import java.io.IOException;
import java.nio.file.*;

/** Evita sockets internos em caminhos TEMP redirecionados de outros launchers. */
final class WindowsNetwork {
    static void prepare() throws IOException {
        prepare(AppPaths.config("network").getParent().resolve("ipc"));
    }

    static void prepare(Path location) throws IOException {
        Path directory = location.toAbsolutePath().normalize();
        Path existing = directory;
        while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            existing = existing.getParent();
        }
        if (existing == null || !existing.toRealPath().equals(existing)) {
            throw new IOException("Pasta de comunicação local redirecionada.");
        }
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !directory.toRealPath().equals(directory)) {
            throw new IOException("Pasta de comunicação local inválida.");
        }
        SecureFiles.privateDirectory(directory);
        // Precisa ser definido antes do primeiro Selector/HttpClient da JVM.
        System.setProperty("jdk.net.unixdomain.tmpdir", directory.toString());
    }
}

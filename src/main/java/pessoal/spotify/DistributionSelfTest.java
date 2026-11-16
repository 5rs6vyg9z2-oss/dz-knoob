package pessoal.spotify;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import javax.swing.*;

/** Regressões da distribuição; somente arquivos e perfis sintéticos. */
final class DistributionSelfTest {
    static void verify() throws Exception {
        for (String name :
                List.of(
                        "..",
                        ".",
                        "../secret",
                        "C:\\Windows\\win.ini",
                        "/etc/passwd",
                        "a/b",
                        "a\\b",
                        "secret\0.bin")) {
            try {
                AppPaths.config(name);
                throw new AssertionError("Nome de arquivo inseguro aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        Path folder = Files.createTempDirectory("dz-publication-test");
        ExecutorService requests = Executors.newSingleThreadExecutor();
        try {
            SecureFiles.privateDirectory(folder);
            Path file = folder.resolve("private.bin");
            SecureFiles.write(file, new byte[] {1, 2, 3});
            if (Files.getFileAttributeView(file, java.nio.file.attribute.AclFileAttributeView.class)
                            .getAcl()
                            .size()
                    != 1) {
                throw new AssertionError("Arquivo não privado");
            }
            SecureFiles.write(file, new byte[] {4});
            if (SecureFiles.read(file, 10)[0] != 4) {
                throw new AssertionError("Gravação atômica inválida");
            }
            SpotifyApi api = new SpotifyApi(folder.resolve("account.properties"));
            SwingUtilities.invokeAndWait(
                    () -> {
                        ControlPanel panel =
                                new ControlPanel(
                                        api,
                                        null,
                                        requests,
                                        requests,
                                        () -> {},
                                        () -> {},
                                        value -> {},
                                        value -> {},
                                        () -> 2);
                        try {
                            panel.verifyUntrustedProfile();
                            new LocalControlPanel().verifyUntrustedWindow();
                            PlayersPanel players = new PlayersPanel(() -> {});
                            try {
                                players.verifyUntrusted();
                            } finally {
                                players.close();
                            }
                        } finally {
                            panel.dispose();
                        }
                    });
            try (var stream =
                    DistributionSelfTest.class.getResourceAsStream("AudioSpectrum.class")) {
                if (stream != null) {
                    throw new AssertionError("Captura de áudio presente na distribuição");
                }
            }
        } finally {
            requests.shutdownNow();
            try (var files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    Files.deleteIfExists(file);
                }
            }
            Files.delete(folder);
        }
        System.out.println(
                "Distribuição: nomes de arquivo hostis, ACL privada, escrita atômica, HTML no perfil e ausência de captura de áudio verificados.");
    }
}

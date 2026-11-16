package pessoal.spotify;

import java.io.IOException;
import java.nio.file.*;

/** Instalado: dados privados do usuário, fora do diretório do programa. */
final class AppPaths {
    private static final boolean INSTALLED = Boolean.getBoolean("knoob.installed");
    private static final Path ROOT = root();

    private static Path root() {
        if (!INSTALLED) {
            return Path.of("").toAbsolutePath().normalize();
        }
        String local = System.getenv("LOCALAPPDATA");
        if (local == null || local.isBlank() || !Path.of(local).isAbsolute()) {
            throw new IllegalStateException("Pasta de dados do Windows indisponível.");
        }
        return Path.of(local, "DZ KnooB").toAbsolutePath().normalize();
    }

    static Path config(String name) {
        return child("config", name);
    }

    static Path log() {
        return child("logs", "dz-knoob.log");
    }

    static Path lock() {
        return child("config", "instance.lock");
    }

    static Path updates() throws IOException {
        Path folder = ROOT.resolve("updates");
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)
                && (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)
                        || Files.isSymbolicLink(folder))) {
            throw new IOException("Pasta de atualização inválida.");
        }
        Files.createDirectories(folder);
        if (!folder.toRealPath().equals(folder.toAbsolutePath().normalize())) {
            throw new IOException("Pasta de atualização redirecionada.");
        }
        SecureFiles.privateDirectory(folder);
        return folder;
    }

    private static Path child(String folder, String name) {
        if (!name.matches("[a-zA-Z0-9.-]+") || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("Nome de arquivo inválido.");
        }
        return ROOT.resolve(folder).resolve(name);
    }

    static void prepare() throws IOException {
        if (!INSTALLED) {
            return;
        }
        for (Path directory : new Path[] {ROOT, ROOT.resolve("config"), ROOT.resolve("logs")}) {
            if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)
                    && (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                            || Files.isSymbolicLink(directory))) {
                throw new IOException("Pasta de dados inválida.");
            }
            Files.createDirectories(directory);
            if (!directory.toRealPath().equals(directory.toAbsolutePath().normalize())) {
                throw new IOException(
                        "Pasta de dados não pode redirecionar para outra localização.");
            }
            SecureFiles.privateDirectory(directory);
        }
    }
}

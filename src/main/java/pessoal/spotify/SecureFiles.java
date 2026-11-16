package pessoal.spotify;

import com.sun.jna.platform.win32.Crypt32Util;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;

final class SecureFiles {
    private static void directParent(Path path) throws IOException {
        Path parent = path.toAbsolutePath().normalize().getParent();
        while (parent != null && !Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
            parent = parent.getParent();
        }
        if (parent == null || !parent.toRealPath().equals(parent)) {
            throw new IOException("Pasta de configuração redirecionada.");
        }
    }

    static byte[] read(Path file, int maximum) throws IOException {
        if (maximum < 0 || maximum > 16 * 1024 * 1024) {
            throw new IllegalArgumentException("Limite de leitura inválido.");
        }
        directParent(file);
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Arquivo de configuração inválido.");
        }
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(maximum + 1);
            if (bytes.length > maximum) {
                throw new IOException("Arquivo de configuração excede o limite.");
            }
            return bytes;
        }
    }

    static void write(Path file, byte[] bytes) throws IOException {
        Path target = file.toAbsolutePath().normalize(), parent = target.getParent();
        directParent(target);
        Files.createDirectories(parent);
        directParent(target);
        if (Files.isSymbolicLink(target)) {
            throw new IOException("Configuração não pode ser um link.");
        }
        Path temporary = Files.createTempFile(parent, ".knoob-", ".tmp");
        try {
            privateAcl(temporary);
            Files.write(temporary, bytes, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(
                        temporary,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            privateAcl(target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static void privateAcl(Path file) throws IOException {
        AclFileAttributeView view =
                Files.getFileAttributeView(
                        file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            throw new IOException("O sistema de arquivos precisa oferecer ACL Windows.");
        }
        UserPrincipal owner = view.getOwner();
        view.setAcl(
                List.of(
                        AclEntry.newBuilder()
                                .setType(AclEntryType.ALLOW)
                                .setPrincipal(owner)
                                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                                .build()));
    }

    static void privateDirectory(Path directory) throws IOException {
        AclFileAttributeView view =
                Files.getFileAttributeView(
                        directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            throw new IOException("A pasta precisa oferecer ACL Windows.");
        }
        view.setAcl(
                List.of(
                        AclEntry.newBuilder()
                                .setType(AclEntryType.ALLOW)
                                .setPrincipal(view.getOwner())
                                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                                .setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT)
                                .build()));
    }

    static void protect(Path file, byte[] plain) throws IOException {
        write(file, Crypt32Util.cryptProtectData(plain));
    }

    static byte[] unprotect(Path file, int maximum) throws IOException {
        byte[] plain = Crypt32Util.cryptUnprotectData(read(file, maximum + 4096));
        if (plain.length > maximum) {
            throw new IOException("Credencial excede o limite.");
        }
        return plain;
    }
}

package pessoal.spotify;

import com.sun.jna.platform.win32.Crypt32Util;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.prefs.Preferences;

/**
 * Sessão DPAPI sem expiração; uma revogação fora da pasta impede restaurar um login já encerrado.
 */
final class RememberedLogin {
    private static final String PREFIX = "Spotfy KnooB session v3\n",
            OLD_PREFIX = "Spotfy KnooB session v2\n";
    private static final Preferences REVOKED =
            Preferences.userRoot().node("pessoal/spotfy-knoob/login");
    private final Path file;

    RememberedLogin(Path file) {
        this.file = file;
    }

    private String key() {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            file.toAbsolutePath()
                                                    .normalize()
                                                    .toString()
                                                    .toLowerCase(Locale.ROOT)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    void save(String account) throws Exception {
        if (account == null
                || account.isBlank()
                || account.length() > 1024
                || account.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Conta inválida.");
        }
        String nonce = UUID.randomUUID().toString();
        REVOKED.put(key() + ".pending", nonce);
        REVOKED.flush();
        SecureFiles.protect(
                file, (PREFIX + nonce + "\n" + account).getBytes(StandardCharsets.UTF_8));
        REVOKED.put(key(), nonce);
        REVOKED.remove(key() + ".pending");
        REVOKED.flush();
    }

    String account() {
        if (!Files.exists(file)) {
            return "";
        }
        try {
            String data = new String(SecureFiles.unprotect(file, 8192), StandardCharsets.UTF_8),
                    expected = REVOKED.get(key(), null);
            if (data.startsWith(PREFIX)) {
                String[] parts = data.substring(PREFIX.length()).split("\n", 2);
                if (parts.length == 2
                        && validNonce(parts[0], expected)
                        && !parts[1].isBlank()
                        && parts[1].length() <= 1024
                        && parts[1].codePoints().noneMatch(Character::isISOControl)) {
                    finishRecovery(parts[0]);
                    return parts[1];
                }
                return "";
            }
            if (expected != null) {
                return "";
            }
            String account;
            if (data.startsWith(OLD_PREFIX)) {
                account = data.substring(OLD_PREFIX.length());
            } else {
                String[] old = data.split("\n", 2);
                if (old.length != 2 || !old[0].matches("[0-9]+")) {
                    return "";
                }
                account = old[1];
            }
            save(account);
            return account;
        } catch (Exception ignored) {
            return "";
        }
    }

    private boolean validNonce(String nonce, String expected) {
        String pending = REVOKED.get(key() + ".pending", null);
        return expected != null
                        && MessageDigest.isEqual(
                                expected.getBytes(StandardCharsets.UTF_8),
                                nonce.getBytes(StandardCharsets.UTF_8))
                || pending != null
                        && MessageDigest.isEqual(
                                pending.getBytes(StandardCharsets.UTF_8),
                                nonce.getBytes(StandardCharsets.UTF_8));
    }

    private void finishRecovery(String nonce) throws Exception {
        String pending = REVOKED.get(key() + ".pending", null);
        if (pending == null) {
            return;
        }
        if (pending.equals(nonce)) {
            REVOKED.put(key(), nonce);
        }
        REVOKED.remove(key() + ".pending");
        REVOKED.flush();
    }

    static void verifyCrashRecovery() throws Exception {
        Path folder = Files.createTempDirectory("knoob-crash-session"),
                file = folder.resolve("session.bin");
        RememberedLogin session = new RememberedLogin(file);
        try {
            session.save("Local: fixture");
            String pending = UUID.randomUUID().toString();
            REVOKED.put(session.key() + ".pending", pending);
            REVOKED.flush();
            if (!session.account().equals("Local: fixture")) {
                throw new AssertionError("Queda antes da gravação perdeu login");
            }
            byte[] old = Files.readAllBytes(file);
            REVOKED.put(session.key() + ".pending", pending);
            REVOKED.flush();
            SecureFiles.protect(
                    file,
                    (PREFIX + pending + "\nPremium: fixture").getBytes(StandardCharsets.UTF_8));
            if (!new RememberedLogin(file).account().equals("Premium: fixture")) {
                throw new AssertionError("Queda após gravação perdeu login");
            }
            byte[] copied = Files.readAllBytes(file);
            Files.write(file, old);
            if (!session.account().isEmpty()) {
                throw new AssertionError("Recuperação aceitou sessão antiga substituída");
            }
            Files.write(file, copied);
            session.clear();
            Files.write(file, copied);
            if (!session.account().isEmpty()) {
                throw new AssertionError("Sessão pendente sobreviveu ao logout");
            }
        } finally {
            Files.deleteIfExists(file);
            Files.delete(folder);
            REVOKED.remove(session.key());
            REVOKED.remove(session.key() + ".pending");
            REVOKED.flush();
        }
        System.out.println(
                "Desligamento inesperado: login recuperado antes/depois da gravação; logout continua revogando cópias pendentes.");
    }

    void clear() throws Exception {
        REVOKED.remove(key() + ".pending");
        REVOKED.put(key(), "revoked-" + UUID.randomUUID());
        REVOKED.flush();
        Files.deleteIfExists(file);
        Files.deleteIfExists(file.resolveSibling(file.getFileName() + ".tmp"));
    }

    static void verify() throws Exception {
        Path folder = Files.createTempDirectory("knoob-session-test"),
                file = folder.resolve("session.bin"),
                legacyFile = folder.resolve("legacy.bin");
        RememberedLogin session = new RememberedLogin(file),
                legacy = new RememberedLogin(legacyFile);
        try {
            session.save("Spotify: conta de teste");
            if (!new RememberedLogin(file).account().equals("Spotify: conta de teste")) {
                throw new AssertionError("Sessão não persistiu");
            }
            byte[] copied = Files.readAllBytes(file);
            session.clear();
            Files.write(file, copied);
            if (!session.account().isEmpty()) {
                throw new AssertionError("Cópia de sessão revogada foi aceita");
            }
            Files.write(
                    legacyFile,
                    Crypt32Util.cryptProtectData(
                            "1\nGoogle: conta antiga".getBytes(StandardCharsets.UTF_8)));
            if (!legacy.account().equals("Google: conta antiga")) {
                throw new AssertionError("Migração de sessão antiga");
            }
            legacy.clear();
            Files.write(
                    legacyFile,
                    Crypt32Util.cryptProtectData(
                            "1\nGoogle: conta antiga".getBytes(StandardCharsets.UTF_8)));
            if (!legacy.account().isEmpty()) {
                throw new AssertionError("Migração reviveu sessão encerrada");
            }
            Files.write(file, new byte[] {1, 2, 3});
            if (!session.account().isEmpty()) {
                throw new AssertionError("Sessão inválida aceita");
            }
            System.out.println(
                    "Acesso permanente verificado: reabertura, migração, logout, replay revogado e sessão inválida.");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(legacyFile);
            Files.delete(folder);
            REVOKED.remove(session.key());
            REVOKED.remove(session.key() + ".pending");
            REVOKED.remove(legacy.key());
            REVOKED.remove(legacy.key() + ".pending");
            REVOKED.flush();
        }
    }
}

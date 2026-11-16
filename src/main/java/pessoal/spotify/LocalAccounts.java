package pessoal.spotify;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Contas deste computador. Nunca persiste a senha, apenas salt e derivação PBKDF2. */
final class LocalAccounts {
    private final Path file;

    LocalAccounts(Path file) {
        this.file = file;
    }

    private static String email(String value) {
        String email = value.strip().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException("Digite um e-mail válido.");
        }
        return email;
    }

    private Properties read() throws Exception {
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(file, 65536))) {
                p.load(in);
            }
        }
        return p;
    }

    private static String key(String email) throws Exception {
        return HexFormat.of()
                .formatHex(
                        MessageDigest.getInstance("SHA-256")
                                .digest(email.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] hash(char[] password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    synchronized String register(String value, char[] password) throws Exception {
        String email = email(value);
        if (password.length < 10 || password.length > 128) {
            throw new IllegalArgumentException("Use uma senha de 10 a 128 caracteres.");
        }
        Properties p = read();
        String key = key(email);
        if (p.containsKey(key + ".hash")) {
            throw new IllegalArgumentException("Esta conta já existe. Use Entrar.");
        }
        byte[] salt = new byte[24];
        new SecureRandom().nextBytes(salt);
        p.setProperty(key + ".email", email);
        p.setProperty(key + ".salt", Base64.getEncoder().encodeToString(salt));
        p.setProperty(key + ".hash", Base64.getEncoder().encodeToString(hash(password, salt)));
        p.setProperty(key + ".algorithm", "PBKDF2-HMAC-SHA256:600000");
        try (var out = new java.io.ByteArrayOutputStream()) {
            p.store(out, "DZ KnooB - contas locais; senhas nunca armazenadas");
            SecureFiles.write(file, out.toByteArray());
        }
        return email;
    }

    synchronized String login(String value, char[] password) throws Exception {
        String email = email(value), key = key(email);
        Properties p = read();
        if (password.length > 128) {
            throw new IllegalArgumentException("E-mail ou senha incorretos.");
        }
        byte[] salt =
                p.containsKey(key + ".salt")
                        ? Base64.getDecoder().decode(p.getProperty(key + ".salt"))
                        : new byte[24];
        byte[] actual = hash(password, salt),
                expected =
                        p.containsKey(key + ".hash")
                                ? Base64.getDecoder().decode(p.getProperty(key + ".hash"))
                                : new byte[32];
        if (!MessageDigest.isEqual(actual, expected)) {
            throw new IllegalArgumentException("E-mail ou senha incorretos.");
        }
        return email;
    }

    static void verify() throws Exception {
        Path folder = Files.createTempDirectory("knoob-auth-test"),
                file = folder.resolve("accounts.properties");
        try {
            LocalAccounts store = new LocalAccounts(file);
            char[] password = (java.util.UUID.randomUUID() + "!Aa1").toCharArray();
            store.register("Teste@example.com", password);
            if (!new LocalAccounts(file)
                    .login("teste@example.com", password)
                    .equals("teste@example.com")) {
                throw new AssertionError();
            }
            try {
                store.login("teste@example.com", (java.util.UUID.randomUUID() + "!Bb2").toCharArray());
                throw new AssertionError();
            } catch (IllegalArgumentException expected) {
            }
            try {
                store.register("teste@example.com", password);
                throw new AssertionError();
            } catch (IllegalArgumentException expected) {
            }
            if (Files.readString(file).contains(new String(password))) {
                throw new AssertionError("Senha em texto puro");
            }
            Arrays.fill(password, '\0');
            System.out.println(
                    "Cadastro, hash persistido, senha incorreta e conta duplicada verificados.");
        } finally {
            Files.deleteIfExists(file);
            Files.delete(folder);
        }
    }
}

package pessoal.spotify;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.swing.*;

/** Perfil visual local: nunca representa login ou autorização no serviço. */
final class PlayerProfile {
    record Identity(String name, String service, BufferedImage photo) {}

    private static final Map<String, Identity> cache = new HashMap<>();
    private static volatile LocalPlayers.Player displayed;

    static LocalPlayers.Player displayed() {
        return displayed;
    }

    static void display(LocalPlayers.Player player) {
        displayed = player;
    }

    static LocalPlayers.Player spotifyPlayer() {
        return new LocalPlayers.Player(
                new AudioSessions.Source("profile-only", 0, "Spotify.exe", 0, 0, false), null);
    }

    private static String key(LocalPlayers.Player player) {
        String source =
                player.audio() != null
                        ? player.audio().executable().toLowerCase(Locale.ROOT)
                        : player.media().app();
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            source.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Path file(String key, String extension) {
        return AppPaths.config("player-profile-" + key + extension);
    }

    static Identity get(LocalPlayers.Player player) {
        if (player == null) {
            return null;
        }
        String id = key(player);
        if (cache.containsKey(id)) {
            return cache.get(id);
        }
        try {
            Path path = file(id, ".properties");
            if (!Files.exists(path)) {
                return null;
            }
            if (Files.isSymbolicLink(path) || Files.size(path) > 16384) {
                throw new IOException("Perfil inválido.");
            }
            Properties p = new Properties();
            try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                p.load(in);
            }
            String name = p.getProperty("name", ""), service = p.getProperty("service", "");
            validate(name, service);
            BufferedImage photo = null;
            Path image = file(id, ".png");
            if (Files.exists(image)) {
                photo = decode(image);
            }
            Identity result = new Identity(name, service, photo);
            cache.put(id, result);
            return result;
        } catch (Exception ex) {
            return null;
        }
    }

    static void validate(String name, String service) {
        if (name == null
                || name.isBlank()
                || name.length() > 100
                || service == null
                || service.isBlank()
                || service.length() > 80
                || name.chars().anyMatch(c -> c < 32)
                || service.chars().anyMatch(c -> c < 32)) {
            throw new IllegalArgumentException(
                    "Use nome de até 100 caracteres e serviço de até 80 caracteres, sem quebras de linha.");
        }
    }

    static BufferedImage decode(Path image) throws IOException {
        if (!Files.isRegularFile(image, LinkOption.NOFOLLOW_LINKS)
                || Files.size(image) > 4 * 1024 * 1024) {
            throw new IOException("Escolha uma imagem PNG ou JPEG de até 4 MB.");
        }
        try (InputStream in = Files.newInputStream(image, LinkOption.NOFOLLOW_LINKS);
                ImageInputStream input = ImageIO.createImageInputStream(in)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Imagem inválida.");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg")) {
                    throw new IOException("Use PNG ou JPEG.");
                }
                reader.setInput(input, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w < 1 || h < 1 || w > 8192 || h > 8192 || (long) w * h > 16000000) {
                    throw new IOException("Imagem grande demais. Use até 16 megapixels.");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int sample = Math.max(1, Math.max(w, h) / 512);
                param.setSourceSubsampling(sample, sample, 0, 0);
                BufferedImage source = reader.read(0, param);
                BufferedImage result = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = result.createGraphics();
                g.setColor(UiKit.bg());
                g.fillRect(0, 0, 256, 256);
                g.setRenderingHint(
                        RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double scale = 256.0 / Math.min(source.getWidth(), source.getHeight());
                int width = (int) (source.getWidth() * scale),
                        height = (int) (source.getHeight() * scale);
                g.drawImage(source, (256 - width) / 2, (256 - height) / 2, width, height, null);
                g.dispose();
                return result;
            } finally {
                reader.dispose();
            }
        }
    }

    static void save(LocalPlayers.Player player, Identity identity) throws Exception {
        String id = key(player);
        saveAt(player, identity, file(id, ".properties"), file(id, ".png"));
    }

    static void saveAt(LocalPlayers.Player player, Identity identity, Path preferences, Path image)
            throws Exception {
        validate(identity.name(), identity.service());
        persist(preferences, image, identity);
        cache.put(key(player), identity);
        display(player);
    }

    private static void persist(Path preferences, Path image, Identity identity) throws Exception {
        Properties p = new Properties();
        p.setProperty("name", identity.name());
        p.setProperty("service", identity.service());
        try (var out = new ByteArrayOutputStream()) {
            p.store(out, "Perfil visual manual; sem credenciais");
            SecureFiles.write(preferences, out.toByteArray());
        }
        if (identity.photo() != null) {
            try (var out = new ByteArrayOutputStream()) {
                ImageIO.write(identity.photo(), "png", out);
                SecureFiles.write(image, out.toByteArray());
            }
        } else {
            Files.deleteIfExists(image);
        }
    }

    static void edit(Component owner, LocalPlayers.Player player, Runnable changed) {
        long ticket = AppAccess.ticket();
        Identity current = get(player);
        Window parent = SwingUtilities.getWindowAncestor(owner);
        if (parent instanceof JDialog) {
            parent = parent.getOwner();
        }
        JDialog dialog = new JDialog(parent, "Perfil deste player", Dialog.ModalityType.MODELESS);
        JPanel root = UiKit.card();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        JTextField name = new JTextField(current == null ? "" : current.name()),
                service = new JTextField(current == null ? player.name() : current.service());
        BufferedImage[] photo = {current == null ? null : current.photo()};
        ProfileAvatar preview = new ProfileAvatar(80);
        preview.show(new SpotifyApi.Profile(name.getText(), "", "", ""), photo[0]);
        root.add(preview);
        root.add(Box.createVerticalStrut(12));
        root.add(UiKit.label("Nome do seu perfil", 13, UiKit.WHITE));
        root.add(name);
        root.add(Box.createVerticalStrut(12));
        root.add(UiKit.label("Serviço (ex.: YouTube Music)", 13, UiKit.WHITE));
        root.add(service);
        root.add(Box.createVerticalStrut(16));
        JLabel notice =
                UiKit.label(
                        "<html>Perfil visual manual; não conecta contas.<br>Navegadores podem compartilhar o perfil entre abas.</html>",
                        12,
                        UiKit.MUTED);
        root.add(notice);
        root.add(Box.createVerticalStrut(12));
        root.add(
                UiKit.button(
                        "Avatares • música & grafite",
                        false,
                        () -> {
                            ProfilePhotoPicker.avatars(
                                    dialog,
                                    image -> {
                                        photo[0] = image;
                                        preview.show(
                                                new SpotifyApi.Profile(name.getText(), "", "", ""),
                                                image);
                                    });
                        }));
        root.add(Box.createVerticalStrut(8));
        root.add(
                UiKit.button(
                        "Escolher imagem do computador",
                        false,
                        () -> {
                            ProfilePhotoPicker.choose(
                                    dialog,
                                    image -> {
                                        photo[0] = image;
                                        preview.show(
                                                new SpotifyApi.Profile(name.getText(), "", "", ""),
                                                image);
                                    });
                        }));
        root.add(Box.createVerticalStrut(8));
        root.add(
                UiKit.button(
                        "Remover foto",
                        false,
                        () -> {
                            photo[0] = null;
                            preview.show(new SpotifyApi.Profile(name.getText(), "", "", ""), null);
                        }));
        root.add(Box.createVerticalStrut(16));
        root.add(
                UiKit.button(
                        "Salvar perfil",
                        true,
                        () -> {
                            try {
                                AppAccess.require(ticket);
                                save(
                                        player,
                                        new Identity(
                                                name.getText().strip(),
                                                service.getText().strip(),
                                                photo[0]));
                                changed.run();
                                dialog.dispose();
                            } catch (Exception ex) {
                                notice.setText(
                                        "<html>" + UiKit.escape(ex.getMessage()) + "</html>");
                            }
                        }));
        for (JTextField field : new JTextField[] {name, service}) {
            field.setBackground(UiKit.bg());
            field.setForeground(UiKit.text());
            field.setCaretColor(UiKit.accent());
            field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            field.setBorder(
                    new javax.swing.border.CompoundBorder(
                            new javax.swing.border.LineBorder(UiKit.accent().darker()),
                            new javax.swing.border.EmptyBorder(8, 10, 8, 10)));
        }
        for (Component c : root.getComponents()) {
            if (c instanceof JComponent component) {
                component.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
        }
        dialog.setContentPane(root);
        dialog.setSize(520, 650);
        dialog.setMinimumSize(new Dimension(420, 520));
        DialogStyle.install(dialog, "Perfil deste player", true);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static void verify() throws Exception {
        for (String name : java.util.List.of("", "x".repeat(101), "nome\nforjado")) {
            try {
                validate(name, "Spotify");
                throw new AssertionError("Nome inválido aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        Path bad = Files.createTempFile("knoob-profile-", ".png");
        try {
            Files.writeString(bad, "<svg onload='alert(1)'>");
            try {
                decode(bad);
                throw new AssertionError("Conteúdo sem imagem aceito");
            } catch (IOException expected) {
            }
        } finally {
            Files.deleteIfExists(bad);
        }
        System.out.println(
                "Perfil manual: limites, texto inválido e arquivos sem imagem bloqueados.");
    }
}

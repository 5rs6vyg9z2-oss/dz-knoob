package pessoal.spotify;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.function.Consumer;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Seleção local com prévia; sugestões são recursos fixos, sem chamadas externas. */
final class ProfilePhotoPicker {
    static final String[] AVATARS = {
        "vinil-verde.png",
        "grafite-musical.png",
        "fone-grafite.png",
        "boombox-grafite.png",
        "microfone-grafite.png",
        "cassete-grafite.png",
        "vinil-raio.png",
        "caveira-fone.png",
        "spray-musical.png",
        "dj-cosmico.png"
    };
    private final JDialog dialog;
    private final ProfileAvatar preview = new ProfileAvatar(180);
    private final JLabel notice =
            UiKit.label("Escolha uma foto para ver a prévia.", 13, UiKit.MUTED);
    private final JButton confirm;
    private BufferedImage chosen;
    private int generation;
    private final long ticket = AppAccess.ticket();

    private ProfilePhotoPicker(Window owner, Consumer<BufferedImage> selected) {
        this(owner, selected, false);
    }

    private ProfilePhotoPicker(Window owner, Consumer<BufferedImage> selected, boolean avatars) {
        dialog = new JDialog(owner, "Escolher foto de perfil", Dialog.ModalityType.MODELESS);
        JPanel root = UiKit.clear();
        root.setLayout(new BorderLayout(22, 16));
        root.setBorder(new EmptyBorder(20, 20, 20, 20));
        JTabbedPane tabs = new JTabbedPane();
        tabs.setBackground(UiKit.bg());
        tabs.setForeground(UiKit.text());
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 13));
        tabs.setUI(
                new javax.swing.plaf.basic.BasicTabbedPaneUI() {
                    protected void installDefaults() {
                        super.installDefaults();
                        tabInsets = new Insets(12, 16, 12, 16);
                        contentBorderInsets = new Insets(12, 0, 0, 0);
                    }

                    protected void paintTabBackground(
                            Graphics g,
                            int placement,
                            int index,
                            int x,
                            int y,
                            int width,
                            int height,
                            boolean selected) {
                        g.setColor(selected ? UiKit.accent().darker().darker() : UiKit.bg());
                        g.fillRoundRect(x, y, width, height, 12, 12);
                    }

                    protected void paintTabBorder(
                            Graphics g,
                            int placement,
                            int index,
                            int x,
                            int y,
                            int width,
                            int height,
                            boolean selected) {}

                    protected void paintContentBorder(Graphics g, int placement, int selected) {}

                    protected void paintFocusIndicator(
                            Graphics g,
                            int placement,
                            Rectangle[] rectangles,
                            int index,
                            Rectangle icon,
                            Rectangle text,
                            boolean selected) {}
                });
        preview.show(new SpotifyApi.Profile("Foto", "", "", ""), null);
        JFileChooser chooser = new JFileChooser(picturesFolder());
        chooser.setDialogType(JFileChooser.OPEN_DIALOG);
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        chooser.setMultiSelectionEnabled(false);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setControlButtonsAreShown(false);
        chooser.setFileFilter(
                new javax.swing.filechooser.FileNameExtensionFilter(
                        "Fotos PNG / JPEG", "png", "jpg", "jpeg"));
        theme(chooser);
        chooser.addPropertyChangeListener(
                JFileChooser.SELECTED_FILE_CHANGED_PROPERTY,
                e -> {
                    java.io.File file = chooser.getSelectedFile();
                    if (file != null && file.isFile()) {
                        load(file.toPath());
                    }
                });
        JPanel computer = UiKit.card();
        computer.setLayout(new BorderLayout(0, 12));
        JPanel heading = UiKit.clear();
        heading.setLayout(new BorderLayout(12, 12));
        heading.add(
                UiKit.label("Suas imagens • selecione uma foto para ver a prévia", 13, UiKit.MUTED),
                BorderLayout.NORTH);
        JPanel shortcuts = UiKit.clear();
        shortcuts.setLayout(new GridLayout(1, 2, 12, 0));
        shortcuts.add(
                UiKit.button(
                        "Pasta Imagens",
                        false,
                        () -> chooser.setCurrentDirectory(picturesFolder())));
        shortcuts.add(
                UiKit.button(
                        "Pasta pessoal",
                        false,
                        () ->
                                chooser.setCurrentDirectory(
                                        javax.swing.filechooser.FileSystemView.getFileSystemView()
                                                .getHomeDirectory())));
        heading.add(shortcuts, BorderLayout.CENTER);
        computer.add(heading, BorderLayout.NORTH);
        computer.add(chooser);
        tabs.addTab("Imagens do computador", computer);
        JPanel gallery = UiKit.clear();
        gallery.setBorder(new EmptyBorder(12, 4, 12, 4));
        gallery.setLayout(new GridLayout(0, 2, 16, 16));
        String[] titles = {
            "Vinil verde",
            "Grafite musical",
            "Fone urbano",
            "Boombox grafite",
            "Microfone urbano",
            "Cassete retrô",
            "Vinil elétrico",
            "Caveira sonora",
            "Spray musical",
            "DJ cósmico"
        };
        for (int n = 0; n < AVATARS.length; n++) {
            addSuggestion(gallery, titles[n], AVATARS[n]);
        }
        JScrollPane galleryScroll = new JScrollPane(gallery);
        galleryScroll.setBorder(null);
        galleryScroll.getViewport().setBackground(UiKit.bg());
        galleryScroll.getVerticalScrollBar().setUnitIncrement(24);
        tabs.addTab("Música & grafite", galleryScroll);
        root.add(tabs, BorderLayout.CENTER);
        JPanel side = UiKit.card();
        side.setPreferredSize(new Dimension(240, 350));
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.add(UiKit.label("ASSIM FICA NO PERFIL", 12, UiKit.GREEN));
        side.add(Box.createVerticalStrut(24));
        side.add(preview);
        side.add(Box.createVerticalStrut(22));
        side.add(
                UiKit.label(
                        "<html>A foto recebe recorte circular.<br>PNG / JPEG • até 4 MB<br>Até 16 megapixels.</html>",
                        12,
                        UiKit.MUTED));
        side.add(Box.createVerticalGlue());
        root.add(side, BorderLayout.EAST);
        JPanel footer = UiKit.clear();
        footer.setLayout(new BorderLayout(12, 12));
        footer.add(notice, BorderLayout.CENTER);
        JPanel buttons = UiKit.clear();
        buttons.add(UiKit.button("Cancelar", false, dialog::dispose));
        confirm =
                UiKit.button(
                        "Usar esta foto",
                        true,
                        () -> {
                            try {
                                AppAccess.require(ticket);
                                if (chosen != null && owner.isDisplayable()) {
                                    selected.accept(chosen);
                                    dialog.dispose();
                                }
                            } catch (Exception ex) {
                                notice.setText("Entre novamente para escolher uma foto.");
                            }
                        });
        confirm.setEnabled(false);
        buttons.add(confirm);
        footer.add(buttons, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);
        tabs.setSelectedIndex(avatars ? 1 : 0);
        dialog.setContentPane(root);
        dialog.setSize(1050, 680);
        dialog.setMinimumSize(new Dimension(850, 540));
        DialogStyle.install(dialog, "Escolher foto de perfil", true);
        softEdges(chooser);
        dialog.addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        try {
                            dialog.setShape(
                                    new java.awt.geom.RoundRectangle2D.Double(
                                            0, 0, dialog.getWidth(), dialog.getHeight(), 28, 28));
                        } catch (UnsupportedOperationException ignored) {
                        }
                    }
                });
        dialog.setLocationRelativeTo(owner);
    }

    private void addSuggestion(JPanel gallery, String title, String resource) {
        JPanel card = UiKit.card();
        card.setLayout(new BorderLayout(12, 12));
        card.setPreferredSize(new Dimension(260, 260));
        try {
            BufferedImage image = asset(resource);
            ProfileAvatar avatar = new ProfileAvatar(145);
            avatar.show(new SpotifyApi.Profile(title, "", "", ""), image);
            card.add(avatar, BorderLayout.CENTER);
            card.add(UiKit.label(title, 18, UiKit.WHITE), BorderLayout.NORTH);
            card.add(
                    UiKit.button(
                            "Escolher este avatar",
                            false,
                            () -> {
                                generation++;
                                show(image, title);
                            }),
                    BorderLayout.SOUTH);
        } catch (Exception ex) {
            card.add(UiKit.label("Sugestão indisponível", 13, UiKit.MUTED));
        }
        gallery.add(card);
    }

    static BufferedImage asset(String resource) throws Exception {
        if (!java.util.List.of(AVATARS).contains(resource)) {
            throw new IllegalArgumentException("Avatar inválido.");
        }
        try (var in = ProfilePhotoPicker.class.getResourceAsStream("/avatars/" + resource)) {
            if (in == null) {
                throw new IllegalStateException("Avatar ausente.");
            }
            BufferedImage original = ImageIO.read(in);
            if (original == null) {
                throw new IllegalStateException("Avatar inválido.");
            }
            BufferedImage small = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = small.createGraphics();
            g.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double scale = 256.0 / Math.min(original.getWidth(), original.getHeight());
            int w = (int) Math.ceil(original.getWidth() * scale),
                    h = (int) Math.ceil(original.getHeight() * scale);
            g.drawImage(original, (256 - w) / 2, (256 - h) / 2, w, h, null);
            g.dispose();
            return small;
        }
    }

    private void load(Path path) {
        int request = ++generation;
        chosen = null;
        confirm.setEnabled(false);
        notice.setText("Preparando prévia…");
        new SwingWorker<BufferedImage, Void>() {
            protected BufferedImage doInBackground() throws Exception {
                return PlayerProfile.decode(path);
            }

            protected void done() {
                if (request != generation || !dialog.isDisplayable()) {
                    return;
                }
                try {
                    AppAccess.require(ticket);
                    show(get(), path.getFileName().toString());
                } catch (Exception ex) {
                    chosen = null;
                    confirm.setEnabled(false);
                    notice.setText("Imagem inválida ou grande demais. Use PNG/JPEG até 4 MB.");
                }
            }
        }.execute();
    }

    private void show(BufferedImage image, String title) {
        chosen = image;
        preview.show(new SpotifyApi.Profile(title, "", "", ""), image);
        notice.setText("<html>" + UiKit.escape(title) + "</html>");
        confirm.setEnabled(true);
    }

    private static void theme(Component component) {
        component.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        if (component instanceof JLabel label) {
            String text = label.getText();
            if (text != null) {
                if (text.equalsIgnoreCase("Look In:") || text.equalsIgnoreCase("Look in:")) {
                    label.setText("Pasta:");
                } else if (text.equalsIgnoreCase("File Name:")) {
                    label.setText("Arquivo:");
                } else if (text.equalsIgnoreCase("Files of Type:")) {
                    label.setText("Formato:");
                }
            }
        }
        component.setBackground(UiKit.bg());
        component.setForeground(UiKit.text());
        if (component instanceof JList<?> list) {
            list.setSelectionBackground(UiKit.accent().darker());
            list.setSelectionForeground(Color.WHITE);
        }
        if (component instanceof JTextField text) {
            text.setCaretColor(UiKit.accent());
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                theme(child);
            }
        }
    }

    private static void softEdges(Component component) {
        if (component instanceof JTextField field) {
            field.setBorder(new SoftBorder(12, 8));
            field.setCaretColor(UiKit.accent());
        } else if (component instanceof JComboBox<?> combo) {
            combo.setBorder(new SoftBorder(12, 4));
        } else if (component instanceof JScrollPane scroll) {
            scroll.setBorder(new SoftBorder(20, 8));
        } else if (component instanceof JButton button) {
            button.setBorder(new SoftBorder(10, 5));
            button.setFocusPainted(false);
        }
        if (component instanceof Container box) {
            for (Component child : box.getComponents()) {
                softEdges(child);
            }
        }
    }

    private static final class SoftBorder extends javax.swing.border.AbstractBorder {
        private final int radius, padding;

        SoftBorder(int radius, int padding) {
            this.radius = radius;
            this.padding = padding;
        }

        public Insets getBorderInsets(Component c) {
            return new Insets(padding, padding, padding, padding);
        }

        public Insets getBorderInsets(Component c, Insets insets) {
            insets.set(padding, padding, padding, padding);
            return insets;
        }

        public void paintBorder(
                Component c, Graphics graphics, int x, int y, int width, int height) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Appearance.mix(UiKit.accent(), UiKit.bg(), c.hasFocus() ? .7 : .3));
            g.drawRoundRect(x, y, width - 1, height - 1, radius, radius);
            g.dispose();
        }
    }

    static void choose(Window owner, Consumer<BufferedImage> selected) {
        new ProfilePhotoPicker(owner, selected).dialog.setVisible(true);
    }

    static void avatars(Window owner, Consumer<BufferedImage> selected) {
        new ProfilePhotoPicker(owner, selected, true).dialog.setVisible(true);
    }

    static java.io.File picturesFolder() {
        try {
            String path =
                    com.sun.jna.platform.win32.Shell32Util.getKnownFolderPath(
                            com.sun.jna.platform.win32.KnownFolders.FOLDERID_Pictures);
            java.io.File folder = new java.io.File(path);
            if (folder.isDirectory()) {
                return folder;
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        java.io.File folder = new java.io.File(System.getProperty("user.home"), "Pictures");
        return folder.isDirectory()
                ? folder
                : javax.swing.filechooser.FileSystemView.getFileSystemView().getDefaultDirectory();
    }
}

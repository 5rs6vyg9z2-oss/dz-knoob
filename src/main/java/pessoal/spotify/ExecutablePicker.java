package pessoal.spotify;

import com.sun.jna.platform.win32.*;

import java.awt.*;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.regex.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Escolha explícita de arquivo: nenhum executável é iniciado. */
final class ExecutablePicker {
    record Location(String name, Path folder) {
        public String toString() {
            return name;
        }
    }

    static List<Location> locations() {
        Map<Path, Location> result = new LinkedHashMap<>();
        try {
            Path root =
                    Path.of(
                            Advapi32Util.registryGetStringValue(
                                    WinReg.HKEY_CURRENT_USER,
                                    "Software\\Valve\\Steam",
                                    "SteamPath"));
            add(result, "Steam · jogos", root.resolve("steamapps/common"));
            Path folders = root.resolve("steamapps/libraryfolders.vdf");
            if (Files.isRegularFile(folders, LinkOption.NOFOLLOW_LINKS)) {
                Matcher matcher =
                        Pattern.compile("\"path\"\\s*\"([^\"]+)\"")
                                .matcher(InstalledGames.read(folders));
                int count = 0;
                while (matcher.find() && count++ < 32) {
                    add(
                            result,
                            "Steam · biblioteca " + count,
                            Path.of(matcher.group(1).replace("\\\\", "\\"))
                                    .resolve("steamapps/common"));
                }
            }
        } catch (Exception ignored) {
        }
        String data = System.getenv("ProgramData");
        if (data != null) {
            try (var paths = Files.list(Path.of(data, "Epic/EpicGamesLauncher/Data/Manifests"))) {
                for (Path manifest :
                        paths.filter(p -> p.getFileName().toString().endsWith(".item"))
                                .limit(300)
                                .toList()) {
                    try {
                        Path installed =
                                Path.of(
                                        HttpJson.object(InstalledGames.read(manifest))
                                                .get("InstallLocation")
                                                .getAsString());
                        Path parent = installed.toAbsolutePath().normalize().getParent();
                        if (parent != null) {
                            add(result, "Epic Games · jogos", parent);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }
        for (String variable : List.of("ProgramFiles", "ProgramFiles(x86)")) {
            String folder = System.getenv(variable);
            if (folder != null) {
                Path base = Path.of(folder);
                add(result, "Epic Games · jogos", base.resolve("Epic Games"));
                add(result, "Steam · jogos", base.resolve("Steam/steamapps/common"));
            }
        }
        String roaming = System.getenv("APPDATA");
        if (roaming != null) {
            add(result, "Minecraft", Path.of(roaming, ".minecraft"));
        }
        for (String variable : List.of("ProgramFiles", "ProgramFiles(x86)")) {
            String folder = System.getenv(variable);
            if (folder != null) {
                add(result, "Aplicativos · " + variable, Path.of(folder));
            }
        }
        add(result, "Minha pasta", Path.of(System.getProperty("user.home")));
        return List.copyOf(result.values());
    }

    private static void add(Map<Path, Location> target, String name, Path path) {
        Path folder = path.toAbsolutePath().normalize();
        if (Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(folder)) {
            target.putIfAbsent(folder, new Location(name, folder));
        }
    }

    static boolean valid(File file) {
        return file != null
                && Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                && !Files.isSymbolicLink(file.toPath())
                && ControlProfiles.validExecutable(file.getName())
                && file.getName().toLowerCase(Locale.ROOT).endsWith(".exe");
    }

    static void choose(Component owner, Consumer<String> selected) {
        long ticket = AppAccess.ticket();
        CompletableFuture.supplyAsync(ExecutablePicker::locations)
                .whenComplete(
                        (folders, error) ->
                                SwingUtilities.invokeLater(
                                        () -> {
                                            if (!AppAccess.active()
                                                    || AppAccess.ticket() != ticket) {
                                                return;
                                            }
                                            show(
                                                    owner,
                                                    folders == null ? List.of() : folders,
                                                    selected,
                                                    ticket);
                                        }));
    }

    private static void show(
            Component owner, List<Location> folders, Consumer<String> selected, long ticket) {
        Window parent = SwingUtilities.getWindowAncestor(owner);
        JDialog dialog = new JDialog(parent, "Escolher aplicativo", Dialog.ModalityType.MODELESS);
        JFileChooser chooser = chooser(folders);
        JPanel body = body(chooser, folders);
        chooser.addActionListener(
                event -> {
                    if (JFileChooser.CANCEL_SELECTION.equals(event.getActionCommand())) {
                        dialog.dispose();
                    } else if (JFileChooser.APPROVE_SELECTION.equals(event.getActionCommand())) {
                        File file = chooser.getSelectedFile();
                        if (!valid(file)) {
                            JOptionPane.showMessageDialog(
                                    dialog,
                                    "Escolha o arquivo .exe do jogo ou aplicativo, e não uma pasta ou atalho.");
                            return;
                        }
                        try {
                            AppAccess.require(ticket);
                            selected.accept(file.getName());
                            dialog.dispose();
                        } catch (Exception ex) {
                            dialog.dispose();
                        }
                    }
                });
        dialog.setContentPane(body);
        dialog.setSize(980, 720);
        dialog.setMinimumSize(new Dimension(740, 540));
        DialogStyle.install(dialog, "Escolha o jogo ou aplicativo", true);
        dialog.addComponentListener(
                new java.awt.event.ComponentAdapter() {
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        roundWindow(dialog);
                    }
                });
        roundWindow(dialog);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    private static JFileChooser chooser(List<Location> folders) {
        JFileChooser chooser =
                new JFileChooser(folders.isEmpty() ? null : folders.get(0).folder().toFile());
        chooser.putClientProperty("FileChooser.useShellFolder", Boolean.FALSE);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(
                new FileNameExtensionFilter("Aplicativos e jogos Windows (*.exe)", "exe"));
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        chooser.setMultiSelectionEnabled(false);
        chooser.setApproveButtonText("Escolher aplicativo");
        chooser.setApproveButtonToolTipText(
                "Associar este executável ao perfil, sem abrir o programa");
        return chooser;
    }

    private static JPanel body(JFileChooser chooser, List<Location> folders) {
        JPanel root = UiKit.clear();
        root.setLayout(new BorderLayout(0, 16));
        root.setBorder(new EmptyBorder(10, 18, 18, 18));
        JPanel intro = UiKit.clear();
        intro.setLayout(new BorderLayout(0, 8));
        intro.add(
                UiKit.label("Vá direto para a pasta dos seus jogos", 18, UiKit.WHITE),
                BorderLayout.NORTH);
        WrappingLabel hint =
                new WrappingLabel(
                        "Steam e Epic aparecem quando estão instalados. Abra a pasta do jogo e escolha seu .exe principal. A seleção não inicia o arquivo; salve o perfil depois.",
                        13,
                        UiKit.MUTED);
        hint.wrapWidth(800);
        intro.add(hint, BorderLayout.CENTER);
        root.add(intro, BorderLayout.NORTH);
        JPanel shortcuts = UiKit.clear();
        shortcuts.setLayout(new BoxLayout(shortcuts, BoxLayout.Y_AXIS));
        shortcuts.add(UiKit.label("PASTAS RÁPIDAS", 11, UiKit.GREEN));
        shortcuts.add(Box.createVerticalStrut(12));
        for (Location folder : folders) {
            JButton button =
                    UiKit.button(
                            folder.name(),
                            false,
                            () -> chooser.setCurrentDirectory(folder.folder().toFile()));
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            button.setToolTipText(folder.folder().toString());
            shortcuts.add(button);
            shortcuts.add(Box.createVerticalStrut(8));
        }
        JScrollPane shortcutsScroll = new JScrollPane(shortcuts);
        shortcutsScroll.setPreferredSize(new Dimension(210, 0));
        shortcutsScroll.setBorder(null);
        shortcutsScroll.getViewport().setBackground(UiKit.bg());
        JPanel shortcutsCard = UiKit.card();
        shortcutsCard.setLayout(new BorderLayout());
        shortcutsCard.setBorder(new EmptyBorder(16, 12, 16, 12));
        shortcutsCard.add(shortcutsScroll);
        JPanel filesCard = UiKit.card();
        filesCard.setLayout(new BorderLayout());
        filesCard.setBorder(new EmptyBorder(12, 12, 12, 12));
        filesCard.add(chooser);
        JPanel browser = UiKit.clear();
        browser.setLayout(new BorderLayout(16, 0));
        browser.add(shortcutsCard, BorderLayout.WEST);
        browser.add(filesCard, BorderLayout.CENTER);
        root.add(browser, BorderLayout.CENTER);
        style(chooser);
        return root;
    }

    private static void style(Component component) {
        if (component instanceof JLabel label) {
            String text = label.getText();
            if ("Look In:".equals(text)) {
                label.setText("Pasta:");
            } else if ("File Name:".equals(text)) {
                label.setText("Arquivo:");
            } else if ("Files of Type:".equals(text)) {
                label.setText("Tipo:");
            }
        }
        if (component instanceof AbstractButton button && "Cancel".equals(button.getText())) {
            button.setText("Cancelar");
        }
        component.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        component.setBackground(UiKit.bg());
        component.setForeground(UiKit.text());
        if (component instanceof JTextField text) {
            text.setCaretColor(UiKit.accent());
            text.setOpaque(false);
            text.setBorder(new RoundBorder(14, 8, 10));
        }
        if (component instanceof JComboBox<?> combo) {
            combo.setOpaque(false);
            combo.setBorder(new RoundBorder(14, 4, 6));
            combo.setUI(
                    new javax.swing.plaf.basic.BasicComboBoxUI() {
                        protected JButton createArrowButton() {
                            return UiKit.button("▾", false, () -> {});
                        }

                        public void paintCurrentValueBackground(
                                Graphics g, Rectangle bounds, boolean focus) {
                            g.setColor(UiKit.bg());
                            g.fillRoundRect(
                                    bounds.x, bounds.y, bounds.width, bounds.height, 12, 12);
                        }
                    });
        }
        if (component instanceof AbstractButton button) {
            button.setOpaque(false);
            button.setContentAreaFilled(false);
            button.setFocusPainted(false);
            button.setBorder(
                    new EmptyBorder(
                            8,
                            button.getText() == null || button.getText().isEmpty() ? 7 : 14,
                            8,
                            button.getText() == null || button.getText().isEmpty() ? 7 : 14));
            boolean primary = "Escolher aplicativo".equals(button.getText());
            button.setForeground(primary ? Color.BLACK : UiKit.text());
            button.setUI(
                    new javax.swing.plaf.basic.BasicButtonUI() {
                        public void paint(Graphics graphics, JComponent c) {
                            Graphics2D g = (Graphics2D) graphics.create();
                            g.setRenderingHint(
                                    RenderingHints.KEY_ANTIALIASING,
                                    RenderingHints.VALUE_ANTIALIAS_ON);
                            g.setColor(
                                    primary
                                            ? UiKit.accent()
                                            : Appearance.mix(
                                                    UiKit.text(),
                                                    UiKit.bg(),
                                                    button.getModel().isRollover() ? .16 : .10));
                            g.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 14, 14);
                            if (button.hasFocus()) {
                                g.setColor(UiKit.accent());
                                g.drawRoundRect(1, 1, c.getWidth() - 3, c.getHeight() - 3, 14, 14);
                            }
                            g.dispose();
                            super.paint(graphics, c);
                        }
                    });
        }
        if (component instanceof JScrollPane scroll) {
            scroll.setBorder(new RoundBorder(20, 8, 8));
            scroll.setOpaque(false);
        }
        if (component instanceof JPanel panel) {
            panel.setOpaque(false);
        }
        if (component instanceof JList<?> list) {
            list.setSelectionBackground(UiKit.accent().darker());
            list.setSelectionForeground(UiKit.text());
        }
        if (component instanceof JTable table) {
            table.setRowHeight(28);
            table.setSelectionBackground(UiKit.accent().darker());
            table.setSelectionForeground(UiKit.text());
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                style(child);
            }
        }
    }

    private static void roundWindow(JDialog dialog) {
        try {
            if (dialog.getGraphicsConfiguration()
                    .getDevice()
                    .isWindowTranslucencySupported(
                            GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
                dialog.setShape(
                        new java.awt.geom.RoundRectangle2D.Double(
                                0, 0, dialog.getWidth(), dialog.getHeight(), 26, 26));
            }
        } catch (UnsupportedOperationException ignored) {
        }
    }

    private static final class RoundBorder extends javax.swing.border.AbstractBorder {
        private final int radius, vertical, horizontal;

        RoundBorder(int radius, int vertical, int horizontal) {
            this.radius = radius;
            this.vertical = vertical;
            this.horizontal = horizontal;
        }

        public Insets getBorderInsets(Component c) {
            return new Insets(vertical, horizontal, vertical, horizontal);
        }

        public Insets getBorderInsets(Component c, Insets insets) {
            insets.set(vertical, horizontal, vertical, horizontal);
            return insets;
        }

        public void paintBorder(
                Component c, Graphics graphics, int x, int y, int width, int height) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Appearance.mix(UiKit.text(), UiKit.bg(), c.hasFocus() ? .45 : .20));
            g.drawRoundRect(x, y, width - 1, height - 1, radius, radius);
            g.dispose();
        }
    }

    static void verify() throws Exception {
        Path fixture = Files.createTempDirectory("knoob-picker-");
        try {
            Path exe = Files.write(fixture.resolve("Game.exe"), new byte[0]),
                    other = Files.writeString(fixture.resolve("Game.exe.txt"), "test");
            if (!valid(exe.toFile())
                    || valid(other.toFile())
                    || valid(fixture.toFile())
                    || valid(fixture.resolve("missing.exe").toFile())) {
                throw new AssertionError("Seleção inválida aceita");
            }
            SwingUtilities.invokeAndWait(
                    () -> {
                        JFileChooser chooser =
                                chooser(List.of(new Location("Steam · jogos", fixture)));
                        if (!chooser.getCurrentDirectory().toPath().equals(fixture)
                                || chooser.isAcceptAllFileFilterUsed()
                                || !chooser.getFileFilter().accept(exe.toFile())
                                || chooser.getFileFilter().accept(other.toFile())) {
                            throw new AssertionError("Pasta inicial/filtro incorretos");
                        }
                        JPanel panel =
                                body(
                                        chooser,
                                        List.of(
                                                new Location("Steam · jogos", fixture),
                                                new Location("Epic Games · jogos", fixture)));
                        panel.setSize(930, 580);
                        layout(panel);
                        java.awt.image.BufferedImage image =
                                new java.awt.image.BufferedImage(
                                        930, 580, java.awt.image.BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = image.createGraphics();
                        g.setColor(UiKit.bg());
                        g.fillRect(0, 0, 930, 580);
                        panel.printAll(g);
                        g.dispose();
                        try {
                            javax.imageio.ImageIO.write(
                                    image,
                                    "png",
                                    Path.of("executable-picker-preview.png").toFile());
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
            System.out.println(
                    "PICKER_OK: pasta inicial, filtro .exe, rejeição de diretórios/arquivos inválidos e layout verificados.");
        } finally {
            try (var paths = Files.walk(fixture)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container nested) {
                layout(nested);
            }
        }
    }
}

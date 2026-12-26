package pessoal.spotify;

import com.sun.jna.platform.win32.Crypt32Util;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class LoginDialog extends JDialog {
    private static final RememberedLogin SESSION =
            new RememberedLogin(AppPaths.config("login-session.bin"));
    private final JLabel notice =
            UiKit.label("Entre para acessar seu espaço de música.", 12, UiKit.MUTED);
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "knoob-login");
                        t.setDaemon(true);
                        return t;
                    });
    private final java.util.List<JButton> buttons = new ArrayList<>();
    private boolean accepted, busy;
    private boolean localChoice;
    private java.net.URI pendingAuthorization;
    private final long attempt = AppAccess.begin();

    LoginDialog(SpotifyApi api) {
        super((Frame) null, "DZ KnooB • Login", true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setIconImage(icon());
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(new Color(10, 12, 11));
        JPanel visual =
                new JPanel(new BorderLayout()) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int w = getWidth(), h = getHeight();
                        g.setPaint(
                                new RadialGradientPaint(
                                        new java.awt.geom.Point2D.Double(w * .45, h * .57),
                                        Math.max(1, w),
                                        new float[] {0, .6f, 1},
                                        new Color[] {
                                            new Color(27, 109, 60),
                                            new Color(12, 44, 27),
                                            new Color(9, 20, 14)
                                        }));
                        g.fillRect(0, 0, w, h);
                        double d = w * .77, cx = w * .48, cy = h * .59;
                        g.setColor(new Color(30, 215, 96, 28));
                        for (int i = 3; i > 0; i--) {
                            double r = d + i * 22;
                            g.draw(
                                    new java.awt.geom.Ellipse2D.Double(
                                            cx - r / 2, cy - r / 2, r, r));
                        }
                        g.translate(cx, cy);
                        g.setColor(new Color(0, 0, 0, 100));
                        g.fill(new java.awt.geom.Ellipse2D.Double(-d / 2 + 8, -d / 2 + 12, d, d));
                        g.setPaint(
                                new RadialGradientPaint(
                                        new java.awt.geom.Point2D.Double(0, 0),
                                        (float) d / 2,
                                        new float[] {0, .55f, 1},
                                        new Color[] {
                                            new Color(32, 37, 34),
                                            new Color(9, 12, 10),
                                            new Color(42, 48, 44)
                                        }));
                        g.fill(new java.awt.geom.Ellipse2D.Double(-d / 2, -d / 2, d, d));
                        for (double r = d * .24; r < d * .49; r += 4) {
                            g.setColor(new Color(160, 185, 169, 35));
                            g.draw(new java.awt.geom.Ellipse2D.Double(-r, -r, 2 * r, 2 * r));
                        }
                        g.setColor(new Color(255, 255, 255, 15));
                        g.fill(
                                new java.awt.geom.Arc2D.Double(
                                        -d / 2, -d / 2, d, d, 30, 35, java.awt.geom.Arc2D.PIE));
                        g.setColor(new Color(30, 215, 96));
                        g.fill(
                                new java.awt.geom.Ellipse2D.Double(
                                        -d * .21, -d * .21, d * .42, d * .42));
                        g.setColor(new Color(5, 27, 14));
                        g.setFont(new Font("Segoe UI", Font.BOLD, (int) (d * .23)));
                        g.drawString("K", (float) (-d * .07), (float) (d * .085));
                        g.dispose();
                    }
                };
        visual.setPreferredSize(new Dimension(350, 0));
        visual.setBorder(new EmptyBorder(28, 28, 26, 28));
        JPanel visualHeading = UiKit.clear();
        visualHeading.setLayout(new BoxLayout(visualHeading, BoxLayout.Y_AXIS));
        visualHeading.add(loginLabel("DZ KNOOB", 12, new Color(30, 215, 96)));
        visualHeading.add(Box.createVerticalStrut(14));
        visualHeading.add(loginLabel("Seu som.", 36, Color.WHITE));
        visualHeading.add(loginLabel("Seu ritmo.", 36, Color.WHITE));
        visual.add(visualHeading, BorderLayout.NORTH);
        GraffitiSignature signature =
                new GraffitiSignature(KnobSettings::signatureName, "DZ KnooB");
        signature.setPreferredSize(new Dimension(230, 115));
        visual.add(signature, BorderLayout.SOUTH);
        root.add(visual, BorderLayout.WEST);
        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        JPanel form = UiKit.clear();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(32, 34, 32, 34));
        form.add(loginLabel("BEM-VINDO AO SEU ESPAÇO", 10, new Color(30, 215, 96)));
        form.add(Box.createVerticalStrut(14));
        form.add(loginLabel("Escolha seu controle.", 30, Color.WHITE));
        form.add(Box.createVerticalStrut(8));
        form.add(loginLabel("Gratuito no PC ou Spotify Premium.", 14, new Color(167, 180, 171)));
        form.add(Box.createVerticalStrut(34));
        JButton spotify =
                providerButton(
                        "Entrar com Spotify Premium",
                        true,
                        () -> {
                            String id = api.clientId();
                            if (!api.connected() && id.isBlank()) {
                                notifyText(
                                        "A conexão Spotify não foi configurada neste pacote. Você pode usar o controle gratuito do PC.");
                                return;
                            }
                            String client = id;
                            run(
                                    () -> {
                                        if (api.connected()) {
                                            api.connectSaved();
                                        } else {
                                            api.login(client.strip());
                                        }
                                        SpotifyApi.Profile profile = api.profileData();
                                        localChoice = ControlMode.free(profile.plan());
                                        return "Spotify: " + profile.name();
                                    });
                        });
        form.add(spotify);
        form.add(Box.createVerticalStrut(14));
        form.add(
                providerButton(
                        "Gratuito • controlar meu PC",
                        false,
                        () -> {
                            localChoice = true;
                            run(() -> "Este computador");
                        }));
        form.add(Box.createVerticalStrut(14));
        JPanel browserActions = UiKit.clear();
        browserActions.setLayout(new FlowLayout(FlowLayout.LEFT, 0, 0));
        JButton reopenBrowser =
                UiKit.button(
                        "Abrir navegador",
                        false,
                        () -> {
                            java.net.URI uri = pendingAuthorization;
                            if (uri == null) {
                                return;
                            }
                            Thread browser =
                                    new Thread(
                                            () -> {
                                                try {
                                                    SpotifyAuthorization.open(uri);
                                                } catch (Exception ex) {
                                                    SwingUtilities.invokeLater(
                                                            () -> {
                                                                if (isDisplayable()) {
                                                                    notifyText(
                                                                            "Não foi possível abrir o navegador. Use Copiar link e cole no seu navegador.");
                                                                }
                                                            });
                                                }
                                            },
                                            "knoob-login-browser");
                            browser.setDaemon(true);
                            browser.start();
                        });
        JButton copyLink =
                UiKit.button(
                        "Copiar link",
                        false,
                        () -> {
                            if (pendingAuthorization != null) {
                                try {
                                    Toolkit.getDefaultToolkit()
                                            .getSystemClipboard()
                                            .setContents(
                                                    new java.awt.datatransfer.StringSelection(
                                                            pendingAuthorization.toString()),
                                                    null);
                                    notifyText(
                                            "Link copiado. Cole no navegador para entrar com sua conta Spotify.");
                                } catch (IllegalStateException unavailable) {
                                    notifyText(
                                            "A área de transferência está ocupada. Tente novamente.");
                                }
                            }
                        });
        browserActions.add(reopenBrowser);
        browserActions.add(copyLink);
        browserActions.setAlignmentX(LEFT_ALIGNMENT);
        browserActions.setVisible(false);
        form.add(browserActions);
        form.add(Box.createVerticalStrut(20));
        notice.setText(" ");
        notice.setForeground(new Color(177, 190, 180));
        notice.setMaximumSize(new Dimension(360, 80));
        form.add(notice);
        right.add(form);
        root.add(right, BorderLayout.CENTER);
        setContentPane(root);
        Rectangle screen =
                GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(880, screen.width - 24), Math.min(650, screen.height - 24));
        setMinimumSize(new Dimension(740, 560));
        setLocationRelativeTo(null);
        getRootPane().setDefaultButton(spotify);
        api.authorizationLink(
                url ->
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!isDisplayable()) {
                                        return;
                                    }
                                    pendingAuthorization =
                                            url.isBlank() ? null : java.net.URI.create(url);
                                    browserActions.setVisible(pendingAuthorization != null);
                                    if (pendingAuthorization != null) {
                                        notifyText(
                                                "Continue no navegador para autorizar o Spotify. Depois, volte ao KnooB.");
                                    }
                                    form.revalidate();
                                    form.repaint();
                                }));
    }

    private static JLabel loginLabel(String text, int size, Color color) {
        JLabel label = UiKit.label(text, size, color);
        label.setFont(new Font("Segoe UI", size >= 20 ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    private JButton providerButton(String text, boolean spotify, Runnable action) {
        JButton button =
                new JButton(text) {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color color = spotify ? new Color(30, 215, 96) : new Color(245, 247, 245);
                        if (getModel().isRollover()) {
                            color = spotify ? new Color(55, 235, 119) : Color.WHITE;
                        }
                        if (!isEnabled()) {
                            color = new Color(85, 105, 91);
                        }
                        g.setColor(color);
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                        g.dispose();
                        super.paintComponent(graphics);
                    }
                };
        button.setContentAreaFilled(false);
        button.setFocusPainted(true);
        button.setForeground(new Color(9, 20, 13));
        button.setFont(new Font("Segoe UI", Font.BOLD, 15));
        button.setBorder(new EmptyBorder(17, 20, 17, 20));
        button.setPreferredSize(new Dimension(350, 58));
        button.setMaximumSize(new Dimension(350, 58));
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setIcon(
                new Icon() {
                    public int getIconWidth() {
                        return 26;
                    }

                    public int getIconHeight() {
                        return 26;
                    }

                    public void paintIcon(Component c, Graphics graphics, int x, int y) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.translate(x, y);
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (text.startsWith("Gratuito")) {
                            g.setColor(new Color(9, 20, 13));
                            g.setFont(new Font("Segoe UI", Font.BOLD, 25));
                            g.drawString("K", 4, 23);
                        } else if (spotify) {
                            g.setColor(new Color(9, 20, 13));
                            g.fillOval(1, 1, 24, 24);
                            g.setColor(new Color(30, 215, 96));
                            g.setStroke(
                                    new BasicStroke(
                                            2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                            for (int i = 0; i < 3; i++) {
                                g.draw(
                                        new java.awt.geom.Arc2D.Double(
                                                5,
                                                7 + i * 4,
                                                16 - i * 2,
                                                10,
                                                30,
                                                115,
                                                java.awt.geom.Arc2D.OPEN));
                            }
                        } else {
                            g.setStroke(new BasicStroke(4.5f));
                            Color[] colors = {
                                new Color(66, 133, 244),
                                new Color(234, 67, 53),
                                new Color(251, 188, 5),
                                new Color(52, 168, 83)
                            };
                            int[] starts = {-45, 45, 135, 215}, extents = {90, 90, 80, 100};
                            for (int i = 0; i < 4; i++) {
                                g.setColor(colors[i]);
                                g.drawArc(4, 4, 18, 18, starts[i], extents[i]);
                            }
                            g.setColor(new Color(245, 247, 245));
                            g.fillRect(14, 6, 12, 7);
                            g.setColor(colors[0]);
                            g.fillRect(13, 11, 12, 4);
                        }
                        g.dispose();
                    }
                });
        button.setIconTextGap(12);
        button.addActionListener(e -> action.run());
        buttons.add(button);
        return button;
    }

    private static java.awt.image.BufferedImage icon() {
        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(
                        64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(UiKit.accent());
        g.fillOval(2, 2, 60, 60);
        g.setColor(Color.BLACK);
        g.setFont(new Font("Segoe UI", Font.BOLD, 42));
        g.drawString("K", 18, 47);
        g.dispose();
        return image;
    }

    private void notifyText(String text) {
        notice.setText("<html><body style='width:320px'>" + UiKit.escape(text) + "</body></html>");
    }

    private interface SignIn {
        String run() throws Exception;
    }

    private void run(SignIn action) {
        if (busy) {
            return;
        }
        busy = true;
        for (JButton button : buttons) {
            button.setEnabled(false);
        }
        notifyText("Validando seu acesso…");
        worker.submit(
                () -> {
                    try {
                        String account = action.run();
                        String session = ControlMode.session(localChoice, account);
                        AppAccess.complete(
                                attempt,
                                () -> {
                                    SESSION.save(session);
                                    ControlMode.restore(session);
                                });
                        SwingUtilities.invokeLater(
                                () -> {
                                    accepted = true;
                                    dispose();
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (!isDisplayable()) {
                                        return;
                                    }
                                    busy = false;
                                    for (JButton button : buttons) {
                                        button.setEnabled(true);
                                    }
                                    notifyText(
                                            ex instanceof TimeoutException
                                                    ? "Login expirou. Tente novamente."
                                                    : ex.getMessage() == null
                                                            ? "Não foi possível entrar."
                                                            : ex.getMessage());
                                });
                    }
                });
    }

    static boolean authenticate(SpotifyApi api) throws Exception {
        if (restoreSavedSession(SESSION)) {
            return true;
        }
        boolean[] result = {false};
        SwingUtilities.invokeAndWait(
                () -> {
                    LoginDialog dialog = new LoginDialog(api);
                    dialog.setVisible(true);
                    result[0] = dialog.accepted;
                });
        return result[0];
    }

    static boolean restoreSavedSession(RememberedLogin session) {
        String saved = session.account();
        if (!saved.isEmpty()) {
            // Restaurar a sessão não depende da rede e não emite uma nova autorização.
            ControlMode.restore(saved);
            AppAccess.resume();
            return true;
        }
        return false;
    }

    static void useLocal(String account) throws Exception {
        useMode(true, account, AppAccess.ticket());
    }

    static void useMode(boolean local, String account, long ticket) throws Exception {
        String saved = ControlMode.session(local, account);
        AppAccess.replace(
                ticket,
                () -> {
                    SESSION.save(saved);
                    ControlMode.restore(saved);
                });
    }

    static void logout() throws Exception {
        AppAccess.logout();
        SESSION.clear();
        LocalControl.INSTANCE.target(null);
        LocalPlayers.clear();
        PlayerProfile.display(null);
        MediaBridge.close();
    }

    static void verifyProtection() throws Exception {
        RememberedLogin.verify();
        byte[] plain = "knoob-session-test".getBytes(StandardCharsets.UTF_8),
                encrypted = Crypt32Util.cryptProtectData(plain);
        if (Arrays.equals(plain, encrypted)
                || !Arrays.equals(plain, Crypt32Util.cryptUnprotectData(encrypted))) {
            throw new AssertionError("Proteção da sessão Windows");
        }
        System.out.println("Sessão protegida pelo Windows (DPAPI) verificada.");
    }

    public void dispose() {
        pendingAuthorization = null;
        if (!accepted) {
            try {
                AppAccess.cancel(attempt, SESSION::clear);
            } catch (Exception ex) {
                System.err.println("Falha ao encerrar acesso pendente.");
            }
        }
        worker.shutdownNow();
        super.dispose();
    }

    static void preview() throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    try {
                        LoginDialog dialog =
                                new LoginDialog(
                                        new SpotifyApi(
                                                Path.of(
                                                        System.getProperty("java.io.tmpdir"),
                                                        "knoob-preview-no-account.properties")));
                        dialog.addNotify();
                        dialog.validate();
                        java.awt.image.BufferedImage image =
                                new java.awt.image.BufferedImage(
                                        dialog.getContentPane().getWidth(),
                                        dialog.getContentPane().getHeight(),
                                        java.awt.image.BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = image.createGraphics();
                        dialog.getContentPane().printAll(g);
                        g.dispose();
                        javax.imageio.ImageIO.write(
                                image, "png", Path.of("ui-preview-login.png").toFile());
                        dialog.accepted = true;
                        dialog.dispose();
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                });
    }
}

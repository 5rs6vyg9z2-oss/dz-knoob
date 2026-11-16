package pessoal.spotify;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.http.*;
import java.util.concurrent.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Perfil real do Spotify; consultas e carregamento da foto não bloqueiam os comandos. */
final class AccountProfilePanel extends JPanel {
    private final SpotifyApi api;
    private final JLabel name = UiKit.label("Sua conta Spotify", 40, UiKit.WHITE);
    private final JLabel badge = UiKit.label("PERFIL DO SPOTIFY", 12, UiKit.GREEN);
    private final JLabel plan = UiKit.label("Aguardando consulta", 18, UiKit.WHITE);
    private final JLabel connection = UiKit.label("", 18, UiKit.WHITE);
    private final JLabel notice =
            UiKit.label("Abra esta seção para carregar os dados da sua conta.", 13, UiKit.MUTED);
    private BufferedImage photo;
    private String initial = "S", profileUrl = "";
    private boolean loading;
    private java.util.function.BiConsumer<SpotifyApi.Profile, BufferedImage> profileListener =
            (p, i) -> {};
    private SpotifyApi.Profile currentProfile;

    void onProfile(java.util.function.BiConsumer<SpotifyApi.Profile, BufferedImage> listener) {
        profileListener = listener;
    }

    private int generation;
    private final ExecutorService profileRequests =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "spotify-profile");
                        t.setDaemon(true);
                        return t;
                    });
    private final JPanel accountActions = UiKit.clear();
    private final JPanel avatar =
            new JPanel() {
                protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(
                            RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int size = Math.min(getWidth(), getHeight()) - 12,
                            x = (getWidth() - size) / 2,
                            y = (getHeight() - size) / 2;
                    g.setColor(new Color(0, 0, 0, 55));
                    g.fillOval(x - 4, y + 5, size + 8, size + 8);
                    g.setClip(new Ellipse2D.Double(x, y, size, size));
                    if (photo != null) {
                        double scale =
                                (double) size / Math.min(photo.getWidth(), photo.getHeight());
                        int width = (int) (photo.getWidth() * scale),
                                height = (int) (photo.getHeight() * scale);
                        g.drawImage(
                                photo,
                                x + (size - width) / 2,
                                y + (size - height) / 2,
                                width,
                                height,
                                null);
                    } else {
                        g.setPaint(
                                new GradientPaint(
                                        x,
                                        y,
                                        UiKit.accent(),
                                        x + size,
                                        y + size,
                                        UiKit.accent().darker().darker()));
                        g.fillOval(x, y, size, size);
                        g.setColor(Color.WHITE);
                        g.setFont(new Font("Segoe UI", Font.BOLD, 64));
                        FontMetrics metrics = g.getFontMetrics();
                        g.drawString(
                                initial,
                                x + (size - metrics.stringWidth(initial)) / 2,
                                y + (size + metrics.getAscent() - metrics.getDescent()) / 2);
                    }
                    g.setClip(null);
                    g.setColor(new Color(255, 255, 255, 60));
                    g.drawOval(x, y, size, size);
                    g.dispose();
                }
            };

    AccountProfilePanel(SpotifyApi api, Runnable open, Runnable authorize, Runnable logout) {
        this.api = api;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(24, 24, 24, 24));
        JPanel top = UiKit.clear();
        top.setLayout(new BorderLayout());
        top.add(UiKit.label("SUA CONTA / SEU PERFIL", 12, UiKit.GREEN), BorderLayout.WEST);
        top.add(UiKit.button("Sair da conta", false, logout), BorderLayout.EAST);
        add(top);
        add(Box.createVerticalStrut(18));
        JPanel hero =
                new JPanel() {
                    protected void paintComponent(Graphics graphics) {
                        Graphics2D g = (Graphics2D) graphics.create();
                        g.setRenderingHint(
                                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setPaint(
                                new GradientPaint(
                                        0,
                                        0,
                                        Appearance.mix(UiKit.accent(), UiKit.bg(), .35),
                                        getWidth(),
                                        getHeight(),
                                        UiKit.bg()));
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 26, 26);
                        g.dispose();
                    }
                };
        hero.setOpaque(false);
        hero.setLayout(new BorderLayout(26, 0));
        hero.setBorder(new EmptyBorder(24, 24, 24, 24));
        hero.setPreferredSize(new Dimension(840, 245));
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 280));
        avatar.setOpaque(false);
        avatar.setPreferredSize(new Dimension(170, 170));
        hero.add(avatar, BorderLayout.WEST);
        JPanel identity = UiKit.clear();
        identity.setLayout(new BoxLayout(identity, BoxLayout.Y_AXIS));
        identity.add(Box.createVerticalStrut(12));
        identity.add(badge);
        identity.add(Box.createVerticalStrut(13));
        identity.add(name);
        identity.add(Box.createVerticalStrut(13));
        identity.add(UiKit.label("Sua música acompanha você.", 14, UiKit.MUTED));
        identity.add(Box.createVerticalStrut(12));
        JButton profile = UiKit.button("Ver perfil no Spotify", false, this::openProfile);
        profile.setAlignmentX(Component.LEFT_ALIGNMENT);
        identity.add(profile);
        hero.add(identity, BorderLayout.CENTER);
        add(hero);
        add(Box.createVerticalStrut(18));
        JPanel details = UiKit.clear();
        details.setLayout(new GridLayout(1, 3, 14, 0));
        details.add(detail("SUA CONTA", connection, "Autorização neste computador"));
        details.add(detail("SEU PLANO", plan, "Informado pelo Spotify"));
        details.add(
                detail(
                        "SEU DISPOSITIVO",
                        UiKit.label(
                                api.deviceName().isBlank() ? "Este computador" : api.deviceName(),
                                16,
                                UiKit.WHITE),
                        "Volume e reprodução neste PC"));
        details.setMaximumSize(new Dimension(Integer.MAX_VALUE, 140));
        add(details);
        add(Box.createVerticalStrut(18));
        JPanel bottom = UiKit.card();
        bottom.setLayout(new BorderLayout(12, 16));
        bottom.add(notice, BorderLayout.NORTH);
        JPanel actions = accountActions;
        actions.setLayout(new GridLayout(1, 4, 12, 0));
        actions.add(UiKit.button("Abrir Spotify", true, open));
        actions.add(UiKit.button("Atualizar perfil", false, this::load));
        actions.add(UiKit.button("Vincular / reautorizar", false, authorize));
        actions.add(
                UiKit.button(
                        "Privacidade",
                        false,
                        () -> UpdatePanel.openPrivacy(SwingUtilities.getWindowAncestor(this))));
        bottom.add(actions, BorderLayout.CENTER);
        add(bottom);
        connection.setText(api.connected() ? "Vínculo salvo" : "Não vinculada");
    }

    void addAppearanceCustomization(Runnable customize) {
        accountActions.setLayout(new GridLayout(0, 2, 12, 12));
        accountActions.add(UiKit.button("Personalizar aparência", false, customize));
        accountActions.revalidate();
    }

    void addProfileCustomization(Runnable customize) {
        accountActions.add(UiKit.button("Personalizar perfil", false, customize));
        accountActions.revalidate();
    }

    private static JPanel detail(String title, JLabel value, String hint) {
        JPanel card = UiKit.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.add(UiKit.label(title, 11, UiKit.GREEN));
        card.add(Box.createVerticalStrut(12));
        card.add(value);
        card.add(Box.createVerticalStrut(9));
        card.add(UiKit.label(hint, 11, UiKit.MUTED));
        return card;
    }

    void load() {
        if (api.rateLimitSeconds() > 0) {
            connection.setText(
                    ControlMode.local() ? "Controle local ativo" : "API temporariamente limitada");
            notice.setText(
                    ControlMode.local()
                            ? "Os controles deste computador continuam disponíveis. O perfil online será atualizado mais tarde."
                            : "O Spotify limitou a API. Para controlar este computador, escolha Usar Spotify local em Players e aparelhos.");
            return;
        }
        if (loading) {
            return;
        }
        if (!api.connected()) {
            connection.setText("Não vinculada");
            notice.setText("Vincule sua conta Spotify para exibir seu perfil aqui.");
            return;
        }
        loading = true;
        int version = ++generation;
        notice.setText("Carregando seu perfil…");
        profileRequests.submit(
                () -> {
                    try {
                        SpotifyApi.Profile profile = api.profileData();
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (version != generation) {
                                        return;
                                    }
                                    showProfile(profile, null);
                                    notice.setText(
                                            "Perfil atualizado. A foto será exibida quando disponível.");
                                });
                        BufferedImage image = null;
                        try {
                            image = loadPhoto(profile.imageUrl());
                        } catch (Exception ignored) {
                        }
                        BufferedImage ready = image;
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (version != generation) {
                                        return;
                                    }
                                    photo = ready;
                                    avatar.repaint();
                                    profileListener.accept(profile, ready);
                                    loading = false;
                                    notice.setText(
                                            "Conta conectada. Seu controle está pronto para acompanhar a música.");
                                });
                    } catch (Exception ex) {
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (version != generation) {
                                        return;
                                    }
                                    loading = false;
                                    connection.setText("Revisar vínculo");
                                    notice.setText(
                                            "<html>Não foi possível consultar o perfil. "
                                                    + UiKit.escape(ex.getMessage())
                                                    + "</html>");
                                });
                    }
                });
    }

    void showProfile(SpotifyApi.Profile profile, BufferedImage image) {
        currentProfile = profile;
        profileListener.accept(profile, image);
        name.setText("<html>" + UiKit.escape(profile.name()) + "</html>");
        initial =
                profile.name().isBlank()
                        ? "S"
                        : new String(Character.toChars(profile.name().codePointAt(0)))
                                .toUpperCase(java.util.Locale.ROOT);
        photo = image;
        profileUrl = profile.url();
        connection.setText("Conectada");
        plan.setText(
                profile.plan().equalsIgnoreCase("premium")
                        ? "Premium"
                        : profile.plan().equalsIgnoreCase("free") ? "Free" : "Não informado");
        avatar.repaint();
    }

    private static BufferedImage loadPhoto(String url) throws Exception {
        return MediaImages.load(url);
    }

    private void openProfile() {
        try {
            URI uri = URI.create(profileUrl);
            if (!"https".equals(uri.getScheme())
                    || !"open.spotify.com".equalsIgnoreCase(uri.getHost())) {
                SpotifyClient.open();
                return;
            }
            Desktop.getDesktop().browse(uri);
        } catch (Exception ex) {
            notice.setText("Não foi possível abrir o perfil: " + ex.getMessage());
        }
    }

    void close() {
        generation++;
        profileRequests.shutdownNow();
    }

    void reset() {
        currentProfile = null;
        profileListener.accept(null, null);
        generation++;
        loading = false;
        photo = null;
        initial = "S";
        profileUrl = "";
        name.setText("Sua conta Spotify");
        plan.setText("Aguardando consulta");
        connection.setText("Não vinculada");
        notice.setText("Vincule sua conta Spotify para exibir seu perfil aqui.");
        avatar.repaint();
    }
}

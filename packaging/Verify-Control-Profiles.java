import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.nio.file.*;

import javax.imageio.ImageIO;
import javax.swing.*;

class VerifyControlProfiles {
    static void layout(Container box) {
        box.doLayout();
        for (Component c : box.getComponents()) {
            if (c instanceof Container child) {
                layout(child);
            }
        }
    }

    static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        var m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }

    public static void main(String[] args) throws Exception {
        Path config = Path.of("config");
        if (Files.exists(config)) {
            throw new IllegalStateException("Execute somente em pasta de teste vazia.");
        }
        Files.createDirectory(config);
        Class<?> profiles = Class.forName("pessoal.spotify.ControlProfiles"),
                profile = Class.forName("pessoal.spotify.ControlProfiles$Profile"),
                keys = Class.forName("pessoal.spotify.KeyBindings"),
                behavior = Class.forName("pessoal.spotify.ControlProfiles$Behavior");
        var keysCtor = keys.getDeclaredConstructor(int.class, int.class, int.class);
        keysCtor.setAccessible(true);
        var ctor =
                profile.getDeclaredConstructor(keys, int.class, int.class, String.class, behavior);
        ctor.setAccessible(true);
        Object music =
                ctor.newInstance(
                        keysCtor.newInstance(119, 120, 121),
                        1,
                        200,
                        "spotify.exe",
                        behavior.getEnumConstants()[0]);
        Object work =
                ctor.newInstance(
                        keysCtor.newInstance(119, 120, 121),
                        3,
                        500,
                        "chrome.exe",
                        behavior.getEnumConstants()[2]);
        var save = method(profiles, "save", String.class, profile, boolean.class);
        save.invoke(null, "Música", music, true);
        save.invoke(null, "Trabalho", work, true);
        method(profiles, "select", String.class).invoke(null, "Trabalho");
        method(profiles, "load").invoke(null);
        if (!method(profiles, "profile", String.class).invoke(null, "Trabalho").equals(work)
                || !method(profiles, "active").invoke(null).equals("Trabalho")
                || !method(profiles, "resolve", String.class)
                        .invoke(null, "SPOTIFY.EXE")
                        .equals("Música")) {
            throw new AssertionError("Persistência/roteamento incorreto");
        }
        byte[] before = Files.readAllBytes(config.resolve("control-profiles.properties"));
        try {
            save.invoke(null, "Jogos", work, true);
            throw new AssertionError("Associação duplicada aceita");
        } catch (InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalArgumentException)) {
                throw expected;
            }
        }
        if (!java.util.Arrays.equals(
                before, Files.readAllBytes(config.resolve("control-profiles.properties")))) {
            throw new AssertionError("Falha alterou arquivo salvo");
        }
        var foreground = method(Class.forName("pessoal.spotify.ForegroundApp"), "executable");
        if (!(foreground.invoke(null) instanceof String)) {
            throw new AssertionError("Consulta nativa falhou");
        }
        SwingUtilities.invokeAndWait(
                () -> {
                    try {
                        Class<?> panelClass = Class.forName("pessoal.spotify.ProfilesPanel");
                        var panelCtor =
                                panelClass.getDeclaredConstructor(
                                        Class.forName("pessoal.spotify.KeyboardHook"),
                                        Runnable.class);
                        panelCtor.setAccessible(true);
                        JPanel panel = (JPanel) panelCtor.newInstance(null, (Runnable) () -> {});
                        var selection = panelClass.getDeclaredField("names");
                        selection.setAccessible(true);
                        ((JComboBox<?>) selection.get(panel)).setSelectedItem("Música");
                        var stepField = panelClass.getDeclaredField("step");
                        stepField.setAccessible(true);
                        ((JSpinner) stepField.get(panel)).setValue(7);
                        method(panelClass, "save", boolean.class).invoke(panel, false);
                        Object saved =
                                method(profiles, "profile", String.class).invoke(null, "Música");
                        if ((int) method(profile, "step").invoke(saved) != 7
                                || !method(profiles, "profile", String.class)
                                        .invoke(null, "Trabalho")
                                        .equals(work)
                                || !method(profiles, "active").invoke(null).equals("Trabalho")) {
                            throw new AssertionError(
                                    "Editor alterou outro perfil ou ativou ao salvar");
                        }
                        method(panelClass, "followActive", String.class).invoke(panel, "Jogos");
                        if (!((JComboBox<?>) selection.get(panel))
                                .getSelectedItem()
                                .equals("Jogos")) {
                            throw new AssertionError("Troca externa não atualizou seleção");
                        }
                        var gamesField = panelClass.getDeclaredField("installedGames");
                        gamesField.setAccessible(true);
                        if (!((JPanel) gamesField.get(panel)).isVisible()) {
                            throw new AssertionError("Jogos ocultos no perfil Jogos");
                        }
                        method(panelClass, "followActive", String.class).invoke(panel, "Trabalho");
                        if (((JPanel) gamesField.get(panel)).isVisible()) {
                            throw new AssertionError("Jogos visíveis em Trabalho");
                        }
                        method(panelClass, "followActive", String.class).invoke(panel, "Música");
                        panel.setSize(880, 1700);
                        layout(panel);
                        BufferedImage image =
                                new BufferedImage(880, 1700, BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = image.createGraphics();
                        g.setColor(new Color(10, 10, 10));
                        g.fillRect(0, 0, 880, 1700);
                        panel.printAll(g);
                        g.dispose();
                        ImageIO.write(image, "png", Path.of("profiles-preview.png").toFile());
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                });
        System.out.println(
                "PROFILE_STORAGE_OK: reabertura, associação automática, mesmos botões com comportamento distinto, rejeição atômica de duplicação, consulta nativa e renderização verificados.");
    }
}

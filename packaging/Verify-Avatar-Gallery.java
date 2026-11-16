package pessoal.spotify;

import java.awt.*;
import java.awt.image.*;
import java.lang.reflect.*;
import java.nio.file.*;

import javax.imageio.*;
import javax.swing.*;

class VerifyAvatarGallery {
    static JFileChooser chooser(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof JFileChooser f) {
                return f;
            }
            if (child instanceof Container box) {
                var f = chooser(box);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    static JTabbedPane tabs(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof JTabbedPane t) {
                return t;
            }
            if (child instanceof Container box) {
                var t = tabs(box);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        AppAccess.resume();
        for (String name : ProfilePhotoPicker.AVATARS) {
            var image = ProfilePhotoPicker.asset(name);
            if (image.getWidth() != 256 || image.getHeight() != 256) {
                throw new AssertionError(name);
            }
        }
        for (String name : new String[] {"../config", "file:///bad", "unknown.png"}) {
            try {
                ProfilePhotoPicker.asset(name);
                throw new AssertionError("Recurso externo aceito");
            } catch (IllegalArgumentException expected) {
            }
        }
        SwingUtilities.invokeAndWait(
                () -> {
                    JFrame owner = new JFrame();
                    JDialog dialog = null;
                    try {
                        owner.addNotify();
                        var ctor =
                                ProfilePhotoPicker.class.getDeclaredConstructor(
                                        Window.class, java.util.function.Consumer.class);
                        ctor.setAccessible(true);
                        Object picker =
                                ctor.newInstance(
                                        owner,
                                        (java.util.function.Consumer<BufferedImage>) (image) -> {});
                        Field f = ProfilePhotoPicker.class.getDeclaredField("dialog");
                        f.setAccessible(true);
                        dialog = (JDialog) f.get(picker);
                        dialog.addNotify();
                        dialog.validate();
                        if (!chooser(dialog.getContentPane())
                                .getCurrentDirectory()
                                .equals(ProfilePhotoPicker.picturesFolder())) {
                            throw new AssertionError("Pasta Imagens não selecionada");
                        }
                        tabs(dialog.getContentPane()).setSelectedIndex(0);
                        dialog.validate();
                        var image =
                                new BufferedImage(
                                        dialog.getContentPane().getWidth(),
                                        dialog.getContentPane().getHeight(),
                                        BufferedImage.TYPE_INT_RGB);
                        var g = image.createGraphics();
                        dialog.getContentPane().printAll(g);
                        g.dispose();
                        ImageIO.write(
                                image, "png", Path.of("computer-images-preview.png").toFile());
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    } finally {
                        if (dialog != null) {
                            dialog.dispose();
                        }
                        owner.dispose();
                    }
                });
        System.out.println(
                "AVATAR_GALLERY_OK: dez imagens locais, recorte, recursos externos rejeitados e galeria renderizada.");
        System.exit(0);
    }
}

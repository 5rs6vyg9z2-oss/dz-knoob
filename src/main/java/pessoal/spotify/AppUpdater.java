package pessoal.spotify;

import com.sun.jna.platform.win32.Shell32;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.util.Properties;

/** A Microsoft Store é o único canal de instalação e atualização. */
final class AppUpdater {
    static final String PRODUCT_ID = "9N7CR2Q2DSRK";
    static final URI STORE_PAGE = URI.create("https://apps.microsoft.com/detail/" + PRODUCT_ID);
    static final URI STORE_APP = URI.create("ms-windows-store://pdp/?ProductId=" + PRODUCT_ID);

    private AppUpdater() {}

    static boolean store() {
        return true;
    }

    static String current() {
        try (var input = AppUpdater.class.getResourceAsStream("/app-version.properties")) {
            if (input == null) {
                throw new IOException("Recurso de versão ausente.");
            }
            Properties values = new Properties();
            values.load(input);
            String version = values.getProperty("version", "");
            if (!version.matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}(?:-[A-Za-z0-9.-]{1,40})?")) {
                throw new IOException("Formato de versão inválido.");
            }
            return version;
        } catch (IOException failure) {
            throw new IllegalStateException("Versão do aplicativo indisponível.", failure);
        }
    }

    static void openStore() throws Exception {
        var result =
                Shell32.INSTANCE.ShellExecute(null, "open", STORE_APP.toString(), null, null, 1);
        if (result != null && result.longValue() > 32) {
            return;
        }
        if (Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(STORE_PAGE);
            return;
        }
        throw new IllegalStateException(
                "Abra a Microsoft Store e procure DZ KnooB para instalar ou atualizar.");
    }
}

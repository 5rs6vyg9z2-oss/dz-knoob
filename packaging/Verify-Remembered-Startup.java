package pessoal.spotify;

import java.lang.reflect.*;
import java.nio.file.*;

class VerifyRememberedStartup {
    public static void main(String[] args) throws Exception {
        if (!Path.of("")
                .toAbsolutePath()
                .getFileName()
                .toString()
                .equals("login-autostart-fixture")) {
            throw new IllegalStateException("Execute na pasta isolada login-autostart-fixture.");
        }
        Path fixture = Files.createTempDirectory("knoob-login-fixture-").resolve("session.bin");
        RememberedLogin session = new RememberedLogin(fixture);
        session.save("Premium: Spotify: fixture");
        byte[] saved = Files.readAllBytes(fixture);
        for (int run = 0; run < 3; run++) {
            AppAccess.logout();
            if (!LoginDialog.restoreSavedSession(session)
                    || !AppAccess.active()
                    || ControlMode.local()) {
                throw new AssertionError("Login não restaurado");
            }
            if (!java.util.Arrays.equals(saved, Files.readAllBytes(fixture))) {
                throw new AssertionError("Sessão regravada ao abrir");
            }
        }
        AppAccess.logout();
        session.clear();
        if (!session.account().isEmpty()) {
            throw new AssertionError("Logout não revogou");
        }
        RememberedLogin.verify();
        RememberedLogin.verifyCrashRecovery();
        System.out.println(
                "REMEMBERED_STARTUP_OK: três aberturas offline sem rotação, logout e recuperação de queda.");
    }
}

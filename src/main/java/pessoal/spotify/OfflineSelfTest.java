package pessoal.spotify;

/** A recuperação offline não modifica a conta nem concede autorização de API. */
final class OfflineSelfTest {
    static void verify() throws Exception {
        RememberedLogin.verifyCrashRecovery();
        boolean previous = ControlMode.local();
        try {
            ControlMode.restore("Premium: fixture");
            if (ControlMode.localTransport()) {
                throw new AssertionError("Premium começou offline");
            }
            ControlMode.networkLost();
            if (ControlMode.local() || ControlMode.localTransport()) {
                throw new AssertionError("Falha de rede ativou controle local no modo API");
            }
            ControlMode.networkRestored();
            if (ControlMode.localTransport()) {
                throw new AssertionError("Reconexão não restaurou API");
            }
            ControlMode.restore("Local: fixture");
            ControlMode.networkLost();
            ControlMode.networkRestored();
            if (!ControlMode.local() || !ControlMode.localTransport()) {
                throw new AssertionError("Reconexão alterou modo gratuito");
            }
            ControlMode.restore("Premium: fixture");
            ControlMode.networkLost();
            AppAccess.logout();
            try {
                MediaBridge.command(
                        new MediaBridge.Session(
                                "0".repeat(32), "Spotify", "", "", false, true, true, true),
                        1,
                        0);
                throw new AssertionError("Offline ignorou logout");
            } catch (IllegalStateException expected) {
            }
        } finally {
            ControlMode.restore(previous ? "Local: fixture" : "Premium: fixture");
        }
        System.out.println(
                "Offline: modo preservado, reconexão e bloqueio de comandos após logout verificados.");
    }
}

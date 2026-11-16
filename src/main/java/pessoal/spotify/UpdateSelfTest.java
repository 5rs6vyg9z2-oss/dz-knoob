package pessoal.spotify;

/** O app abre apenas o produto fixo da Store e não instala executáveis externos. */
final class UpdateSelfTest {
    static void verify() throws Exception {
        if (!AppUpdater.store()) {
            throw new AssertionError("Canal Store não ativado");
        }
        if (!AppUpdater.STORE_PAGE.getScheme().equals("https")
                || !AppUpdater.STORE_PAGE.getHost().equals("apps.microsoft.com")
                || !AppUpdater.STORE_PAGE.getPath().equals("/detail/" + AppUpdater.PRODUCT_ID)) {
            throw new AssertionError("Página da Store inválida");
        }
        if (!AppUpdater.STORE_APP.getScheme().equals("ms-windows-store")
                || !AppUpdater.STORE_APP.getHost().equals("pdp")
                || !AppUpdater.STORE_APP.getQuery().equals("ProductId=" + AppUpdater.PRODUCT_ID)) {
            throw new AssertionError("Destino de instalação inválido");
        }
        for (var method : AppUpdater.class.getDeclaredMethods()) {
            if (java.util.Set.of("fetch", "download", "install", "check")
                    .contains(method.getName())) {
                throw new AssertionError("Instalação externa ainda disponível");
            }
        }
        AppUpdater.current();
        System.out.println(
                "STORE_UPDATE_OK: destinos Microsoft fixos, sem consulta de manifesto, download ou execução de instaladores externos.");
    }
}

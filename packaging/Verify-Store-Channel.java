import java.lang.reflect.*;

class VerifyStoreChannel {
    public static void main(String[] args) throws Exception {
        Class<?> updater = Class.forName("pessoal.spotify.AppUpdater");
        Method store = updater.getDeclaredMethod("store");
        store.setAccessible(true);
        if (!Boolean.TRUE.equals(store.invoke(null))) {
            throw new AssertionError("Canal incorreto");
        }
        for (Method method : updater.getDeclaredMethods()) {
            if (java.util.Set.of("fetch", "download", "install", "check")
                    .contains(method.getName())) {
                throw new AssertionError("Instalador externo disponível");
            }
        }
        System.out.println(
                "STORE_CHANNEL_OK: distribuição e atualização exclusivas da Microsoft Store.");
    }
}

import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

class AuditRedirectedConfig {
    public static void main(String[] args) throws Exception {
        Path path = Path.of(args[0]);
        Class<?> secure = Class.forName("pessoal.spotify.SecureFiles");
        int accepted = 0;
        Method read = secure.getDeclaredMethod("read", Path.class, int.class);
        read.setAccessible(true);
        Method write = secure.getDeclaredMethod("write", Path.class, byte[].class);
        write.setAccessible(true);
        try {
            read.invoke(null, path, 100);
            System.out.println("Leitura aceitou configuração em pasta redirecionada");
            accepted++;
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof java.io.IOException)) {
                throw e;
            }
        }
        try {
            write.invoke(null, path, new byte[] {7, 7});
            System.out.println("Gravação escapou pela pasta redirecionada");
            accepted++;
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof java.io.IOException)) {
                throw e;
            }
        }
        if (accepted > 0) {
            throw new AssertionError("Redirecionamento de configuração aceito: " + accepted);
        }
        System.out.println(
                "Configuração redirecionada: leitura e gravação recusadas antes de acessar o arquivo externo à pasta escolhida.");
    }
}

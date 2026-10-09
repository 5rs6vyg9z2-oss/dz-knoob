import java.lang.reflect.*;
import java.nio.file.Path;
class VerifyStoreChannel {
 public static void main(String[] args)throws Exception{
  Class<?> updater=Class.forName("pessoal.spotify.AppUpdater");var store=updater.getDeclaredMethod("store");store.setAccessible(true);
  if(!Boolean.TRUE.equals(store.invoke(null)))throw new AssertionError("Canal Store não ativado");
  var install=updater.getDeclaredMethod("install",Class.forName("pessoal.spotify.AppUpdater$Release"),Path.class);install.setAccessible(true);
  try{install.invoke(null,new Object[]{null,null});throw new AssertionError("Instalador externo aceito");}catch(InvocationTargetException e){if(!(e.getCause() instanceof IllegalStateException)||!e.getCause().getMessage().contains("Microsoft Store"))throw e;}
  System.out.println("STORE_CHANNEL_OK: edição Store bloqueia instalador externo antes de acessar arquivos; nenhum instalador executado.");
 }
}

package pessoal.spotify;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.*;

/** Atualizações assinadas por uma chave fixa; nenhuma URL ou comando vem do manifesto. */
final class AppUpdater {
    static boolean store(){return Boolean.getBoolean("knoob.store");}
    static final URI ORIGIN=URI.create("https://dz-knoob.dxgtzbppmn.chatgpt.site/downloads/");
    static final long MAXIMUM=120L*1024*1024;
    record Part(String file,int bytes){}
    record Release(String version,String filename,long bytes,String sha256,List<Part> parts){}
    interface Fetch{byte[] get(String file,int maximum)throws Exception;}
    static final class HttpFailure extends IOException {
        final int status;
        HttpFailure(int status){super("Servidor de atualizações respondeu HTTP "+status+". Verifique sua conexão ou tente novamente.");this.status=status;}
    }
    static byte[] retry(Fetch fetch,String file,int maximum,java.util.function.IntConsumer pause)throws Exception{
        for(int attempt=0;;attempt++)try{return fetch.get(file,maximum);}catch(IOException ex){
            if(Thread.currentThread().isInterrupted()||attempt>=2||ex instanceof HttpFailure h&&h.status!=408&&h.status!=429&&h.status<500)throw ex;
            pause.accept((attempt+1)*1000);
        }
    }
    private static void pause(int ms){try{Thread.sleep(ms);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new java.util.concurrent.CancellationException("Download cancelado.");}}
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    static String current(){try(var in=AppUpdater.class.getResourceAsStream("/app-version.properties")){if(in==null)throw new IOException();Properties p=new Properties();p.load(in);String version=p.getProperty("version");numbers(version);return version;}catch(Exception ex){throw new IllegalStateException("Versão do aplicativo indisponível.");}}
    private static int[] numbers(String version){if(version==null||!version.matches("[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}(?:-beta)?"))throw new IllegalArgumentException("Versão inválida.");return Arrays.stream(version.replace("-beta","").split("\\.")).mapToInt(Integer::parseInt).toArray();}
    static boolean newer(String offered,String installed){int[] a=numbers(offered),b=numbers(installed);for(int i=0;i<3;i++){if(a[i]!=b[i])return a[i]>b[i];}return false;}
    static PublicKey publicKey()throws Exception{try(var in=AppUpdater.class.getResourceAsStream("/update-public-key.der")){if(in==null)throw new IOException("Chave de atualização ausente.");return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(in.readNBytes(1024)));}}
    static byte[] fetch(String file,int maximum)throws Exception{
        if(!file.matches("release\\.(?:json|sig)|part-[0-9]{2}\\.bin"))throw new IllegalArgumentException("Arquivo de atualização inválido.");
        return retry((name,limit)->{var response=HTTP.send(HttpRequest.newBuilder(URI.create(ORIGIN.resolve(name).toString()+"?v="+Long.toUnsignedString(System.nanoTime()))).timeout(Duration.ofSeconds(120)).header("Cache-Control","no-cache, no-store").GET().build(),HttpJson.bytes(limit));
            if(response.statusCode()!=200)throw new HttpFailure(response.statusCode());return response.body();},file,maximum,AppUpdater::pause);
    }
    static Release check()throws Exception{return read(fetch("release.json",32768),fetch("release.sig",128),publicKey());}
    static Release read(byte[] data,byte[] signed,PublicKey key)throws Exception{
        if(data.length>32768||signed.length!=64)throw new SecurityException("Assinatura de atualização inválida.");
        Signature signature=Signature.getInstance("Ed25519");signature.initVerify(key);signature.update(data);if(!signature.verify(signed))throw new SecurityException("Atualização não autenticada. Nenhum arquivo será executado.");
        var json=HttpJson.object(new String(data,java.nio.charset.StandardCharsets.UTF_8));
        if(!json.keySet().equals(Set.of("version","filename","bytes","sha256","parts")))throw new SecurityException("Manifesto de atualização inválido.");
        String version=json.get("version").getAsString();numbers(version);String filename=json.get("filename").getAsString(),hash=json.get("sha256").getAsString();
        if(!filename.equals("DZ-KnooB-"+version+".exe")||!hash.matches("[a-f0-9]{64}"))throw new SecurityException("Dados de atualização inválidos.");
        long size=integer(json.get("bytes"));if(size<=0||size>MAXIMUM)throw new SecurityException("Atualização excede o limite.");
        List<Part> parts=new ArrayList<>();long total=0;var array=json.getAsJsonArray("parts");if(array.isEmpty()||array.size()>12)throw new SecurityException("Partes de atualização inválidas.");
        for(var element:array){var item=element.getAsJsonObject();if(!item.keySet().equals(Set.of("file","bytes")))throw new SecurityException("Parte inválida.");String file=item.get("file").getAsString();long count=integer(item.get("bytes"));if(!file.equals(String.format(Locale.ROOT,"part-%02d.bin",parts.size()))||count<=0||count>10*1024*1024)throw new SecurityException("Parte de atualização inválida.");total+=count;parts.add(new Part(file,(int)count));}
        if(total!=size)throw new SecurityException("Tamanho de atualização inconsistente.");return new Release(version,filename,size,hash,List.copyOf(parts));
    }
    private static long integer(com.google.gson.JsonElement value){if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber()||!value.getAsString().matches("[0-9]{1,9}"))throw new SecurityException("Tamanho inválido.");return value.getAsLong();}
    static Path download(Release release,Fetch fetch,Path parent,java.util.function.IntConsumer progress)throws Exception{
        if(!Files.isDirectory(parent,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(parent)||!parent.toRealPath().equals(parent.toAbsolutePath().normalize()))throw new IOException("Pasta de atualização inválida.");
        Path folder=Files.createTempDirectory(parent,"update-");SecureFiles.privateDirectory(folder);Path exe=folder.resolve("update.exe");boolean complete=false;
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long total=0;
            try(var out=Files.newOutputStream(exe,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){SecureFiles.privateAcl(exe);for(Part part:release.parts()){if(Thread.currentThread().isInterrupted())throw new InterruptedException();byte[] data=fetch.get(part.file(),part.bytes()+1);if(data.length!=part.bytes())throw new SecurityException("Download incompleto ou excessivo.");out.write(data);digest.update(data);total+=data.length;progress.accept((int)(total*100/release.bytes()));}}
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();if(total!=release.bytes()||!HexFormat.of().formatHex(digest.digest()).equals(release.sha256()))throw new SecurityException("O download foi alterado. Atualização bloqueada.");complete=true;return exe;
        }finally{if(!complete){Files.deleteIfExists(exe);Files.deleteIfExists(folder);}}
    }
    static Path download(Release release,java.util.function.IntConsumer progress)throws Exception{
        if(!newer(release.version(),current()))throw new IllegalStateException("Esta versão já está instalada.");return download(release,AppUpdater::fetch,AppPaths.updates(),progress);
    }
    static void install(Release release,Path exe)throws Exception{
        if(store())throw new IllegalStateException("Esta edição é atualizada pela Microsoft Store.");
        if(!Boolean.getBoolean("knoob.installed"))throw new IllegalStateException("Instale primeiro a versão com atualizações. A cópia de desenvolvimento não é substituída pelo instalador.");
        Path root=AppPaths.updates().toRealPath();Path real=exe.toRealPath();
        if(Files.isSymbolicLink(exe)||!Files.isRegularFile(exe,LinkOption.NOFOLLOW_LINKS)||!real.startsWith(root)||!real.getFileName().toString().equals("update.exe"))throw new SecurityException("Instalador fora da pasta protegida.");
        if(!newer(release.version(),current())||Files.size(real)!=release.bytes())throw new SecurityException("Versão ou tamanho de atualização inválido.");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");try(var in=Files.newInputStream(real,LinkOption.NOFOLLOW_LINKS)){byte[] buffer=new byte[65536];int read;long total=0;while((read=in.read(buffer))!=-1){total+=read;if(total>MAXIMUM)throw new SecurityException("Atualização excessiva.");digest.update(buffer,0,read);}}
        if(!HexFormat.of().formatHex(digest.digest()).equals(release.sha256()))throw new SecurityException("Arquivo alterado após o download. Atualização bloqueada.");
        new ProcessBuilder(real.toString()).start();AppLifecycle.exit(0);
    }
}

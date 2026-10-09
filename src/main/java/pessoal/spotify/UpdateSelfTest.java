package pessoal.spotify;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Provedor e instalador sintéticos: nunca executa um arquivo ou instala software. */
final class UpdateSelfTest {
    interface Check{void run()throws Exception;}
    private static void reject(Check check)throws Exception{try{check.run();throw new AssertionError("Atualização hostil aceita");}catch(SecurityException|IllegalArgumentException|java.io.IOException expected){}}
    static byte[] sign(byte[] data,PrivateKey key)throws Exception{Signature s=Signature.getInstance("Ed25519");s.initSign(key);s.update(data);return s.sign();}
    static void verify()throws Exception{
        int[] attempts={0};byte[] retryResult=AppUpdater.retry((file,max)->{if(++attempts[0]<3)throw new java.io.IOException("rede temporariamente indisponível");return new byte[]{1};},"part-00.bin",2,ms->{});
        if(attempts[0]!=3||retryResult.length!=1)throw new AssertionError("Download não recuperou falha transitória");
        attempts[0]=0;reject(()->AppUpdater.retry((file,max)->{attempts[0]++;throw new AppUpdater.HttpFailure(403);},"part-00.bin",2,ms->{}));if(attempts[0]!=1)throw new AssertionError("Permissão negada foi repetida");
        attempts[0]=0;reject(()->AppUpdater.retry((file,max)->{attempts[0]++;throw new SecurityException("arquivo hostil");},"part-00.bin",2,ms->{}));if(attempts[0]!=1)throw new AssertionError("Falha de segurança foi repetida");
        attempts[0]=0;reject(()->AppUpdater.retry((file,max)->{attempts[0]++;throw new AppUpdater.HttpFailure(503);},"part-00.bin",2,ms->{}));if(attempts[0]!=3)throw new AssertionError("Tentativas sem limite");
        byte[] payload="instalador-ficticio".getBytes(StandardCharsets.UTF_8);String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        String text="{\"version\":\"1.4.1-beta\",\"filename\":\"DZ-KnooB-1.4.1-beta.exe\",\"bytes\":"+payload.length+",\"sha256\":\""+hash+"\",\"parts\":[{\"file\":\"part-00.bin\",\"bytes\":"+payload.length+"}]}";
        var key=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();byte[] data=text.getBytes(StandardCharsets.UTF_8),signed=sign(data,key.getPrivate());var release=AppUpdater.read(data,signed,key.getPublic());
        if(!AppUpdater.newer("1.10.0-beta","1.9.9")||AppUpdater.newer("1.4.0-beta","1.4.0")||AppUpdater.newer("1.3.9-beta","1.4.0"))throw new AssertionError("Comparação de versão incorreta");
        reject(()->AppUpdater.read(data,new byte[64],key.getPublic()));reject(()->AppUpdater.read(data,signed,KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic()));
        for(String mutation:List.of(text.replace("1.4.1-beta","../evil"),text.replace("part-00.bin","../evil.exe"),text.replace("part-00.bin","https://evil.invalid/evil.exe"),text.replace("part-00.bin","part-01.bin"),text.replace("\"bytes\":"+payload.length,"\"bytes\":999999999"),text.replace("\"sha256\":","\"url\":\"https://evil.invalid\",\"sha256\":"),text.replace("\"version\":","\"version\":\"1.4.1-beta\",\"version\":"),text.replace("\"bytes\":"+payload.length,"\"bytes\":0.1"))){byte[] changed=mutation.getBytes(StandardCharsets.UTF_8);reject(()->AppUpdater.read(changed,sign(changed,key.getPrivate()),key.getPublic()));}
        byte[] altered=data.clone();altered[0]='[';reject(()->AppUpdater.read(altered,signed,key.getPublic()));reject(()->AppUpdater.read(new byte[32769],signed,key.getPublic()));
        Path folder=Files.createTempDirectory("dz-update-test-");SecureFiles.privateDirectory(folder);
        try{
            Path downloaded=AppUpdater.download(release,(file,max)->payload,folder,p->{});if(!Arrays.equals(payload,SecureFiles.read(downloaded,100)))throw new AssertionError("Download alterou o arquivo");Files.delete(downloaded);Files.delete(downloaded.getParent());
            reject(()->AppUpdater.download(release,(file,max)->Arrays.copyOf(payload,payload.length-1),folder,p->{}));
            reject(()->AppUpdater.download(release,(file,max)->Arrays.copyOf(payload,payload.length+1),folder,p->{}));
            reject(()->AppUpdater.download(release,(file,max)->new byte[payload.length],folder,p->{}));
            try(var files=Files.list(folder)){if(files.findAny().isPresent())throw new AssertionError("Falha de atualização deixou arquivo executável");}
            reject(()->AppUpdater.fetch("../evil.exe",10));reject(()->AppUpdater.fetch("https://evil.invalid",10));
            AppUpdater.publicKey();AppUpdater.current();
        }finally{Files.delete(folder);}
        System.out.println("Atualizações: assinatura Ed25519, chave fixa, versão, traversal, campos extras/duplicados, limites, integridade, truncamento e limpeza de falhas verificados; nenhum instalador executado.");
    }
}

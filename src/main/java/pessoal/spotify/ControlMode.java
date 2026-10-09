package pessoal.spotify;

/** Escolha local, não representa uma concessão de Premium pelo aplicativo. */
final class ControlMode {
    private static volatile boolean local;
    private static volatile boolean offline;
    static void networkLost(){offline=true;}
    static void networkRestored(){offline=false;}
    static void networkLost(long ticket){synchronized(AppAccess.class){if(AppAccess.active()&&AppAccess.generation()==ticket)offline=true;}}
    static void networkRestored(long ticket){synchronized(AppAccess.class){if(AppAccess.active()&&AppAccess.generation()==ticket)offline=false;}}
    static boolean localTransport(){return local||offline;}
    static boolean local(){return local;}
    static void restore(String session){local=session.startsWith("Local: ");offline=false;}
    static String session(boolean localMode,String account){return (localMode?"Local: ":"Premium: ")+account;}
    static boolean free(String plan){return "free".equalsIgnoreCase(plan)||"open".equalsIgnoreCase(plan);}
    static boolean ready(SpotifyApi api){return AppAccess.active()&&(local||api.connected());}
    private static void officialAuthorization(SpotifyApi api){if(!api.playbackAuthorized())throw new IllegalStateException("Autorize reprodução em Players e aparelhos → Conectar / ativar API oficial do Spotify. Nenhum volume local foi alterado.");}
    static void clicks(SpotifyApi api,int count)throws Exception{long ticket=AppAccess.ticket();if(local)LocalControl.INSTANCE.clicks(count);else{officialAuthorization(api);if(offline&&!api.remoteTarget()){LocalPlayers.spotifyClicks(count,ticket);return;}try{api.clicks(count);}catch(SpotifyApi.DeviceUnavailable ex){networkLost(ticket);AppAccess.require(ticket);LocalPlayers.spotifyClicks(count,ticket);}catch(java.io.IOException ex){networkLost(ticket);AppAccess.require(ticket);throw new IllegalStateException(api.remoteTarget()?"Sem conexão com o aparelho remoto. Nenhum comando local foi enviado.":"Conexão indisponível. O próximo clique usará o Spotify local; o comando não foi repetido para evitar pular duas faixas.",ex);}}}
    static void volume(SpotifyApi api,int change)throws Exception{long ticket=AppAccess.ticket();if(local)LocalControl.INSTANCE.volume(change);else{officialAuthorization(api);if(offline&&!api.remoteTarget()){LocalPlayers.spotifyVolume(change,ticket);return;}try{api.volume(change);}catch(SpotifyApi.DeviceUnavailable ex){networkLost(ticket);AppAccess.require(ticket);LocalPlayers.spotifyVolume(change,ticket);}catch(java.io.IOException ex){networkLost(ticket);AppAccess.require(ticket);throw new IllegalStateException(api.remoteTarget()?"Sem conexão com o aparelho remoto. Nenhum áudio local foi alterado.":"Conexão indisponível. O próximo giro ajustará somente o áudio do Spotify neste computador.",ex);}}}
    static void requireLocalAudio(AudioSessions.Source source,long ticket){synchronized(AppAccess.class){AppAccess.require(ticket);if(!localTransport()||!local&&!source.executable().equalsIgnoreCase("spotify.exe"))throw new IllegalStateException("Este áudio não pertence ao destino autorizado.");}}
    static void requireLocalMedia(MediaBridge.Session session,long ticket){synchronized(AppAccess.class){AppAccess.require(ticket);if(!localTransport()||!local&&!PlayerRouting.spotifySession(session))throw new IllegalStateException("Este player não pertence ao destino autorizado.");}}
    static void remoteAllowed(){if(local)throw new IllegalStateException("Dispositivos Spotify são exclusivos do modo Premium. No modo gratuito, escolha um aplicativo deste computador.");}
}

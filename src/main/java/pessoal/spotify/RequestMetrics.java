package pessoal.spotify;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Contadores locais da Web API; não guarda URLs, tokens ou dados de conta. */
final class RequestMetrics {
    private static final ThreadLocal<Boolean> AUTOMATIC=ThreadLocal.withInitial(()->false);
    static <T>T call(boolean automatic,Callable<T> action)throws Exception{boolean before=AUTOMATIC.get();AUTOMATIC.set(automatic);try{return action.call();}finally{AUTOMATIC.set(before);}}
    static void system(Runnable action){boolean before=AUTOMATIC.get();AUTOMATIC.set(true);try{action.run();}finally{AUTOMATIC.set(before);}}
    record Attempt(LocalDate date,boolean automatic){}
    record Day(LocalDate date,long automatic,long user,long automaticLimited,long userLimited){}
    record Summary(LocalDate today,List<Day> days,double dailyAverage,int completedDays,String error){}
    private static final class Counts{long automatic,user,automaticLimited,userLimited;}
    private final Path file;private final Clock clock;private final TreeMap<LocalDate,Counts> days=new TreeMap<>();
    private volatile String error="";private ScheduledExecutorService writer;
    private final Object flushLock=new Object();
    RequestMetrics(Path file){this(file,Clock.systemDefaultZone());}
    RequestMetrics(Path file,Clock clock){this.file=file;this.clock=clock;load();}
    private LocalDate today(){return LocalDate.now(clock);}
    private void rotate(){rotate(today());}
    private void rotate(LocalDate now){days.headMap(now.minusDays(29),false).clear();days.tailMap(now,false).clear();days.computeIfAbsent(now,d->new Counts());}
    synchronized Attempt begin(){LocalDate day=today();rotate(day);Counts c=days.get(day);boolean automatic=AUTOMATIC.get();if(automatic)c.automatic=Math.min(1_000_000_000L,c.automatic+1);else c.user=Math.min(1_000_000_000L,c.user+1);return new Attempt(day,automatic);}
    synchronized void end(Attempt attempt,int status){if(status!=429)return;Counts c=days.get(attempt.date());if(c==null)return;if(attempt.automatic())c.automaticLimited=Math.min(1_000_000_000L,c.automaticLimited+1);else c.userLimited=Math.min(1_000_000_000L,c.userLimited+1);}
    synchronized Summary summary(){LocalDate now=today();rotate(now);List<Day> result=new ArrayList<>();long sum=0;int complete=0;for(var e:days.descendingMap().entrySet()){Counts c=e.getValue();result.add(new Day(e.getKey(),c.automatic,c.user,c.automaticLimited,c.userLimited));if(e.getKey().isBefore(now)){sum+=c.automatic;complete++;}}return new Summary(now,List.copyOf(result),complete==0?0:(double)sum/complete,complete,error);}
    synchronized void start(){if(writer!=null)return;rotate();writer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"knoob-request-metrics");t.setDaemon(true);return t;});writer.scheduleWithFixedDelay(this::flush,0,60,TimeUnit.SECONDS);Runtime.getRuntime().addShutdownHook(new Thread(this::flush,"knoob-save-metrics"));}
    void flush(){synchronized(flushLock){flushNow();}}
    private void flushNow(){Properties values=new Properties();synchronized(this){rotate();for(var e:days.entrySet()){String key=e.getKey()+".";Counts c=e.getValue();values.setProperty(key+"auto",Long.toString(c.automatic));values.setProperty(key+"user",Long.toString(c.user));values.setProperty(key+"auto429",Long.toString(c.automaticLimited));values.setProperty(key+"user429",Long.toString(c.userLimited));}}
        try(var out=new java.io.ByteArrayOutputStream()){values.store(out,"DZ KnooB - contadores diarios locais da Web API Spotify");SecureFiles.write(file,out.toByteArray());error="";}catch(Exception ex){if(error.isEmpty())System.err.println("Não foi possível salvar os contadores de requisições.");error="Não foi possível salvar o histórico neste computador.";}}
    private void load(){if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return;try(var in=new java.io.ByteArrayInputStream(SecureFiles.read(file,131072))){Properties values=new Properties();values.load(in);for(String key:values.stringPropertyNames()){if(!key.matches("\\d{4}-\\d{2}-\\d{2}\\.(auto|user|auto429|user429)"))continue;LocalDate date=LocalDate.parse(key.substring(0,10));if(date.isAfter(today())||date.isBefore(today().minusDays(29)))continue;long count=Long.parseLong(values.getProperty(key));if(count<0||count>1_000_000_000L)continue;Counts c=days.computeIfAbsent(date,d->new Counts());switch(key.substring(11)){case "auto"->c.automatic=count;case "user"->c.user=count;case "auto429"->c.automaticLimited=count;case "user429"->c.userLimited=count;}}}catch(Exception ex){error="Não foi possível ler o histórico anterior.";}}
}

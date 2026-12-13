package tom.friday;

import android.content.Context;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * One conversation worker per persistent recorder. The wake/PCM worker is
 * never blocked by Gemini, its tools, or playback. The FrameBus is a lease:
 * loss of capture epoch/mute/policy revokes it and cancels the Live client.
 */
final class ConversationController {
    private final Context context;
    private final VoiceSession.Listener listener;
    private final Consumer<String> log;
    private final BooleanSupplier manual;
    private final FrameBus bus=new FrameBus();
    private volatile boolean busy,closed;
    private volatile long lastEndNs;
    private GeminiLiveClient client;
    private Thread worker;
    ConversationController(Context context,VoiceSession.Listener listener,
            Consumer<String> log,BooleanSupplier manual){
        this.context=context.getApplicationContext();this.listener=listener;
        this.log=log;this.manual=manual;
    }
    boolean busy(){return busy;}
    long rearmWatermark(){return lastEndNs;}
    boolean takeManual(){return !busy&&!closed&&manual.getAsBoolean();}
    private void emit(String line){if(log!=null)log.accept(line);}
    synchronized boolean begin(long epoch,long acceptedNs,String activation){
        if(busy||closed)return false;
        final long token=bus.open(epoch,acceptedNs);
        final GeminiLiveClient next=new GeminiLiveClient(context,FridayPrefs.key(context),
                FridayPrefs.model(context),listener,FridayPrefs.timed(context),bus,token);
        client=next;busy=true;
        emit("persistent_session_begin token="+token+" epoch="+epoch+" activation="+activation);
        worker=new Thread(()->{
            long start=SystemClock.elapsedRealtime();
            try{next.run();}
            catch(LinkageError e){emit("persistent_session_error "+e.getClass().getSimpleName());}
            finally{
                synchronized(ConversationController.this){
                    bus.close(token);
                    emit("persistent_session_end token="+token+" reason="+bus.reason()+
                        " high_water="+bus.highWater()+" elapsed_ms="+(SystemClock.elapsedRealtime()-start));
                    lastEndNs=System.nanoTime();client=null;worker=null;busy=false;
                }
            }
        },"friday-live");
        try{worker.start();}
        catch(RuntimeException e){bus.close(token);client=null;worker=null;busy=false;throw e;}
        return true;
    }
    void publish(short[] frame,long epoch,long captureNs,long enqueueNs,boolean anchored){
        bus.offer(frame,epoch,captureNs,enqueueNs,anchored);
    }
    synchronized void invalidate(String reason){
        bus.invalidate(reason);
        if(client!=null)client.cancel();
    }
    void shutdown(){
        Thread t;
        synchronized(this){closed=true;invalidate("capture_closed");t=worker;}
        if(t!=null&&t!=Thread.currentThread()){
            try{t.join(16000);}catch(InterruptedException e){Thread.currentThread().interrupt();}
            if(t.isAlive())emit("persistent_session_stop_timeout");
        }
    }
}

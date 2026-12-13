package tom.friday;

import android.content.Context;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * One conversation worker per persistent recorder. The wake/PCM worker is
 * never blocked by Gemini, its tools, or playback. The FrameBus is a lease:
 * capture loss revokes PCM; hard policy/mute/stop also cancel transport.
 */
final class ConversationController {
    private final Context context;
    private final VoiceSession.Listener listener;
    private final Consumer<String> log;
    private final BooleanSupplier manual;
    private final FrameBus bus=new FrameBus();
    private volatile boolean busy,closed;
    private boolean hardInvalidated;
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
        client=next;busy=true;hardInvalidated=false;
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
        hardInvalidated=true;bus.invalidate(reason);
        if(client!=null)client.cancel();
    }
    synchronized void onCaptureDiscontinuity(String reason){
        boolean wasCollecting=bus.invalidateSoft(reason);
        if(wasCollecting&&client!=null)client.cancel();
    }
    void shutdown(){
        Thread t;boolean drain;
        synchronized(this){
            closed=true;t=worker;
            drain=!hardInvalidated&&busy&&!bus.collecting();
            if(drain)onCaptureDiscontinuity("capture_closed");
            else invalidate("capture_closed");
        }
        if(t==null||t==Thread.currentThread())return;
        try{
            if(drain)t.join(8000);
            synchronized(this){if(t.isAlive()&&worker==t)invalidate("capture_closed");}
            t.join(8000);
        }catch(InterruptedException e){
            synchronized(this){if(worker==t)invalidate("capture_closed");}
            Thread.currentThread().interrupt();
        }
        if(t.isAlive())emit("persistent_session_stop_timeout");
    }
}

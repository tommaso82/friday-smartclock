package tom.friday;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.*;
import android.util.Log;
import java.util.concurrent.atomic.AtomicBoolean;

public final class FridayVoiceService extends Service {
    private static final String CHANNEL="friday_voice";
    static volatile boolean running;
    static volatile String status="Fermo";
    private static final Object WORKER_LOCK=new Object();
    private final AtomicBoolean manual=new AtomicBoolean();
    private volatile boolean stopped;
    private volatile WakeWordListener wake;
    private volatile GeminiLiveClient voice;
    private volatile ConversationController persistent;
    private Thread loop;
    private boolean trialMode;
    private static volatile LanMediaServer lanServer;
    static String lanStatus(){LanMediaServer s=lanServer;return s==null?"Spento":s.statusText();}
    private void configureLan(){
        if(FridayPrefs.lanMediaEnabled(this)){
            if(lanServer==null||!lanServer.isRunning()){
                LanMediaServer old=lanServer;if(old!=null)old.stop();
                LanMediaServer next=new LanMediaServer(this,FridayPrefs.dlnaUdn(this));lanServer=next;next.start();
            }
        }else stopLan();
    }
    private void stopLan(){LanMediaServer s=lanServer;lanServer=null;if(s!=null)s.stop();}
    private PowerManager.WakeLock lock;
    @Override public void onCreate(){
        super.onCreate();
        RadioPlayer.INSTANCE.enable();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Friday",NotificationManager.IMPORTANCE_LOW));
        startForeground(17,notification("Avvio assistente"));
        running=true;
        PowerManager pm=getSystemService(PowerManager.class);
        lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"friday:VoiceService");lock.setReferenceCounted(false);lock.acquire();
    }
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,FridayVoiceService.class).setAction("stop"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setContentTitle("Friday").setContentText(s).setSmallIcon(R.drawable.ic_friday_notify).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).addAction(new Notification.Action.Builder(null,"Ferma",stop).build()).build();
    }
    private void state(String value){if(stopped)return;status=value;Log.i("Friday",value);getSystemService(NotificationManager.class).notify(17,notification(value));}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        String action=intent==null?"start":intent.getAction();
        if("stop".equals(action)){FridayPrefs.setServiceArmed(this,false);stopSelf();return START_NOT_STICKY;}
        if(intent==null&&!FridayPrefs.serviceArmed(this)){stopSelf();return START_NOT_STICKY;}
        if ("trial".equals(action)) {
            if (loop == null) {
                trialMode = true;
                loop = new Thread(() -> {
                    synchronized (WORKER_LOCK) { if (!stopped) runTrial(); }
                }, "friday-wake-trial");
                loop.start();
            }
            return START_NOT_STICKY;
        }
        if (trialMode) return START_NOT_STICKY;
        if(FridayPrefs.key(this).isEmpty()){stopSelf();return START_NOT_STICKY;}
        if(!"start".equals(action)&&!"talk".equals(action)){stopSelf();return START_NOT_STICKY;}
        FridayPrefs.setServiceArmed(this,true);
        configureLan();
        if("talk".equals(action)){
            ConversationController p=persistent;
            if(voice!=null||(p!=null&&p.busy()))return START_STICKY;
            manual.set(true);WakeWordListener w=wake;if(w!=null&&p==null)w.stop();
        }
        else if(loop!=null){manual.set(false);ConversationController p=persistent;if(p!=null)p.invalidate("restart_requested");WakeWordListener w=wake;if(w!=null)w.stop();}
        if(loop==null){loop=new Thread(()->{synchronized(WORKER_LOCK){if(!stopped)work();}},"friday-voice");loop.start();}
        return START_STICKY;
    }
    private void runTrial() {
        String model = FridayPrefs.wake(this);
        int source = FridayPrefs.wakeSource(this);
        WakeTrial trial = new WakeTrial(line -> Log.i("Friday", "trial " + line));
        String result = "Prova interrotta";
        try {
            WakeWordListener listener = new WakeWordListener();
            wake = listener;
            if (stopped) return;
            state("Prova locale · " + FridayPrefs.wakeLabel(this) + " · "+WakeCaptureOptions.name(FridayPrefs.wakeProfile(this))+" · src " + source);
            listener.listen(this, () -> {}, line -> Log.i("Friday", "trial " + line),
                model, null, source, trial);
            result = trial.result();
        } catch (Exception | LinkageError error) {
            result = "Errore prova: " + error.getClass().getSimpleName();
        } finally {
            wake = null;
            String summary = FridayPrefs.wakeLabel(this) + " · "+WakeCaptureOptions.name(FridayPrefs.wakeProfile(this))+" · src " + source + " · " + result;
            FridayPrefs.get(this).edit().putString("trial_result", summary).apply();
            Log.i("Friday", "trial result " + summary);
            if (!stopped) stopSelf();
        }
    }
    private VoiceSession.Listener sessionListener(){
        return new VoiceSession.Listener(){
            public void onState(String value){state(value);}
            public void onEvent(String name,String detail){
                boolean include=java.util.Arrays.asList("gemini_connected","native_tool_start","native_tool","capture_policy",
                    "microphone_started","microphone_released","playback_completed","listen_cue","capture_end","audio_end",
                    "response_started","conversation_state","local_vad","server_vad","server_event","follow_up_quiet","no_response",
                    "ready","turn_policy","cast_suspend").contains(name);
                Log.i("Friday","session "+name+(include?" "+detail:""));
            }
        };
    }
    private void persistentWork() throws Exception{
        String selected=FridayPrefs.wake(this);int source=FridayPrefs.wakeSource(this);
        state("Avvio audio persistente · "+FridayPrefs.wakeLabel(this)+" · src "+source);
        Log.i("Friday","persistent mode native wake_and_live_source="+source+" saved_legacy_live_source="+FridayPrefs.liveSource(this));
        ConversationController controller=new ConversationController(this,sessionListener(),
            d->Log.i("Friday","audio "+d),()->manual.getAndSet(false));
        persistent=controller;
        WakeWordListener w=new WakeWordListener();wake=w;
        if(stopped)w.stop();
        try{
            w.listenPersistent(this,()->state("Pronto · "+w.activeLabel()+" · persistente src "+source),
                d->Log.i("Friday","wake "+d),selected,
                silenced->state(silenced?"Microfono silenziato da Android · src "+source:"Microfono disponibile · riarmo "+w.activeLabel()+" · src "+source),
                source,controller);
        }finally{
            controller.shutdown();wake=null;persistent=null;
        }
    }
    private void work(){
        AudioManager audio=(AudioManager)getSystemService(Context.AUDIO_SERVICE);
        while(!stopped){
            try{
                if(audio.isMicrophoneMute()){manual.set(false);state("Microfono disattivato");SystemClock.sleep(1200);continue;}
                if(FridayPrefs.persistentAudio(this)&&FridayPrefs.wakeProfile(this)==WakeCaptureOptions.NATIVE){
                    persistentWork();if(!stopped)SystemClock.sleep(200);continue;
                }
                boolean go=manual.getAndSet(false);
                String activation=go?"manual":"wake";
                if(!go){
                    WakeWordListener w=new WakeWordListener();wake=w;
                    if(stopped||manual.get())w.stop();
                    String selected=FridayPrefs.wake(this);int source=FridayPrefs.wakeSource(this);int profile=FridayPrefs.wakeProfile(this);
                    state("Avvio wake · "+FridayPrefs.wakeLabel(this)+" · "+WakeCaptureOptions.name(profile)+" · src "+source);
                    go=w.listen(this,()->state("Pronto · "+w.activeLabel()+" · src "+source),d->Log.i("Friday","wake "+d),selected,
                            silenced->state(silenced?"Microfono silenziato da Android · src "+source:profile==WakeCaptureOptions.LEGACY?"Pronto · "+w.activeLabel()+" · src "+source:"Microfono disponibile · riarmo "+w.activeLabel()+" · src "+source),source);
                    wake=null;
                    boolean requested=manual.getAndSet(false);
                    if(requested){activation="manual";go=true;}
                }
                if(stopped)break;
                if(!go){SystemClock.sleep(200);continue;}
                if(audio.isMicrophoneMute())continue;
                state("Attivato · "+activation+" · Gemini src "+FridayPrefs.liveSource(this));
                GeminiLiveClient client=new GeminiLiveClient(this,FridayPrefs.key(this),FridayPrefs.model(this),sessionListener(),FridayPrefs.timed(this));
                voice=client;if(stopped)client.cancel();client.run();voice=null;
                SystemClock.sleep(400);
            }catch(Exception|LinkageError e){wake=null;voice=null;state("Errore · "+e.getClass().getSimpleName()+" · wake src "+FridayPrefs.wakeSource(this)+" / Gemini src "+FridayPrefs.liveSource(this));SystemClock.sleep(2000);}
        }
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        stopped=true;running=false;status="Fermo";
        ConversationController p=persistent;if(p!=null)p.invalidate("service_stop");
        WakeWordListener w=wake;if(w!=null)w.stop();GeminiLiveClient v=voice;if(v!=null)v.cancel();
        stopLan();
        RadioPlayer.INSTANCE.shutdown();
        if(lock!=null&&lock.isHeld())lock.release();
        stopForeground(true);super.onDestroy();
    }
}

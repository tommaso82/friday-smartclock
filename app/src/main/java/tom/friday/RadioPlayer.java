package tom.friday;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.net.Uri;
import org.json.JSONObject;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** One owned live player; callbacks are generation-scoped, no idle worker. */
final class RadioPlayer {
    static final RadioPlayer INSTANCE=new RadioPlayer();
    enum State{IDLE,PREPARING,PLAYING,PAUSED,SUSPENDED_FOR_VOICE}
    private static final long STALE_MS=15000;
    private static final AudioAttributes ATTRS=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private State state=State.IDLE;
    private Context context;private RadioCatalog.Station station;
    private MediaPlayer player;private AudioFocusRequest focus;
    private CountDownLatch ready;private boolean prepared,resumePending,resumeOnFocus,enabled;
    private long generation,focusEpoch,pausedAt,voiceSerial,voiceToken;
    private RadioPlayer(){}
    synchronized void enable(){enabled=true;}
    synchronized void shutdown(){enabled=false;voiceToken=0;clear();}
    synchronized boolean active(){return state!=State.IDLE;}
    private void abandon(){
        AudioFocusRequest f=focus;focus=null;focusEpoch++;
        if(f!=null&&context!=null)try{context.getSystemService(AudioManager.class).abandonAudioFocusRequest(f);}catch(RuntimeException ignored){}
    }
    private void clear(){
        generation++;state=State.IDLE;prepared=resumePending=resumeOnFocus=false;
        if(ready!=null){ready.countDown();ready=null;}
        MediaPlayer p=player;player=null;abandon();station=null;context=null;
        if(p!=null)release(p);
    }
    private static void release(MediaPlayer p){try{p.reset();}catch(RuntimeException ignored){}try{p.release();}catch(RuntimeException ignored){}}
    private long reserve(Context c,RadioCatalog.Station s){
        clear();context=c.getApplicationContext();station=s;state=State.PREPARING;resumePending=true;
        return generation;
    }
    private boolean pauseNative(){
        try{player.setVolume(0,0);player.pause();pausedAt=SystemClock.elapsedRealtime();return true;}
        catch(RuntimeException e){clear();return false;}
    }
    synchronized long suspendForVoice(){
        if(!enabled)return 0;
        voiceToken=++voiceSerial;
        if(state==State.PLAYING){
            if(pauseNative()){state=State.SUSPENDED_FOR_VOICE;resumePending=true;abandon();}
        }else if(state==State.PAUSED&&resumeOnFocus){
            state=State.SUSPENDED_FOR_VOICE;resumePending=true;resumeOnFocus=false;abandon();
        }
        return voiceToken;
    }
    private enum Start{PLAYING,FAILED,DENIED}
    private Start startLocked(){
        if(player==null||!prepared)return Start.FAILED;
        try{
            if(focus==null){
                final long epoch=++focusEpoch;
                AudioFocusRequest request=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(ATTRS).setOnAudioFocusChangeListener(change->focusChanged(epoch,change)).build();
                AudioManager audio=context.getSystemService(AudioManager.class);
                if(audio==null||audio.requestAudioFocus(request)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){clear();return Start.DENIED;}
                focus=request;
            }
            player.setVolume(1,1);player.start();state=State.PLAYING;resumePending=resumeOnFocus=false;return Start.PLAYING;
        }catch(RuntimeException e){clear();return Start.FAILED;}
    }
    private void focusChanged(long epoch,int change){
        long refresh=-1;
        synchronized(this){
            if(epoch!=focusEpoch||focus==null||player==null)return;
            if(change==AudioManager.AUDIOFOCUS_LOSS){clear();return;}
            if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){
                if(state==State.PLAYING&&pauseNative()){state=State.PAUSED;resumeOnFocus=true;}
            }else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){
                if(state==State.PLAYING)try{player.setVolume(.2f,.2f);}catch(RuntimeException e){clear();}
            }else if(change==AudioManager.AUDIOFOCUS_GAIN){
                if(resumeOnFocus){
                    if(voiceToken!=0){state=State.SUSPENDED_FOR_VOICE;resumePending=true;resumeOnFocus=false;abandon();}
                    else if(expired())refresh=reserve(context,station);
                    else startLocked();
                }else if(state==State.PLAYING)try{player.setVolume(1,1);}catch(RuntimeException e){clear();}
            }
        }
        if(refresh>=0){final long ticket=refresh;new Thread(()->prepare(ticket),"friday-radio-refresh").start();}
    }
    private boolean expired(){return SystemClock.elapsedRealtime()-pausedAt>STALE_MS;}
    private boolean prepare(long ticket){
        RadioCatalog.Station s;Context c;
        synchronized(this){if(!enabled||generation!=ticket)return false;s=station;c=context;}
        MediaPlayer local=null;
        try{
            String url=RadioCatalog.playbackUrl(s);
            synchronized(this){if(!enabled||generation!=ticket)return false;}
            local=new MediaPlayer();local.setAudioAttributes(ATTRS);
            local.setDataSource(c,Uri.parse(url),Collections.singletonMap("android-allow-cross-domain-redirect","0"));
            final MediaPlayer p=local;final CountDownLatch latch=new CountDownLatch(1);
            synchronized(this){
                if(!enabled||generation!=ticket)return false;
                player=p;local=null;ready=latch;
                p.setOnPreparedListener(mp->{synchronized(this){if(player==mp&&generation==ticket){prepared=true;pausedAt=SystemClock.elapsedRealtime();latch.countDown();}}});
                p.setOnErrorListener((mp,what,extra)->{synchronized(this){if(player==mp&&generation==ticket)clear();}return true;});
                p.setOnCompletionListener(mp->{synchronized(this){if(player==mp&&generation==ticket)clear();}});
                p.prepareAsync();
            }
            boolean done=latch.await(10,TimeUnit.SECONDS);
            synchronized(this){
                if(generation!=ticket||!enabled)return false;
                ready=null;
                if(!done||!prepared){clear();return false;}
                if(!resumePending){state=State.PAUSED;return true;}
                if(voiceToken!=0){state=State.SUSPENDED_FOR_VOICE;return true;}
                return startLocked()==Start.PLAYING;
            }
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            synchronized(this){if(generation==ticket)clear();}
            return false;
        }finally{if(local!=null)release(local);}
    }
    boolean play(Context ctx,RadioCatalog.Station s,boolean deferStartForVoice,long token){
        long ticket;
        synchronized(this){
            if(!enabled||(deferStartForVoice&&(token==0||voiceToken!=token)))return false;
            ticket=reserve(ctx,s);
        }
        // Validate and prepare before switching playback; failed lookup does not start audio.
        CastMedia.stopForRadio(ctx);
        return prepare(ticket);
    }
    void resumeAfterVoice(long token){
        long refresh=-1;
        synchronized(this){
            if(token==0||voiceToken!=token)return;
            voiceToken=0;
            if(!enabled||state!=State.SUSPENDED_FOR_VOICE||!resumePending)return;
            if(expired())refresh=reserve(context,station);
            else{
                Context c=context;RadioCatalog.Station s=station;
                if(startLocked()==Start.FAILED&&enabled)refresh=reserve(c,s);
            }
        }
        if(refresh>=0)prepare(refresh);
    }
    synchronized JSONObject status()throws Exception{
        if(state==State.IDLE)return DeviceTools.outcome("unknown","Radio non attiva");
        String current=state==State.SUSPENDED_FOR_VOICE?"PAUSED":state==State.PREPARING?"BUFFERING":state.name();
        return DeviceTools.outcome("verified","Stato radio interno").put("source","friday_radio")
                .put("station_name",station.name).put("player_state",current).put("radio_state",state.name()).put("stream_type","LIVE")
                .put("can_pause",true).put("can_seek",false).put("can_next",false).put("can_previous",false);
    }
    JSONObject control(String action,long token)throws Exception{
        synchronized(this){
            if(!enabled||state==State.IDLE||token==0||token!=voiceToken)return DeviceTools.outcome("rejected","Radio non attiva");
            switch(action){
                case "stop":clear();return DeviceTools.outcome("verified","Radio fermata").put("source","friday_radio");
                case "pause":
                    if(state==State.PLAYING&&!pauseNative())return DeviceTools.outcome("unknown","Pausa non verificata");
                    resumePending=resumeOnFocus=false;abandon();
                    if(state!=State.PREPARING)state=State.PAUSED;
                    return DeviceTools.outcome("verified","Radio in pausa").put("source","friday_radio");
                case "resume":
                    resumePending=true;resumeOnFocus=false;
                    if(state==State.PREPARING)return DeviceTools.outcome("unknown","Radio ancora in preparazione");
                    if(state!=State.PLAYING){state=State.SUSPENDED_FOR_VOICE;return DeviceTools.outcome("verified","Radio riprenderà dopo la risposta").put("source","friday_radio");}
                    return DeviceTools.outcome("verified","Radio in riproduzione").put("source","friday_radio");
                default:return DeviceTools.outcome("rejected","Comando non supportato sulla radio in diretta");
            }
        }
    }
}

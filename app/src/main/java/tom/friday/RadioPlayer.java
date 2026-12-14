package tom.friday;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.provider.Settings;
import android.view.SurfaceHolder;
import android.net.Uri;
import org.json.JSONObject;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One owned local media player; callbacks and voice leases are generation-scoped. */
final class RadioPlayer {
    static final RadioPlayer INSTANCE=new RadioPlayer();
    enum State{IDLE,PREPARING,PLAYING,PAUSED,SUSPENDED_FOR_VOICE}
    private static final long STALE_MS=15000;
    private static final AudioAttributes ATTRS=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private State state=State.IDLE;
    private static final class Media {
        final RadioCatalog.Station radio;
        final String url,title,subtitle,source;
        Media(RadioCatalog.Station s){radio=s;url=s.url;title=s.name;subtitle="";source="friday_radio";}
        Media(String url,String title,String subtitle,String source){
            radio=null;this.url=url;this.title=title;this.subtitle=subtitle;this.source=source;
        }
    }
    static final class Snapshot {
        final State state;final String source,title,subtitle;
        final boolean isLive,hasVideo;final int videoWidth,videoHeight;
        final long positionMs,durationMs,generation;
        Snapshot(State state,String source,String title,String subtitle,boolean isLive,
                 int width,int height,long position,long duration,long generation){
            this.state=state;this.source=source;this.title=title;this.subtitle=subtitle;this.isLive=isLive;
            videoWidth=width;videoHeight=height;hasVideo=width>0&&height>0;
            positionMs=position;durationMs=duration;this.generation=generation;
        }
    }
    private Context context;private Media media;
    private final Object prepareLock=new Object();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Runnable listener,mediaEventListener;
    private SurfaceHolder surface;
    private int videoWidth,videoHeight;
    private long uiDismissedGeneration=-1,uiOpenedGeneration=-1;
    private boolean mainVisible,playerVisible;
    private final Runnable changed=()->{
        Runnable callback,events;
        synchronized(this){callback=listener;events=mediaEventListener;}
        if(callback!=null)callback.run();
        if(events!=null)events.run();
    };
    synchronized void mainVisible(boolean visible){mainVisible=visible;}
    synchronized void playerVisible(boolean visible){playerVisible=visible;}
    synchronized void setListener(Runnable callback){listener=callback;if(callback!=null)changed();}
    synchronized void removeListener(Runnable callback){if(listener==callback)listener=null;}
    synchronized void setMediaEventListener(Runnable callback){mediaEventListener=callback;if(callback!=null)changed();}
    synchronized void removeMediaEventListener(Runnable callback){if(mediaEventListener==callback)mediaEventListener=null;}
    private void changed(){if(listener!=null||mediaEventListener!=null){ui.removeCallbacks(changed);ui.post(changed);}}
    synchronized void dismissUi(){uiDismissedGeneration=generation;}
    private boolean mayOpenUi(Context c){
        try{return mainVisible||Settings.canDrawOverlays(c);}catch(RuntimeException e){return mainVisible;}
    }
    private void openUi(){
        if(context==null||generation==uiDismissedGeneration||generation==uiOpenedGeneration||playerVisible)return;
        Context c=context;long ticket=generation;
        if(!mayOpenUi(c))return;
        uiOpenedGeneration=ticket;
        ui.post(()->{
            synchronized(this){
                if(ticket!=generation||state!=State.PLAYING||uiDismissedGeneration==ticket||playerVisible)return;
                if(!mayOpenUi(c)){uiOpenedGeneration=-1;return;}
            }
            try{c.startActivity(new Intent(c,PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
            catch(RuntimeException ignored){}
        });
    }
    synchronized void attachSurface(SurfaceHolder holder){
        surface=holder;display();
    }
    synchronized void detachSurface(SurfaceHolder holder){
        if(surface==holder){surface=null;display();}
    }
    private void display(){
        if(player!=null)try{
            player.setDisplay(surface!=null&&surface.getSurface()!=null&&surface.getSurface().isValid()?surface:null);
        }catch(RuntimeException ignored){}
    }
    synchronized Snapshot snapshot(){
        long duration=0,position=0;
        if(player!=null&&prepared){
            try{duration=Math.max(0,player.getDuration());position=Math.max(0,player.getCurrentPosition());}
            catch(RuntimeException ignored){}
        }
        boolean live=media!=null&&(media.radio!=null||prepared&&duration==0);
        return new Snapshot(state,media==null?"":media.source,media==null?"":media.title,media==null?"":media.subtitle,
                live,videoWidth,videoHeight,position,duration,generation);
    }
    synchronized boolean hasVideo(){return videoWidth>0&&videoHeight>0;}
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
        MediaPlayer p=player;player=null;abandon();media=null;context=null;videoWidth=videoHeight=0;
        if(p!=null)release(p);
        changed();
    }
    private static void release(MediaPlayer p){try{p.reset();}catch(RuntimeException ignored){}try{p.release();}catch(RuntimeException ignored){}}
    private long reserve(Context c,Media m){
        clear();context=c.getApplicationContext();media=m;state=State.PREPARING;resumePending=true;
        changed();return generation;
    }
    private long refreshLive(){
        boolean dismissed=uiDismissedGeneration==generation,opened=uiOpenedGeneration==generation;
        long ticket=reserve(context,media);
        if(dismissed)uiDismissedGeneration=ticket;
        if(opened)uiOpenedGeneration=ticket;
        return ticket;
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
        changed();return voiceToken;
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
            player.setVolume(1,1);player.start();state=State.PLAYING;resumePending=resumeOnFocus=false;changed();openUi();return Start.PLAYING;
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
                    else if(expired())refresh=refreshLive();
                    else startLocked();
                }else if(state==State.PLAYING)try{player.setVolume(1,1);}catch(RuntimeException e){clear();}
            }
            changed();
        }
        if(refresh>=0){final long ticket=refresh;new Thread(()->prepare(ticket),"friday-radio-refresh").start();}
    }
    private boolean expired(){return media!=null&&media.radio!=null&&SystemClock.elapsedRealtime()-pausedAt>STALE_MS;}
    private boolean prepare(long ticket){return prepare(ticket,()->true);}
    private boolean prepare(long ticket,BooleanSupplier allowed){
        synchronized(prepareLock){return prepareOne(ticket,allowed);}
    }
    // Must hold the state lock; cancellation can never clear a newer generation.
    private boolean prepareAllowed(long ticket,BooleanSupplier allowed){
        if(!enabled||generation!=ticket)return false;
        if(!allowed.getAsBoolean()||Thread.currentThread().isInterrupted()){clear();return false;}
        return true;
    }
    private boolean prepareOne(long ticket,BooleanSupplier allowed){
        Media s;Context c;
        synchronized(this){if(!prepareAllowed(ticket,allowed))return false;s=media;c=context;}
        MediaPlayer local=null;
        try{
            String url=s.radio!=null?RadioCatalog.playbackUrl(s.radio):LanMediaUrl.resolve(s.url);
            synchronized(this){if(!prepareAllowed(ticket,allowed))return false;}
            local=new MediaPlayer();local.setAudioAttributes(ATTRS);
            local.setDataSource(c,Uri.parse(url),Collections.singletonMap("android-allow-cross-domain-redirect","0"));
            final MediaPlayer p=local;final CountDownLatch latch=new CountDownLatch(1);
            synchronized(this){
                if(!prepareAllowed(ticket,allowed))return false;
                player=p;local=null;ready=latch;display();
                p.setOnVideoSizeChangedListener((mp,w,h)->{synchronized(this){
                    if(player==mp&&generation==ticket){videoWidth=Math.max(0,w);videoHeight=Math.max(0,h);changed();}
                }});
                p.setOnPreparedListener(mp->{synchronized(this){if(player==mp&&generation==ticket){
                    prepared=true;pausedAt=SystemClock.elapsedRealtime();
                    videoWidth=Math.max(0,mp.getVideoWidth());videoHeight=Math.max(0,mp.getVideoHeight());
                    latch.countDown();changed();
                }}});
                p.setOnErrorListener((mp,what,extra)->{synchronized(this){if(player==mp&&generation==ticket)clear();}return true;});
                p.setOnCompletionListener(mp->{synchronized(this){if(player==mp&&generation==ticket)clear();}});
                p.prepareAsync();
            }
            boolean done=latch.await(10,TimeUnit.SECONDS);
            synchronized(this){
                if(!prepareAllowed(ticket,allowed))return false;
                ready=null;
                if(!done||!prepared){clear();return false;}
                if(!resumePending){state=State.PAUSED;changed();return true;}
                if(voiceToken!=0){state=State.SUSPENDED_FOR_VOICE;changed();return true;}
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
            ticket=reserve(ctx,new Media(s));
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
            if(expired())refresh=refreshLive();
            else{
                Context c=context;Media s=media;
                boolean dismissed=uiDismissedGeneration==generation,opened=uiOpenedGeneration==generation;
                if(startLocked()==Start.FAILED&&enabled&&s!=null&&s.radio!=null){
                    refresh=reserve(c,s);
                    if(dismissed)uiDismissedGeneration=refresh;
                    if(opened)uiOpenedGeneration=refresh;
                }
            }
        }
        if(refresh>=0)prepare(refresh);
    }
    boolean playExternal(Context ctx,String url,String title,String subtitle,String source){
        return playExternal(ctx,url,title,subtitle,source,()->true);
    }
    boolean playExternal(Context ctx,String url,String title,String subtitle,String source,BooleanSupplier allowed){
        if(!allowed.getAsBoolean()||(!"dlna".equals(source)&&!"lan_web".equals(source)))return false;
        try{LanMediaUrl.checked(url,java.net.InetAddress::getAllByName);}catch(Exception e){return false;}
        long ticket;
        synchronized(this){
            if(!enabled||!allowed.getAsBoolean()||Thread.currentThread().isInterrupted())return false;
            String name=DlnaProtocol.text(title,256);
            ticket=reserve(ctx,new Media(url,name.isEmpty()?"Contenuto multimediale":name,DlnaProtocol.text(subtitle,256),source));
        }
        CastMedia.stopForRadio(ctx);
        return prepare(ticket,allowed);
    }
    synchronized boolean pauseExternal(){
        if(state==State.IDLE)return false;
        if(state==State.PLAYING&&!pauseNative())return false;
        resumePending=resumeOnFocus=false;abandon();
        if(state!=State.PREPARING)state=State.PAUSED;
        changed();return true;
    }
    boolean resumeExternal(){
        long refresh=-1;
        synchronized(this){
            if(!enabled||state==State.IDLE)return false;
            resumePending=true;resumeOnFocus=false;
            if(state==State.PREPARING||state==State.PLAYING)return true;
            if(voiceToken!=0){state=State.SUSPENDED_FOR_VOICE;changed();return true;}
            if(expired())refresh=refreshLive();
            else return startLocked()==Start.PLAYING;
        }
        final long ticket=refresh;new Thread(()->prepare(ticket),"friday-radio-refresh").start();
        return true;
    }
    synchronized boolean stopExternal(){clear();return true;}
    synchronized boolean seekMs(long ms){
        Snapshot s=snapshot();
        if(!prepared||s.isLive||s.durationMs<=0||ms<0||ms>s.durationMs)return false;
        try{player.seekTo(ms,MediaPlayer.SEEK_CLOSEST);changed();return true;}
        catch(RuntimeException e){return false;}
    }
    synchronized JSONObject status()throws Exception{
        Snapshot s=snapshot();
        if(s.state==State.IDLE)return DeviceTools.outcome("unknown","Player non attivo");
        String current=s.state==State.SUSPENDED_FOR_VOICE?"PAUSED":s.state==State.PREPARING?"BUFFERING":s.state.name();
        JSONObject out=DeviceTools.outcome("verified","Stato media interno").put("source",s.source)
                .put("title",s.title).put("subtitle",s.subtitle).put("player_state",current).put("radio_state",s.state.name())
                .put("stream_type",s.isLive?"LIVE":"BUFFERED").put("has_video",s.hasVideo)
                .put("position_sec",s.positionMs/1000.0).put("duration_sec",s.durationMs/1000.0)
                .put("can_pause",true).put("can_seek",!s.isLive&&s.durationMs>0).put("can_next",false).put("can_previous",false);
        if("friday_radio".equals(s.source))out.put("station_name",s.title);
        return out;
    }
    synchronized JSONObject control(Context ctx,JSONObject args,long token,boolean voice)throws Exception{
        String action=CastMedia.action(args);
        if(!enabled||state==State.IDLE||(voice&&(token==0||token!=voiceToken)))return DeviceTools.outcome("rejected","Player non attivo");
        String source=media.source;
        boolean ok,clock=false;
        switch(action){
            case "close":ok=stopExternal();clock=YouTubeLauncher.openGoogleClock(ctx);break;
            case "stop":ok=stopExternal();break;
            case "pause":ok=pauseExternal();break;
            case "resume":ok=resumeExternal();break;
            case "fast_forward":case "rewind":{
                Snapshot s=snapshot();
                if(s.isLive||s.durationMs<=0)return DeviceTools.outcome("rejected","Comando non supportato sulla radio in diretta o senza durata");
                long target=Math.max(0,Math.min(s.durationMs,s.positionMs+("fast_forward".equals(action)?15000:-15000)));
                ok=seekMs(target);break;
            }
            case "seek":
                if(snapshot().isLive)return DeviceTools.outcome("rejected","Comando non supportato sulla radio in diretta");
                double position=CastMedia.position(args,action);
                ok=position<=Long.MAX_VALUE/1000.0&&seekMs(Math.round(position*1000));break;
            default:return DeviceTools.outcome("rejected","Comando non supportato");
        }
        JSONObject out=DeviceTools.outcome(ok?"verified":"rejected",ok?("resume".equals(action)&&voice?"Ripresa richiesta dopo la risposta":"Comando media accettato"):"Comando non supportato nello stato corrente")
                .put("source",source);
        if("close".equals(action))out.put("clock_requested",clock);
        return out;
    }
}

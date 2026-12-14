package tom.friday;

import android.content.Context;
import android.os.Parcel;
import android.os.SystemClock;
import org.json.JSONObject;
import org.json.JSONException;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;

/** On-demand Cast client. Only the normal exported service; never installs callbacks. */
final class CastMedia {
    private static final class ParcelReader implements CastParcel.Reader {
        final Parcel p;
        ParcelReader(Parcel p){this.p=p;}
        public int readInt(){return p.readInt();}
        public long readLong(){return p.readLong();}
        public float readFloat(){return p.readFloat();}
        public double readDouble(){return p.readDouble();}
        public byte readByte(){return p.readByte();}
        public String readString(){return p.readString();}
        public int position(){return p.dataPosition();}
        public int size(){return p.dataSize();}
        public void setPosition(int position){p.setDataPosition(position);}
    }
    private static Map<String,Object> read(NativeBinding b,int code)throws Exception{
        Parcel p=b.invoke(NativeBinding.CAST,code,null);
        try{
            if(p.dataAvail()<4||p.dataAvail()>65548)throw new IllegalArgumentException("Cast reply bounds");
            return p.readInt()!=0?CastParcel.readBundle(new ParcelReader(p)):Collections.emptyMap();
        }finally{p.recycle();}
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> nested(Map<String,Object> parent,String key){
        Object v=parent.get(key);
        return v instanceof Map?(Map<String,Object>)v:Collections.emptyMap();
    }
    private static String boundedText(Object v){
        if(!(v instanceof String))return null;
        String s=(String)v;
        if(s.isEmpty())return null;
        StringBuilder out=new StringBuilder(Math.min(s.length(),256));
        for(int i=0;i<s.length()&&out.length()<256;){
            int cp=s.codePointAt(i);i+=Character.charCount(cp);
            if(out.length()+Character.charCount(cp)>256)break;
            out.appendCodePoint(Character.isISOControl(cp)?' ':cp);
        }
        return out.toString();
    }
    private static Object nullable(Object value){return value==null?JSONObject.NULL:value;}
    private static Boolean boolValue(Object value){
        if(value instanceof Boolean)return (Boolean)value;
        if(value instanceof Number){
            double n=((Number)value).doubleValue();
            if(n==0||n==1)return n==1;
        }
        return null;
    }
    private static Double nonnegative(Object value){
        if(!(value instanceof Number))return null;
        double n=((Number)value).doubleValue();return Double.isFinite(n)&&n>=0?n:null;
    }
    static final class Status {
        final String castState,appId,appName,playerState,idleReason,streamType,title,subtitle,artist,album;
        final Boolean idleScreen,localPlayback;
        final Double currentTime,duration;
        final long commands;
        Status(Map<String,Object> cast,Map<String,Object> media){
            Map<String,Object> info=nested(media,"MEDIA_INFO"),metadata=nested(info,"METADATA");
            castState=CastParcel.castState(cast.get("CAST_STATE"));
            appId=boundedText(cast.get("APP_ID"));appName=boundedText(cast.get("DISPLAY_NAME"));
            idleScreen=boolValue(cast.get("IDLE_SCREEN"));localPlayback=boolValue(cast.get("LOCAL_PLAYBACK"));
            playerState=CastParcel.playerState(media.get("PLAYER_STATE"));
            idleReason=CastParcel.idleReason(media.get("IDLE_REASON"));
            currentTime=nonnegative(media.get("CURRENT_TIME"));
            Double d=nonnegative(info.get("DURATION"));
            duration=d!=null?d:nonnegative(media.get("DURATION"));
            streamType=CastParcel.streamType(info.containsKey("STREAM_TYPE")?info.get("STREAM_TYPE"):media.get("STREAM_TYPE"));
            Object bits=media.get("SUPPORTED_MEDIA_COMMANDS");
            commands=bits instanceof Number?Math.max(0,((Number)bits).longValue()):0;
            title=boundedText(metadata.get("TITLE"));subtitle=boundedText(metadata.get("SUBTITLE"));
            artist=boundedText(metadata.get("ARTIST"));album=boundedText(metadata.get("ALBUM_NAME"));
        }
        boolean active(){
            boolean playing=!("IDLE".equals(playerState)||"UNKNOWN".equals(playerState));
            if(Boolean.TRUE.equals(idleScreen)&&!playing)return false;
            return playing||Boolean.FALSE.equals(idleScreen)||appId!=null;
        }
        boolean supports(int bit){return commands==0||(commands&bit)!=0;}
        JSONObject json(int session,String version)throws JSONException{
            return DeviceTools.outcome("verified","Stato Cast letto").put("cast_state",castState)
                .put("app_id",nullable(appId)).put("app_name",nullable(appName)).put("idle_screen",nullable(idleScreen))
                .put("local_playback",nullable(localPlayback)).put("media_session_id",session).put("cast_version",nullable(boundedText(version)))
                .put("player_state",playerState).put("idle_reason",idleReason).put("current_time_sec",nullable(currentTime))
                .put("duration_sec",nullable(duration)).put("stream_type",streamType)
                .put("supported_commands_raw",commands)
                .put("can_pause",(commands&CastParcel.PAUSE)!=0).put("can_seek",(commands&CastParcel.SEEK)!=0)
                .put("can_next",(commands&CastParcel.NEXT)!=0).put("can_previous",(commands&CastParcel.PREVIOUS)!=0)
                .put("title",nullable(title)).put("subtitle",nullable(subtitle)).put("artist",nullable(artist)).put("album",nullable(album));
        }
    }
    private static Status status(NativeBinding b)throws Exception{return new Status(read(b,6),read(b,7));}
    static boolean suspendForVoice(Context ctx,java.util.function.Consumer<String> log){
        try(NativeBinding b=NativeBinding.cast(ctx)){
            Status s=status(b);
            boolean ok=false;
            try{
                if(!Thread.currentThread().isInterrupted()&&("PLAYING".equals(s.playerState)||"BUFFERING".equals(s.playerState))&&s.supports(CastParcel.PAUSE))
                    ok=b.bool(NativeBinding.CAST,9);
                return ok;
            }finally{
                if(s.active()&&log!=null)try{log.accept("state="+s.playerState+" cmds="+s.commands+" paused="+ok);}catch(RuntimeException ignored){}
            }
        }catch(Exception ignored){return false;}
    }
    static void resumeAfterVoice(Context ctx){
        try(NativeBinding b=NativeBinding.cast(ctx)){
            if("PAUSED".equals(status(b).playerState))b.bool(NativeBinding.CAST,10);
        }catch(Exception ignored){}
    }
    static void stopForRadio(Context ctx){
        try(NativeBinding b=NativeBinding.cast(ctx)){
            if(status(b).active())b.call(NativeBinding.CAST,11,null);
        }catch(Exception ignored){}
    }
    static JSONObject get(Context ctx)throws Exception{
        try(NativeBinding b=NativeBinding.cast(ctx)){
            Status s=status(b);
            return s.json(b.integer(NativeBinding.CAST,15),b.string(NativeBinding.CAST,16));
        }
    }
    static String action(JSONObject a){
        Object v=a.opt("action");
        if(!(v instanceof String))throw new IllegalArgumentException("action");
        switch((String)v){
            case "pause":case "resume":case "stop":case "next":case "previous":case "seek":case "fast_forward":case "rewind":case "close":return (String)v;
            default:throw new IllegalArgumentException("action");
        }
    }
    static double position(JSONObject a,String action){
        if(!"seek".equals(action))return 0;
        Double n=nonnegative(a.opt("position_seconds"));
        if(n==null)throw new IllegalArgumentException("position_seconds");
        return n;
    }
    private static boolean observed(String action,double position,Status before,Status after){
        switch(action){
            case "pause":return !"PAUSED".equals(before.playerState)&&"PAUSED".equals(after.playerState);
            case "resume":return !"PLAYING".equals(before.playerState)&&"PLAYING".equals(after.playerState);
            case "stop":return before.active()&&!after.active();
            case "next":case "previous":
                return !Objects.equals(before.title,after.title)&&after.title!=null||
                       !Objects.equals(before.artist,after.artist)&&after.artist!=null||
                       !Objects.equals(before.album,after.album)&&after.album!=null;
            case "seek":return before.currentTime!=null&&after.currentTime!=null&&
                    Math.abs(after.currentTime-before.currentTime)>0.25&&Math.abs(after.currentTime-position)<=2;
            default:return false;
        }
    }
    static double relativePosition(double current,Double duration,String action){
        double target=Math.max(0,current+("fast_forward".equals(action)?15:-15));
        return duration!=null&&duration>0?Math.min(duration,target):target;
    }
    static JSONObject control(Context ctx,JSONObject args)throws Exception{
        JSONObject result=controlIfActive(ctx,args);
        return result==null?DeviceTools.outcome("rejected","Nessuna riproduzione o app Cast attiva"):result;
    }
    // null means no active Cast target was found before any mutation.
    static JSONObject controlIfActive(Context ctx,JSONObject args)throws Exception{
        String requested=action(args);
        double absolute=position(args,requested);
        NativeBinding connection;
        try{connection=NativeBinding.cast(ctx);}
        catch(Exception e){if(Thread.currentThread().isInterrupted()||e instanceof InterruptedException)throw e;return null;}
        try(NativeBinding b=connection){
            Status before;
            try{before=status(b);}catch(Exception e){if(Thread.currentThread().isInterrupted()||e instanceof InterruptedException)throw e;return null;}
            if(!before.active())return null;
            boolean relative="fast_forward".equals(requested)||"rewind".equals(requested);
            if(relative&&(before.currentTime==null||!before.supports(CastParcel.SEEK)))
                return DeviceTools.outcome("rejected","Posizione o seek Cast non disponibile");
            String action=relative?"seek":"close".equals(requested)?"stop":requested;
            final double position=relative?relativePosition(before.currentTime,before.duration,requested):absolute;
            if("seek".equals(action)&&before.duration!=null&&before.duration>0&&position>before.duration)
                return DeviceTools.outcome("rejected","Posizione oltre la durata");
            int bit="seek".equals(action)?CastParcel.SEEK:"next".equals(action)?CastParcel.NEXT:
                    "previous".equals(action)?CastParcel.PREVIOUS:0;
            if(bit!=0&&!before.supports(bit))return DeviceTools.outcome("rejected","Comando non supportato dall'app corrente");
            boolean accepted;
            switch(action){
                case "pause":accepted=b.bool(NativeBinding.CAST,9);break;
                case "resume":accepted=b.bool(NativeBinding.CAST,10);break;
                case "stop":b.call(NativeBinding.CAST,11,null);accepted=true;break;
                case "next":accepted=b.bool(NativeBinding.CAST,12);break;
                case "previous":accepted=b.bool(NativeBinding.CAST,13);break;
                case "seek":accepted=b.bool(NativeBinding.CAST,14,p->p.writeDouble(position));break;
                default:throw new IllegalArgumentException("action");
            }
            boolean clock="close".equals(requested)&&YouTubeLauncher.openGoogleClock(ctx);
            SystemClock.sleep(250);
            Status after=status(b);
            boolean changed=observed(action,position,before,after);
            JSONObject out=DeviceTools.outcome(accepted||changed?"verified":"unknown",
                    changed?"Cambiamento media osservato":accepted?"Comando media accettato; effetto non confermato nello snapshot":"Comando media non verificato; non ripetere")
                    .put("action",requested).put("accepted",accepted).put("player_state_before",before.playerState)
                    .put("player_state_after",after.playerState).put("app_name_after",nullable(after.appName));
            if("close".equals(requested))out.put("clock_requested",clock);
            return out;
        }
    }
}

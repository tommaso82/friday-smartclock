package tom.friday;
import android.content.Context;
import android.content.SharedPreferences;

final class FridayPrefs {
    static SharedPreferences get(Context c){return c.getSharedPreferences("friday_prefs",Context.MODE_PRIVATE);}
    static String key(Context c){return get(c).getString("key","");}
    static String model(Context c){return get(c).getString("model",GeminiProtocol.DEFAULT_MODEL);}
    static String wakeEngine(Context c){
        try{return WakeOptions.engine(get(c).getString("wake_engine",WakeOptions.ENGINE_OWW));}
        catch(ClassCastException e){return WakeOptions.ENGINE_OWW;}
    }
    static String microWake(Context c){
        try{return WakeOptions.model(WakeOptions.ENGINE_MICRO,get(c).getString("wake","friday"));}
        catch(ClassCastException e){return "friday";}
    }
    static String owwWake(Context c){
        try{return WakeOptions.model(WakeOptions.ENGINE_OWW,get(c).getString("oww_wake",microWake(c)));}
        catch(ClassCastException e){return "friday";}
    }
    static String wake(Context c){return wake(c,wakeEngine(c));}
    static String wake(Context c,String engine){return WakeOptions.ENGINE_MICRO.equals(engine)?microWake(c):owwWake(c);}
    static int owwCutoff(Context c,String model){
        try{return WakeOptions.cutoff(get(c).getInt("oww_cutoff_"+WakeOptions.owwId(WakeOptions.owwIndex(model)),0));}
        catch(ClassCastException e){return 0;}
    }
    static int owwPatience(Context c){
        try{return WakeOptions.owwPatience(get(c).getInt("oww_patience",2));}
        catch(ClassCastException e){return 2;}
    }
    static String voice(Context c){String v=get(c).getString("voice",GeminiProtocol.DEFAULT_VOICE);return GeminiProtocol.validVoice(v)?v:GeminiProtocol.DEFAULT_VOICE;}
    static java.io.File personaFile(Context c){
        java.io.File dir=c.getExternalFilesDir(null);
        return dir==null?null:new java.io.File(dir,"persona.txt");
    }
    static String personaFilePath(Context c){
        java.io.File f=personaFile(c);
        return f==null?"Android/data/tom.friday/files/persona.txt":f.getAbsolutePath();
    }
    static String readPersonaFile(Context c){
        java.io.File f=personaFile(c);
        if(f==null||!f.isFile())return "";
        try(java.io.FileInputStream in=new java.io.FileInputStream(f)){
            byte[] buf=new byte[8192];int total=0,n;
            while(total<buf.length&&(n=in.read(buf,total,buf.length-total))>0)total+=n;
            return GeminiProtocol.sanitizePersona(new String(buf,0,total,java.nio.charset.StandardCharsets.UTF_8));
        }catch(Exception ignored){return "";}
    }
    static String savedPersona(Context c){
        try{return GeminiProtocol.sanitizePersona(get(c).getString("custom_persona",""));}
        catch(ClassCastException e){return "";}
    }
    static String effectivePersona(Context c){
        String file=readPersonaFile(c);
        if(!file.isEmpty())return file;
        String ui=savedPersona(c);
        return ui.isEmpty()?GeminiProtocol.defaultPersona(wake(c)):ui;
    }
    static String personaSource(Context c){
        if(!readPersonaFile(c).isEmpty())return "file";
        return savedPersona(c).isEmpty()?"default":"ui";
    }
    static int wakeSource(Context c){return AudioSourceOptions.sanitize(get(c).getInt("wake_source",7));}
    static int liveSource(Context c){return AudioSourceOptions.sanitize(get(c).getInt("live_source",AudioSourceOptions.DEFAULT));}
    static int wakeProfile(Context c){return WakeCaptureOptions.profile(get(c).getInt("wake_profile",WakeCaptureOptions.NATIVE));}
    static int wakeChannel(Context c){return WakeCaptureOptions.channel(get(c).getInt("wake_channel",WakeCaptureOptions.MIX));}
    static boolean wakeDiagnostics(Context c){return get(c).getBoolean("wake_diagnostics",false);}
    static int wakeCutoff(Context c,String model){return WakeOptions.cutoff(get(c).getInt("cutoff_"+WakeOptions.id(WakeOptions.index(model)),0));}
    static int wakeEffect(Context c,String effect){return WakeOptions.effect(get(c).getInt("wake_effect_"+effect,0));}
    static boolean persistentAudio(Context c){return get(c).getBoolean("persistent_audio",true);}
    static boolean rapidWake(Context c){return get(c).getBoolean("wake_rapid",true);}
    static TurnPolicy.UserMode conversationMode(Context c){
        try{return TurnPolicy.UserMode.fromPreference(get(c).getString("conversation_mode","natural"));}
        catch(ClassCastException e){return TurnPolicy.UserMode.NATURAL;}
    }
    private static int followupOverride(Context c,String key,int[] choices){
        try{return TurnPolicy.sanitizeOverride(get(c).getInt(key,-1),choices);}
        catch(ClassCastException e){return -1;}
    }
    static int followupReplySec(Context c){return followupOverride(c,"followup_reply_sec",TurnPolicy.REPLY_CHOICES);}
    static int followupContinueSec(Context c){return followupOverride(c,"followup_continue_sec",TurnPolicy.CONTINUE_CHOICES);}
    static int followupMax(Context c){return followupOverride(c,"followup_max",TurnPolicy.MAX_CHOICES);}
    static boolean listenCue(Context c){return get(c).getBoolean("listen_cue",true);}
    static int listenCueVolume(Context c){return WakeOptions.cueVolume(get(c).getInt("listen_cue_volume",WakeOptions.DEFAULT_CUE_VOLUME));}
    static boolean serviceArmed(Context c){
        try{return get(c).getBoolean("service_armed",false);}catch(ClassCastException e){return false;}
    }
    static void setServiceArmed(Context c,boolean armed){
        // Persist before returning from an explicit stop or start.
        if(serviceArmed(c)!=armed)get(c).edit().putBoolean("service_armed",armed).commit();
    }
    static boolean autostartOnBoot(Context c){
        try{return get(c).getBoolean("autostart_on_boot",false);}catch(ClassCastException e){return false;}
    }
    static boolean returnToClockOnIdle(Context c){
        try{return get(c).getBoolean("return_to_clock_on_idle",false);}catch(ClassCastException e){return false;}
    }
    static boolean lanMediaEnabled(Context c){
        try{return get(c).getBoolean("lan_media_enabled",false);}catch(ClassCastException e){return false;}
    }
    static String lanMediaPin(Context c){
        try{return LanMediaServer.sanitizePin(get(c).getString("lan_media_pin","0582"));}
        catch(ClassCastException e){return "0582";}
    }
    static synchronized String dlnaUdn(Context c){
        SharedPreferences p=get(c);String udn="";
        try{
            udn=p.getString("dlna_udn","");
            if(udn.startsWith("uuid:")&&("uuid:"+java.util.UUID.fromString(udn.substring(5))).equals(udn))return udn;
        }catch(RuntimeException ignored){}
        udn="uuid:"+java.util.UUID.randomUUID();p.edit().putString("dlna_udn",udn).commit();return udn;
    }
    static boolean webSearch(Context c){return get(c).getBoolean("web_search",false);}
    static boolean timed(Context c){return get(c).getBoolean("timed",false);}
    static String wakeLabel(Context c){String engine=wakeEngine(c);return WakeOptions.engineLabel(engine,wake(c,engine));}
}

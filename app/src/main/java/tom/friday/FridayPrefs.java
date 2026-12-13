package tom.friday;
import android.content.Context;
import android.content.SharedPreferences;

final class FridayPrefs {
    static SharedPreferences get(Context c){return c.getSharedPreferences("friday_prefs",Context.MODE_PRIVATE);}
    static String key(Context c){return get(c).getString("key","");}
    static String model(Context c){return get(c).getString("model",GeminiProtocol.DEFAULT_MODEL);}
    static String wake(Context c){return WakeOptions.id(WakeOptions.index(get(c).getString("wake","friday")));}
    static String voice(Context c){String v=get(c).getString("voice",GeminiProtocol.DEFAULT_VOICE);return GeminiProtocol.validVoice(v)?v:GeminiProtocol.DEFAULT_VOICE;}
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
    static boolean listenCue(Context c){return get(c).getBoolean("listen_cue",true);}
    static int listenCueVolume(Context c){return WakeOptions.cueVolume(get(c).getInt("listen_cue_volume",WakeOptions.DEFAULT_CUE_VOLUME));}
    static boolean webSearch(Context c){return get(c).getBoolean("web_search",false);}
    static boolean timed(Context c){return get(c).getBoolean("timed",false);}
    static String wakeLabel(Context c){return WakeOptions.label(wake(c));}
}

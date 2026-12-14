package tom.friday;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.provider.Settings;
import org.json.*;
import java.time.ZonedDateTime;

final class DeviceTools {
    private final Context ctx;private final boolean timed;
    DeviceTools(Context c,boolean t){ctx=c.getApplicationContext();timed=t;}
    static JSONObject prop(String type,String description)throws JSONException{return new JSONObject().put("type",type).put("description",description);}
    static JSONObject function(String name,String desc,JSONObject properties,String... required)throws JSONException{
        JSONObject schema=new JSONObject().put("type","OBJECT").put("properties",properties);
        if(required.length>0){JSONArray r=new JSONArray();for(String s:required)r.put(s);schema.put("required",r);}
        return new JSONObject().put("name",name).put("description",desc).put("parameters",schema);
    }
    static JSONArray declarations(boolean timed)throws JSONException{
        JSONArray a=new JSONArray();
        a.put(function("get_device_status","Leggi ora locale, volumi nativi, mute microfono e luminosità grezza",new JSONObject()));
        a.put(function("set_volume","Imposta volume multimediale o sveglia, ritorna valore verificato",new JSONObject()
          .put("stream",prop("STRING","media oppure alarm").put("enum",new JSONArray().put("media").put("alarm")))
          .put("percent",prop("INTEGER","Percentuale 0-100")),"stream","percent"));
        a.put(function("set_brightness","Imposta luminosità manuale dello schermo, richiede autorizzazione WRITE_SETTINGS",new JSONObject()
                .put("percent",prop("INTEGER","Percentuale 0-100")),"percent"));
        a.put(function("set_auto_brightness","Attiva o disattiva la luminosità automatica, richiede autorizzazione WRITE_SETTINGS",new JSONObject()
                .put("enabled",prop("BOOLEAN","Luminosità automatica attiva")),"enabled"));
        a.put(function("get_media_status","Leggi lo stato del player interno Friday (radio, DLNA, Web LAN) o della riproduzione Cast già attiva",new JSONObject()));
        a.put(function("control_media","Controlla il player interno, Cast o l’app multimediale attiva (anche YouTube/SmartTube)",new JSONObject()
                .put("action",prop("STRING","Azione media").put("enum",new JSONArray().put("pause").put("resume").put("stop").put("next").put("previous").put("seek").put("fast_forward").put("rewind").put("close")))
                .put("position_seconds",prop("NUMBER","Posizione finita non negativa, obbligatoria per seek")),"action"));
        a.put(function("play_radio","Avvia una stazione radio in streaming tramite il player interno di Friday. Indica soltanto il nome della stazione, mai un URL",new JSONObject()
                .put("station",prop("STRING","Nome radio, es. Radio 105, Rai Radio 1, Radio Deejay o jazz")),"station"));
        a.put(function("open_youtube","Apri SmartTube o NewPipe cercando un contenuto su YouTube; usa solo testo, mai URL",new JSONObject()
                .put("query",prop("STRING","Testo della ricerca, massimo 200 caratteri"))
                .put("instant_play",prop("BOOLEAN","true (default) riproduce il primo risultato; false mostra la ricerca")),"query"));
        if(timed){
            a.put(function("list_events","Leggi sveglie e timer originali. I riferimenti sono opachi",new JSONObject()));
            a.put(function("create_alarm","Crea una sveglia singola futura; data ISO opzionale, altrimenti prossima occorrenza locale",new JSONObject().put("hour",prop("INTEGER","0-23")).put("minute",prop("INTEGER","0-59")).put("date",prop("STRING","YYYY-MM-DD, opzionale")),"hour","minute"));
            a.put(function("create_recurring_alarm","Crea sveglia ricorrente nativa; giorni 0 domenica, 1 lunedì, fino a 6 sabato",new JSONObject().put("hour",prop("INTEGER","0-23")).put("minute",prop("INTEGER","0-59")).put("days",prop("ARRAY","Giorni distinti 0-6").put("items",prop("INTEGER","Giorno 0-6"))),"hour","minute","days"));
            a.put(function("edit_alarm","Modifica orario, data o giorni di una sveglia; può convertire singola e ricorrente. Almeno un campo modificabile; date e days incompatibili. Conserva ora o minuto omessi",new JSONObject()
                    .put("ref",prop("STRING","Riferimento esatto da list_events")).put("hour",prop("INTEGER","0-23")).put("minute",prop("INTEGER","0-59"))
                    .put("date",prop("STRING","YYYY-MM-DD, opzionale")).put("days",prop("ARRAY","Da 1 a 7 giorni distinti 0-6").put("items",prop("INTEGER","Giorno 0-6"))),"ref"));
            for(String op:new String[]{"disable_alarm","enable_alarm","delete_alarm"})a.put(function(op,"Agisci sulla singola sveglia indicata esplicitamente dall'utente; cancella solo su richiesta esplicita",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
            for(String op:new String[]{"pause_timer","resume_timer","delete_timer"})a.put(function(op,"Agisci sul timer esistente indicato dall'utente",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
            a.put(function("skip_next_alarm","Salta la prossima occorrenza della sveglia ricorrente attiva indicata",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
            a.put(function("snooze_alarm","Posticipa la sveglia indicata dall'utente quando suona (stato 3)",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
            a.put(function("stop_ringing","Ferma e zittisce immediatamente una sveglia o un timer che sta suonando ora (stato 3), su richiesta esplicita dell'utente (es. ferma, stop, spegni il timer o la sveglia che suona)",new JSONObject()));
            a.put(function("create_timer","Crea un timer nativo singolo; non ripetere se esito incerto",new JSONObject()
                    .put("seconds",prop("INTEGER","Durata in secondi, 1-86400")).put("label",prop("STRING","Etichetta opzionale, massimo 60 caratteri")),"seconds"));
            a.put(function("add_time_to_timer","Aggiungi secondi a un timer in marcia o in pausa; non ripetere se esito incerto",new JSONObject()
                    .put("ref",prop("STRING","Riferimento esatto da list_events")).put("seconds",prop("INTEGER","Secondi da aggiungere, 1-86400")),"ref","seconds"));
            a.put(function("reset_timer","Riavvia il timer indicato dalla durata nativa; non ripetere se esito incerto",new JSONObject()
                    .put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
        }
        return a;
    }
    static JSONObject outcome(String status,String detail){try{return new JSONObject().put("status",status).put("detail",detail);}catch(JSONException impossible){throw new AssertionError(impossible);}}
    static int intArg(JSONObject a,String k,int lo,int hi)throws JSONException{
        Object o=a.opt(k);if(!(o instanceof Number))throw new IllegalArgumentException(k);
        double n=((Number)o).doubleValue();if(!Double.isFinite(n)||n!=Math.rint(n)||n<lo||n>hi)throw new IllegalArgumentException(k);return (int)n;
    }
    static boolean booleanArg(JSONObject a,String k)throws JSONException{
        Object v=a.opt(k);if(!(v instanceof Boolean))throw new IllegalArgumentException(k);return (Boolean)v;
    }
    static int brightnessRaw(int percent){
        if(percent<0||percent>100)throw new IllegalArgumentException("percent");
        return Math.round(percent*255f/100f);
    }
    static String brightnessMode(int mode){return mode==1?"auto":mode==0?"manual":"unknown";}
    static JSONObject controlMedia(Context ctx,JSONObject args,long token,boolean voice)throws Exception{
        String action=CastMedia.action(args);
        CastMedia.position(args,action);
        RadioPlayer player=RadioPlayer.INSTANCE;
        synchronized(player){
            if(player.active())return player.control(ctx,args,token,voice);
        }
        JSONObject cast=CastMedia.controlIfActive(ctx,args);
        return cast!=null?cast.put("source","cast"):MediaKeyControl.control(ctx,args);
    }
    JSONObject execute(String name,JSONObject args,long radioToken){
        JSONObject a=args==null?new JSONObject():args;
        try{
            switch(name){
                case "get_device_status":
                    try(NativeBinding b=NativeBinding.core(ctx)){
                        AudioManager am=(AudioManager)ctx.getSystemService(Context.AUDIO_SERVICE);
                        JSONObject result=outcome("verified","Valori letti dal dispositivo").put("local_time",ZonedDateTime.now().toString())
                                .put("media_volume",b.integer(NativeBinding.CORE,23)).put("alarm_volume",b.integer(NativeBinding.CORE,17))
                                .put("microphone_muted",am.isMicrophoneMute())
                                .put("brightness_raw",Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,-1))
                                .put("brightness_native_raw",b.decimal(NativeBinding.CORE,15))
                                .put("brightness_mode",brightnessMode(Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,-1)))
                                .put("can_write_settings",Settings.System.canWrite(ctx));
                        try{result.put("brightness_native_mode",b.integer(NativeBinding.CORE,14));}
                        catch(Exception ignored){result.put("brightness_native_mode",JSONObject.NULL);}
                        return result;
                    }
                case "set_volume":
                    Object stream=a.opt("stream");if(!"media".equals(stream)&&!"alarm".equals(stream))return outcome("rejected","stream non valido");
                    int n=intArg(a,"percent",0,100);boolean alarm="alarm".equals(stream);
                    try(NativeBinding b=NativeBinding.core(ctx)){
                        b.call(NativeBinding.CORE,alarm?16:22,p->{p.writeInt(n);p.writeInt(alarm?1:0);p.writeInt(alarm?0:1);});
                        SystemClock.sleep(250);int value=b.integer(NativeBinding.CORE,alarm?17:23);
                        return outcome("verified","Valore effettivo letto dopo il comando").put("requested",n).put("actual",value).put("exact",value==n);
                    }
                case "set_brightness":{
                    int percent=intArg(a,"percent",0,100),raw=brightnessRaw(percent);
                    if(!Settings.System.canWrite(ctx))return outcome("rejected","Permesso WRITE_SETTINGS non concesso");
                    boolean modeWritten=Settings.System.putInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    boolean rawWritten=modeWritten&&Settings.System.putInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,raw);
                    SystemClock.sleep(150);
                    int actual=Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,-1);
                    int mode=Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,-1);
                    if(modeWritten&&rawWritten&&actual==raw&&mode==Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        return outcome("verified","Luminosità manuale riletta").put("requested_percent",percent).put("raw",raw).put("actual_raw",actual).put("mode","manual");
                    return outcome("unknown","Luminosità non verificata; non ripetere automaticamente");
                }
                case "set_auto_brightness":{
                    boolean enabled=booleanArg(a,"enabled");
                    if(!Settings.System.canWrite(ctx))return outcome("rejected","Permesso WRITE_SETTINGS non concesso");
                    int desired=enabled?Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC:Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL;
                    boolean written=Settings.System.putInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,desired);
                    SystemClock.sleep(150);
                    if(written&&Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,-1)==desired)
                        return outcome("verified","Modalità luminosità riletta").put("enabled",enabled);
                    return outcome("unknown","Modalità luminosità non verificata; non ripetere automaticamente");
                }
                case "get_media_status":
                    return RadioPlayer.INSTANCE.active()?RadioPlayer.INSTANCE.status():CastMedia.get(ctx).put("source","cast");
                case "control_media":
                    return controlMedia(ctx,a,radioToken,true);
                case "open_youtube":{
                    Object value=a.opt("query");
                    if(!(value instanceof String)||a.has("url"))throw new IllegalArgumentException("query");
                    String query=YouTubeLauncher.sanitizeQuery((String)value);
                    if(query==null)throw new IllegalArgumentException("query");
                    boolean instant=!a.has("instant_play")||booleanArg(a,"instant_play");
                    if(YouTubeLauncher.openSearch(ctx,query,instant))
                        return outcome("verified","Richiesta di apertura YouTube inviata all'app installata").put("mode",instant?"play":"search");
                    return outcome("unavailable","SmartTube o NewPipe non disponibile per questa richiesta, oppure apertura non consentita");
                }
                case "play_radio":{
                    Object value=a.opt("station");if(!(value instanceof String)||a.has("url"))throw new IllegalArgumentException("station");
                    long start=SystemClock.elapsedRealtime();
                    RadioCatalog.Station station=RadioCatalog.find((String)value);
                    if(station==null)return outcome("rejected","Nessuna stazione compatibile e sicura trovata");
                    boolean prepared=RadioPlayer.INSTANCE.play(ctx,station,true,radioToken);
                    android.util.Log.i("Friday","radio_state="+(prepared?"SUSPENDED_FOR_VOICE":"IDLE")+" source="+station.source+" elapsed_ms="+(SystemClock.elapsedRealtime()-start));
                    return prepared?outcome("verified","Radio pronta; la riproduzione inizierà dopo la risposta").put("source","friday_radio").put("station_name",station.name):
                            outcome("unknown","Preparazione radio non verificata; non ripetere automaticamente");
                }
                case "list_events":case "create_alarm":case "create_recurring_alarm":case "edit_alarm":case "enable_alarm":case "disable_alarm":case "delete_alarm":case "pause_timer":case "resume_timer":case "delete_timer":
                case "skip_next_alarm":case "snooze_alarm":case "stop_ringing":case "create_timer":case "add_time_to_timer":case "reset_timer":
                    if(!timed)return outcome("rejected","Bridge sperimentale disattivato");
                    return TimedBridgeClient.execute(ctx,name,a);
                default:return outcome("rejected","Funzione non disponibile");
            }
        }catch(IllegalArgumentException e){return outcome("rejected","Argomenti non validi");}
        catch(Exception e){return outcome("unknown","Operazione non verificata: "+e.getClass().getSimpleName()+". Non ripetere automaticamente.");}
    }
}

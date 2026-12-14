package tom.friday;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import org.json.JSONObject;

/** Best-effort transport controls for the Android-selected media-button session. */
final class MediaKeyControl {
    static int[] keyCodes(String action){
        switch(action){
            case "pause":return new int[]{127};
            case "resume":return new int[]{126};
            case "stop":case "close":return new int[]{86,127};
            case "next":return new int[]{87};
            case "previous":return new int[]{88};
            case "fast_forward":return new int[]{90};
            case "rewind":return new int[]{89};
            default:return new int[0];
        }
    }
    static boolean clockRequested(String action,boolean youtubeOpened,boolean returnToClock){
        return "close".equals(action)||"stop".equals(action)&&(youtubeOpened||returnToClock);
    }
    static JSONObject control(Context ctx,JSONObject args)throws Exception{
        String action=CastMedia.action(args);
        if("seek".equals(action))return DeviceTools.outcome("rejected","Seek a una posizione esatta non supportato su app esterne; usa fast_forward o rewind").put("source","external");
        AudioManager audio=ctx.getSystemService(AudioManager.class);
        if(audio==null)return DeviceTools.outcome("unavailable","Controllo multimediale Android non disponibile").put("source","external");
        try{
            for(int key:keyCodes(action)){
                long down=SystemClock.uptimeMillis();
                audio.dispatchMediaKeyEvent(new KeyEvent(down,down,KeyEvent.ACTION_DOWN,key,0));
                audio.dispatchMediaKeyEvent(new KeyEvent(down,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,key,0));
            }
        }catch(RuntimeException e){
            return DeviceTools.outcome("unknown","Invio comando multimediale non verificato; non ripetere automaticamente").put("source","external");
        }
        boolean clock=clockRequested(action,YouTubeLauncher.handoffSerial()>0,FridayPrefs.returnToClockOnIdle(ctx));
        boolean clockSent=clock&&YouTubeLauncher.openGoogleClock(ctx);
        JSONObject result=DeviceTools.outcome("verified",clockSent?
                "Comandi di arresto inviati e ritorno all'orologio richiesto":
                "Comando multimediale inviato all'app attiva; effetto non confermato")
                .put("source","external").put("action",action).put("dispatched",true);
        if(clock)result.put("clock_requested",clockSent);
        if("pause".equals(action)||"resume".equals(action)||"stop".equals(action)||"close".equals(action)){
            SystemClock.sleep(250);
            try{result.put("music_active_after",audio.isMusicActive());}
            catch(RuntimeException e){result.put("music_active_after",JSONObject.NULL);}
        }
        return result;
    }
    private MediaKeyControl(){}
}

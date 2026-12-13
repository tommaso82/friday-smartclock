package tom.friday;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Opt-in recovery after a normal device boot, never after explicit disarming. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(intent==null||!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))return;
        if(!FridayPrefs.autostartOnBoot(context)||!FridayPrefs.serviceArmed(context)||FridayPrefs.key(context).isEmpty())return;
        try{context.startForegroundService(new Intent(context,FridayVoiceService.class).setAction("start"));}
        catch(RuntimeException ignored){}
    }
}

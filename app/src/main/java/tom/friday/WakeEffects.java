package tom.friday;

import android.content.Context;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.media.audiofx.AutomaticGainControl;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Opt-in control on this AudioRecord session only. AUTO never creates an effect. */
final class WakeEffects implements AutoCloseable {
    private static final String[] NAMES={"aec","ns","agc"};
    private final AudioEffect[] effects=new AudioEffect[3];
    private final boolean[] original=new boolean[3],changed=new boolean[3];
    private final int[] modes=new int[3];
    private final Consumer<String> log;
    WakeEffects(Context context,AudioRecord recorder,Consumer<String> log){
        this.log=log;
        for(int i=0;i<3;i++){
            int mode=FridayPrefs.wakeEffect(context,NAMES[i]);modes[i]=mode;
            if(mode==WakeOptions.AUTO)continue;
            try{
                if(!available(i)){emit(NAMES[i]+" unavailable");continue;}
                AudioEffect effect=create(i,recorder.getAudioSessionId());effects[i]=effect;
                if(effect==null){emit(NAMES[i]+" create_null");continue;}
                original[i]=effect.getEnabled();
                if(!effect.hasControl()){emit(NAMES[i]+" no_control enabled="+original[i]);continue;}
                boolean desired=mode==WakeOptions.ON;
                if(original[i]!=desired){changed[i]=true;int rc=effect.setEnabled(desired);emit(NAMES[i]+" request="+desired+" rc="+rc+" enabled="+effect.getEnabled()+" control="+effect.hasControl());}
                else emit(NAMES[i]+" already="+desired+" control=true");
            }catch(RuntimeException e){emit(NAMES[i]+" error="+e.getClass().getSimpleName());}
        }
    }
    private static boolean available(int i){return i==0?AcousticEchoCanceler.isAvailable():i==1?NoiseSuppressor.isAvailable():AutomaticGainControl.isAvailable();}
    private static AudioEffect create(int i,int id){return i==0?AcousticEchoCanceler.create(id):i==1?NoiseSuppressor.create(id):AutomaticGainControl.create(id);}
    private void emit(String value){if(log!=null)log.accept("effect "+value);}
    String snapshot(AudioRecord recorder){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<3;i++){
            out.append(NAMES[i]).append('=').append(modes[i]==0?"auto":modes[i]==1?"off":"on");
            try{out.append("/available:").append(available(i));if(effects[i]!=null)out.append("/enabled:").append(effects[i].getEnabled()).append("/control:").append(effects[i].hasControl());}
            catch(RuntimeException e){out.append("/unknown");}
            out.append(' ');
        }
        if(Build.VERSION.SDK_INT>=29){
            try{
                AudioRecordingConfiguration config=recorder.getActiveRecordingConfiguration();
                out.append("client_effects=").append(config==null?"unknown":names(config.getClientEffects()));
                out.append(" stream_effects=").append(config==null?"unknown":names(config.getEffects()));
            }catch(RuntimeException e){out.append(" effects=unknown");}
        }
        return out.toString();
    }
    private static String names(List<AudioEffect.Descriptor> list){
        if(list==null)return "unknown";
        ArrayList<String> names=new ArrayList<>();for(AudioEffect.Descriptor d:list)names.add(d.name);
        return names.toString();
    }
    @Override public void close(){
        for(int i=0;i<3;i++){
            AudioEffect effect=effects[i];if(effect==null)continue;
            try{if(changed[i]&&effect.hasControl()){int rc=effect.setEnabled(original[i]);emit(NAMES[i]+" restore_rc="+rc+" enabled="+effect.getEnabled());}}
            catch(RuntimeException e){emit(NAMES[i]+" restore_error="+e.getClass().getSimpleName());}
            finally{try{effect.release();}catch(RuntimeException ignored){}}
        }
    }
}

package tom.friday;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import io.homeassistant.companion.android.microwakeword.MicroWakeWord;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** Owns the microphone only during local wake-word listening. */
final class WakeWordListener {
    private volatile boolean stopped;
    void stop(){stopped=true;}

    boolean listen(Context context,Runnable ready) throws Exception {return listen(context,ready,null);}
    /** Where AudioFlinger actually routed the capture: built-in mic, USB, Bluetooth SCO... (type constants from AudioDeviceInfo). */
    /** Every capture AudioFlinger currently runs (ours included): source, client format, device format. Another client at 48 kHz stereo explains a 6x sample flood on a HAL without per-client resampling. */
    static String activeRecordings(Context context){
        try{
            android.media.AudioManager am=(android.media.AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
            StringBuilder out=new StringBuilder("[");
            for(android.media.AudioRecordingConfiguration c:am.getActiveRecordingConfigurations()){
                android.media.AudioFormat cf=c.getClientFormat(),df=c.getFormat();
                out.append("{src=").append(c.getClientAudioSource()).append(" client=").append(cf==null?"?":cf.getSampleRate()+"/"+cf.getChannelCount()).append(" device=").append(df==null?"?":df.getSampleRate()+"/"+df.getChannelCount()).append(" session=").append(c.getClientAudioSessionId());
                if(android.os.Build.VERSION.SDK_INT>=29)out.append(" silenced=").append(c.isClientSilenced());
                out.append("}");
            }
            return out.append("]").toString();
        }catch(Exception e){return "?";}
    }
    /** Android 10 exposes policy muting independently of PCM amplitude. Never infer it from RMS alone. */
    static String clientSilenced(AudioRecord recorder){
        if(android.os.Build.VERSION.SDK_INT<29)return "unknown";
        try{android.media.AudioRecordingConfiguration c=recorder.getActiveRecordingConfiguration();return c==null?"unknown":Boolean.toString(c.isClientSilenced());}
        catch(Exception e){return "unknown";}
    }
    static String routed(AudioRecord recorder){
        try{android.media.AudioDeviceInfo d=recorder.getRoutedDevice();return d==null?"none":d.getType()+":"+d.getProductName()+":"+java.util.Arrays.toString(d.getSampleRates());}catch(Exception e){return "?";}
    }
    /** diagnostics (optional) receives "wake_level" lines every 15 s: captured RMS and frame count, so silence from a stolen microphone is distinguishable from a model that never fires. */
    boolean listen(Context context,Runnable ready,java.util.function.Consumer<String> diagnostics) throws Exception {
        return listen(context,ready,diagnostics,"nabu");
    }
    boolean listen(Context context,Runnable ready,java.util.function.Consumer<String> diagnostics,String selected) throws Exception {
        return listen(context,ready,diagnostics,selected,null);
    }
    boolean listen(Context context,Runnable ready,java.util.function.Consumer<String> diagnostics,String selected,java.util.function.Consumer<Boolean> policy) throws Exception {
        return listenInternal(context,ready,diagnostics,selected,policy,AudioSourceOptions.DEFAULT,null,WakeCaptureOptions.LEGACY,null);
    }
    boolean listen(Context context,Runnable ready,java.util.function.Consumer<String> diagnostics,String selected,java.util.function.Consumer<Boolean> policy,int source) throws Exception {
        return listen(context, ready, diagnostics, selected, policy, source, null);
    }
    boolean listen(Context context, Runnable ready, java.util.function.Consumer<String> diagnostics,
            String selected, java.util.function.Consumer<Boolean> policy, int source, WakeTrial trial) throws Exception {
        return listenInternal(context,ready,diagnostics,selected,policy,source,trial,FridayPrefs.wakeProfile(context),null);
    }
    boolean listenPersistent(Context context,Runnable ready,java.util.function.Consumer<String> diagnostics,
            String selected,java.util.function.Consumer<Boolean> policy,int source,ConversationController conversation) throws Exception {
        return listenInternal(context,ready,diagnostics,selected,policy,source,null,WakeCaptureOptions.NATIVE,conversation);
    }
    private boolean listenInternal(Context context,Runnable ready,java.util.function.Consumer<String> diagnostics,
            String selected,java.util.function.Consumer<Boolean> policy,int source,WakeTrial trial,int profile,
            ConversationController conversation) throws Exception {
        int captureSource=AudioSourceOptions.sanitize(source);
        String asset=WakeOptions.asset(selected);
        int window=WakeOptions.window(selected);
        AudioRecord recorder=null;
        long engine=0;
        WakeEffects effects=null;
        final float cutoff=WakeOptions.threshold(selected,FridayPrefs.wakeCutoff(context,selected));
        final boolean continuous=trial==null&&diagnostics!=null&&FridayPrefs.wakeDiagnostics(context);
        // Keep a strong reference: the native engine retains the model pointer.
        ByteBuffer model=null;
        try {
            if(stopped)return false;
            System.loadLibrary("microwakeword");
            try(InputStream in=context.getAssets().open(asset);
                ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] bytes=new byte[8192];int n;
                while((n=in.read(bytes))!=-1)out.write(bytes,0,n);
                byte[] data=out.toByteArray();if(asset.endsWith(".b64"))data=android.util.Base64.decode(data,android.util.Base64.DEFAULT);
                model=ByteBuffer.allocateDirect(data.length);model.put(data);model.rewind();
            }
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Microphone permission required");
            if(profile!=WakeCaptureOptions.LEGACY)
                return new RealtimeWakeCapture(context,()->stopped,ready,diagnostics,policy,trial,captureSource,profile,
                    FridayPrefs.wakeChannel(context),model,cutoff,window,conversation).listen(selected);
            if(diagnostics!=null)diagnostics.accept("capture_profile legacy; diagnostic reference only");
            engine=MicroWakeWord.nativeCreate(model,16000,10,cutoff,window);
            if(engine==0)throw new IllegalStateException("Wake-word engine unavailable");
            if(stopped)return false;
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("Microphone format unavailable");
            // VOICE_RECOGNITION: the hotword/STT path without the AEC/NS chain of VOICE_COMMUNICATION, which on this clock started
            // delivering ~6x real-time sample streams (diagnosed 2026-09-15); the wake model needs raw 16 kHz audio anyway.
            recorder=new AudioRecord(captureSource,16000,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*4,8192));
            if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Microphone unavailable");
            effects=new WakeEffects(context,recorder,diagnostics);
            recorder.startRecording();
            if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Microphone not recording");
            if(diagnostics!=null)diagnostics.accept("capture_started requested_source="+captureSource+" source="+recorder.getAudioSource()+" session="+recorder.getAudioSessionId()+" routed="+routed(recorder));
            if(diagnostics!=null)diagnostics.accept("wake_config model="+selected+" threshold="+cutoff+" effective_threshold="+((int)(cutoff*255f)/255f)+" "+effects.snapshot(recorder));
            ready.run();
            if (trial != null) trial.start(SystemClock.elapsedRealtime());
            // Since 2026-09-15 this HAL delivers ~6x the requested rate regardless of format; the decimator measures the true
            // rate and downsamples back to 16 kHz (artifacts/wakeword-microphone-20260915.md). ponytail: remove with the HAL fix.
            AdaptiveDecimator decimator=new AdaptiveDecimator(16000,1500);
            short[] raw=new short[1280];short[] frame=new short[160];int offset=0;
            double energy=0;long frames=0,peak=0,lastReport=SystemClock.elapsedRealtime();int lastFactor=1;
            android.media.AudioManager audio=(android.media.AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
            WakeMonitor monitor=continuous?new WakeMonitor(SystemClock.elapsedRealtime(),diagnostics):null;
            long nextMuteCheck=0;String lastSilenced="unknown";
            while(!stopped){
                long checkAt=SystemClock.elapsedRealtime();
                if (trial != null && trial.advance(checkAt)) return false;
                if(monitor!=null&&monitor.due(checkAt))monitor.report(checkAt,false,"source="+captureSource+" session="+recorder.getAudioSessionId()+" decim="+decimator.factor()+" rate="+Math.round(decimator.measuredRate())+" queued="+decimator.available()+" "+effects.snapshot(recorder));
                if(checkAt>=nextMuteCheck){
                    nextMuteCheck=checkAt+500;if(audio.isMicrophoneMute())return false;
                    String silenced=clientSilenced(recorder);
                    if(!silenced.equals(lastSilenced)){
                        if(diagnostics!=null)diagnostics.accept("capture_policy source="+recorder.getAudioSource()+" silenced="+silenced+" session="+recorder.getAudioSessionId());
                        if(policy!=null&&!"unknown".equals(silenced))policy.accept("true".equals(silenced));
                        lastSilenced=silenced;
                    }
                }
                int n=recorder.read(raw,0,raw.length,AudioRecord.READ_NON_BLOCKING);
                if(n<0)throw new IllegalStateException("Microphone read failed: "+n);
                if(n>0)decimator.push(raw,n,SystemClock.elapsedRealtime());
                // Legacy is for comparison only; never let its historical unbounded queue grow indefinitely.
                if(decimator.available()>32000)throw new IllegalStateException("Legacy backlog exceeded 2 s");
                if(decimator.factor()!=lastFactor){ // the HAL changed its mind mid-session: visible in the log, no restart needed
                    if(diagnostics!=null)diagnostics.accept("factor_changed "+lastFactor+"->"+decimator.factor()+" measured_rate="+Math.round(decimator.measuredRate()));
                    lastFactor=decimator.factor();
                }
                int m;
                while(offset<frame.length&&(m=decimator.poll(frame,offset,frame.length-offset))>0)offset+=m;
                if(offset==frame.length){
                    for(short sample:frame){energy+=(double)sample*sample;if(Math.abs(sample)>peak)peak=Math.abs(sample);}
                    frames++;
                    boolean detected = MicroWakeWord.nativeProcessAudio(engine, frame);
                    if(detected&&(decimator.available()>3200||audio.isMicrophoneMute()||"true".equals(clientSilenced(recorder))))detected=false;
                    if(monitor!=null){
                        monitor.frame(frame,MicroWakeWord.nativeLastWindowMean(engine),MicroWakeWord.nativeLastIgnoreWindows(engine),lastSilenced);
                        if(detected)monitor.report(SystemClock.elapsedRealtime(),true,"source="+captureSource+" session="+recorder.getAudioSessionId()+" decim="+decimator.factor()+" rate="+Math.round(decimator.measuredRate())+" queued="+decimator.available());
                    }
                    if (trial != null) {
                        trial.frame(frame, MicroWakeWord.nativeLastWindowMean(engine), detected, lastSilenced, decimator.factor());
                    } else if (detected) {
                        return !stopped;
                    }
                    offset=0;
                    long now=SystemClock.elapsedRealtime();
                    if(diagnostics!=null&&now-lastReport>=15_000){
                        diagnostics.accept("rms="+Math.round(Math.sqrt(energy/Math.max(1,frames*160L)))+" peak="+peak+" frames="+frames+" source="+recorder.getAudioSource()+" rate="+recorder.getSampleRate()+" channels="+recorder.getChannelCount()+" session="+recorder.getAudioSessionId()+" elapsed_ms="+(now-lastReport)+" device="+routed(recorder)+" silenced="+clientSilenced(recorder)+" active="+activeRecordings(context)+" decim="+decimator.factor()+" measured_rate="+Math.round(decimator.measuredRate())+" calibrated="+decimator.calibrated());
                        energy=0;frames=0;peak=0;lastReport=now;
                    }
                }
                if(offset<frame.length)SystemClock.sleep(5);
            }
            return false;
        } finally {
            if(effects!=null)effects.close();
            if(recorder!=null){try{recorder.stop();}catch(Exception ignored){}recorder.release();}
            if(engine!=0)MicroWakeWord.nativeDestroy(engine);
            // Reachability through teardown for the JNI-backed direct buffer.
            if(model!=null)model.clear();
        }
    }
}

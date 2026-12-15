package tom.friday;

import android.content.Context;
import io.homeassistant.companion.android.microwakeword.MicroWakeWord;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** Worker-owned JNI model and decision gate; preserves the 0.7.5 policy. */
final class MicroWakeWordAdapter implements WakeEngine {
    private ByteBuffer model;
    private long handle;
    private final boolean rapid;
    private final RapidWakeGate gate;
    private final String summary;
    private float score=-1f;
    private int ignore=-1;
    private boolean ran;
    MicroWakeWordAdapter(Context context,String selected,float cutoff,int window,boolean rapid)throws Exception{
        this.rapid=rapid;gate=new RapidWakeGate(window,cutoff);
        summary="engine=microwakeword threshold="+cutoff+" effective_threshold="+((int)(cutoff*255f)/255f)+" rapid="+rapid+" window="+window;
        System.loadLibrary("microwakeword");
        String asset=WakeOptions.asset(selected);
        try(InputStream in=context.getAssets().open(asset);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] bytes=new byte[8192];int n;
            while((n=in.read(bytes))!=-1)out.write(bytes,0,n);
            byte[] data=out.toByteArray();if(asset.endsWith(".b64"))data=android.util.Base64.decode(data,android.util.Base64.DEFAULT);
            model=ByteBuffer.allocateDirect(data.length);model.put(data);model.rewind();
        }
        try{
            handle=MicroWakeWord.nativeCreate(model,16000,10,cutoff,window);
            if(handle==0)throw new IllegalStateException("Wake engine unavailable");
            if(rapid)MicroWakeWord.nativeEnableRawStream(handle);
        }catch(RuntimeException|LinkageError e){close();throw e;}
    }
    public boolean process(short[] frame160,boolean rateValid){
        boolean hit=MicroWakeWord.nativeProcessAudio(handle,frame160);ran=true;
        if(rapid){
            int raw=MicroWakeWord.nativeLastRaw(handle);
            hit=gate.step(raw,rateValid);score=raw<0?-1f:gate.lastScore();ignore=gate.ready()?0:-1;
        }else{
            score=MicroWakeWord.nativeLastWindowMean(handle);ignore=MicroWakeWord.nativeLastIgnoreWindows(handle);
        }
        return hit; // non-rapid rejection remains in the capture policy, as before
    }
    public float lastScore(){return score;}
    public int lastIgnoreWindows(){return ignore;}
    public boolean resetInPlace(){
        if(handle==0||!MicroWakeWord.nativeResetChecked(handle))return false;
        gate.reset();score=-1f;ignore=-1;ran=false;return true;
    }
    public String engineName(){return "microwakeword";}
    public String configSummary(){return summary;}
    public boolean ranInferenceOnLastFrame(){return ran;} // preserve legacy per-process timing
    public void close(){
        try{if(handle!=0){long old=handle;handle=0;MicroWakeWord.nativeDestroy(old);}}
        finally{if(model!=null){model.clear();model=null;}}
    }
}

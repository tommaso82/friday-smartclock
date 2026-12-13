package tom.friday;
import java.util.Locale;
import java.util.function.Consumer;

/** Opt-in numeric diagnostics; no PCM saved. */
final class WakeMonitor {
    private final Consumer<String> log;
    private long start;
    private int frames,inferences,blocked,unknown,peak,blockFrames,blockRms,remaining=-1,readyInferences,scoreRemaining=-1;
    private double energy;
    private float maxScore=-1;
    WakeMonitor(long now,Consumer<String> log){start=now;this.log=log;}
    synchronized void frame(short[] frame,float score,int ignore,String silenced){
        frames++;
        if("true".equals(silenced))blocked++;else if("unknown".equals(silenced))unknown++;
        if(score>=0){
            inferences++;remaining=WakeOptions.remaining(ignore);if(remaining==0)readyInferences++;
            if(score>maxScore){maxScore=score;scoreRemaining=remaining;}
        }
        for(short s:frame){energy+=(double)s*s;peak=Math.max(peak,Math.abs((int)s));}
        if(++blockFrames==10){blockRms=Math.max(blockRms,rms());blockFrames=0;energy=0;}
    }
    private int rms(){return blockFrames==0?0:(int)Math.round(Math.sqrt(energy/(160.0*blockFrames)));}
    synchronized boolean due(long now){return now-start>=1000;}
    void report(long now,boolean hit,String details){
        final long elapsed;final int f,inf,b,u,p,br,pr,rem,ready,sr;final float max;
        synchronized(this){
            elapsed=now-start;f=frames;inf=inferences;b=blocked;u=unknown;p=peak;br=blockRms;pr=rms();
            rem=remaining;ready=readyInferences;sr=scoreRemaining;max=maxScore;
            start=now;frames=inferences=blocked=unknown=peak=blockFrames=blockRms=readyInferences=0;
            energy=0;maxScore=-1;scoreRemaining=-1;
        }
        log.accept("monitor elapsed_ms="+elapsed+" frames="+f+" inferences="+inf+
            " max_mean="+(max<0?"n/d":String.format(Locale.ROOT,"%.4f",max))+
            " max_rms100="+br+" partial_rms="+pr+" peak="+p+
            " rearm_remaining="+rem+" rearm_at_max="+sr+" ready_inferences="+ready+
            " silenced_frames="+b+" unknown_policy_frames="+u+" detected="+hit+" "+details);
    }
}

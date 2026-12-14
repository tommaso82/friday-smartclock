package tom.friday;

/** Short, bounded PCM chime; single read-only cache, no assets. */
final class ListenCue {
    static final int RATE=24000,DURATION_MS=140;
    private static int cachedVolume=-1;
    private static short[] cached;
    /** Returned samples are read-only; AudioTrack.write does not mutate them. */
    static synchronized short[] pcm(int volume){
        if(volume<0||volume>100)throw new IllegalArgumentException("volume");
        if(cached!=null&&cachedVolume==volume)return cached;
        short[] out=new short[RATE*DURATION_MS/1000];
        double gain=.85*volume/100.0;
        note(out,0,55,587.33,gain);
        note(out,RATE*55/1000,85,880.0,gain);
        cached=out;cachedVolume=volume;
        return out;
    }
    private static void note(short[] out,int offset,int ms,double hz,double gain){
        int count=RATE*ms/1000,fade=RATE*8/1000;
        for(int i=0;i<count;i++){
            double edge=Math.min(1.0,Math.min(i,count-1-i)/(double)fade);
            double envelope=.5-.5*Math.cos(Math.PI*edge);
            out[offset+i]=(short)Math.round(32767*gain*envelope*Math.sin(2*Math.PI*hz*i/RATE));
        }
    }
}

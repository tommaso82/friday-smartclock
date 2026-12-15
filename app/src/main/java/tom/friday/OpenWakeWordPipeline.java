package tom.friday;

import java.util.Arrays;

/** Fixed 80 ms streaming geometry; no allocations in process/reset. */
final class OpenWakeWordPipeline {
    static final int FRAME=160,STRIDE=1280,OVERLAP=480,PCM=1760,MEL=256,MEL_RING=76*32,EMB=96;
    interface Backend {
        void runMel(float[] pcm1760,float[] melOut256);
        void runEmbedding(float[] mel76x32,float[] embOut96);
        float runClassifier(float[] embNx96);
    }
    private final Backend backend;
    private final int embeddingFrames,patience;
    private final float cutoff;
    private final float[] pcm=new float[PCM],mel=new float[MEL],melRing=new float[MEL_RING],emb=new float[EMB],embRing;
    private int sampleCount,warmupRemaining,consecutiveHits;
    private boolean ran,chunkRateValid;
    private float lastScore;
    OpenWakeWordPipeline(Backend backend,int embeddingFrames,float cutoff,int patience){
        if(backend==null||embeddingFrames<1||embeddingFrames>64||!(cutoff>=0.1f&&cutoff<=0.99f)||patience<1||patience>3)
            throw new IllegalArgumentException("OWW configuration");
        this.backend=backend;this.embeddingFrames=embeddingFrames;this.cutoff=cutoff;this.patience=patience;
        embRing=new float[embeddingFrames*EMB];reset();
    }
    boolean process(short[] frame160,boolean rateValid){
        if(frame160.length!=FRAME)throw new IllegalArgumentException("OWW frame");
        ran=false;
        if(!rateValid){chunkRateValid=false;consecutiveHits=0;}
        for(int i=0;i<FRAME;i++)pcm[OVERLAP+sampleCount+i]=frame160[i];
        sampleCount+=FRAME;if(sampleCount<STRIDE)return false;
        sampleCount=0;ran=true;
        backend.runMel(pcm,mel);
        System.arraycopy(pcm,STRIDE,pcm,0,OVERLAP);
        System.arraycopy(melRing,MEL,melRing,0,MEL_RING-MEL);
        for(int i=0;i<MEL;i++)melRing[MEL_RING-MEL+i]=mel[i]/10.0f+2.0f;
        backend.runEmbedding(melRing,emb);
        System.arraycopy(embRing,EMB,embRing,0,embRing.length-EMB);
        System.arraycopy(emb,0,embRing,embRing.length-EMB,EMB);
        boolean valid=chunkRateValid;chunkRateValid=true;
        if(warmupRemaining>0){warmupRemaining--;lastScore=-1f;return false;}
        float score=backend.runClassifier(embRing);
        if(!Float.isFinite(score)||score<0f||score>1f)throw new IllegalStateException("OWW score out of range");
        lastScore=score;
        consecutiveHits=valid&&score>=cutoff?consecutiveHits+1:0;
        if(consecutiveHits>=patience){consecutiveHits=0;return true;}
        return false;
    }
    float lastScore(){return lastScore;}
    int lastIgnoreWindows(){return -warmupRemaining;}
    boolean ranInferenceOnLastFrame(){return ran;}
    void reset(){
        Arrays.fill(pcm,0f);Arrays.fill(mel,0f);Arrays.fill(melRing,1f);
        Arrays.fill(emb,0f);Arrays.fill(embRing,0f);
        sampleCount=consecutiveHits=0;warmupRemaining=embeddingFrames;lastScore=-1f;
        ran=false;chunkRateValid=true;
    }
}

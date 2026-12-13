package tom.friday;
import java.util.Arrays;

/** Worker-owned decision gate. Inference history is reset on epoch loss by caller.
 * Require a full score window, fresh validated rate and a low-score release
 * following a previous hit. Cooldown is in processed PCM time, not wall time.
 */
final class RapidWakeGate {
    static final int COOLDOWN_FRAMES=60, RELEASE_SCORES=3;
    private final int[] ring;
    private final int cutoff;
    private int pos,sum,count,frames,lastHit,release;
    private float lastScore=-1;
    RapidWakeGate(int window,float threshold){ring=new int[window];cutoff=(int)(threshold*255f);reset();}
    void reset(){Arrays.fill(ring,0);pos=sum=count=frames=release=0;lastHit=-1;lastScore=-1;}
    boolean ready(){return count>=ring.length;}
    float lastScore(){return lastScore;}
    boolean step(int raw,boolean validRate){
        frames++;
        if(raw<0)return false;
        if(raw>255)throw new IllegalArgumentException("Invalid raw wake score");
        sum+=raw-ring[pos];ring[pos]=raw;pos=(pos+1)%ring.length;count=Math.min(count+1,ring.length);
        lastScore=sum/(255f*ring.length);
        if(lastHit>=0&&release<RELEASE_SCORES)release=raw<cutoff?release+1:0;
        if(!validRate||!ready()||sum<=cutoff*ring.length)return false;
        if(lastHit>=0&&(frames-lastHit<COOLDOWN_FRAMES||release<RELEASE_SCORES))return false;
        lastHit=frames;release=0;Arrays.fill(ring,0);pos=sum=count=0;
        return true;
    }
}

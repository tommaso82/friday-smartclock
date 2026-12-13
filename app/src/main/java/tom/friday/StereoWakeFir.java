package tom.friday;
import java.util.Arrays;

/** 48k stereo -> 16k mono. Streaming, DC-normalized 257-tap Blackman sinc,
 * 7500Hz cutoff, 128 input frame delay. Compute only retained outputs.
 * Mirrored history avoids modulo in convolution; no per-block allocations. */
final class StereoWakeFir {
    static final int TAPS=257, DELAY=128;
    private static final float[] COEFF=coefficients();
    private final float[] history=new float[TAPS*2];
    private final int channel;
    private int pos, phase;
    StereoWakeFir(int channel){this.channel=WakeCaptureOptions.channel(channel);}
    static float[] coefficients(){
        float[] h=new float[TAPS];double sum=0;
        double fc=7500.0/48000.0;
        for(int i=0;i<TAPS;i++){
            int m=i-DELAY;
            double sinc=m==0?2*fc:Math.sin(2*Math.PI*fc*m)/(Math.PI*m);
            double window=.42-.5*Math.cos(2*Math.PI*i/(TAPS-1))+.08*Math.cos(4*Math.PI*i/(TAPS-1));
            h[i]=(float)(sinc*window);sum+=h[i];
        }
        for(int i=0;i<TAPS;i++)h[i]/=(float)sum;
        return h;
    }
    int firstOutputOffset(){return 2-phase;}
    void reset(){Arrays.fill(history,0);pos=phase=0;}
    int process(short[] input,int samples,short[] output){
        if(samples<0||samples>input.length||(samples&1)!=0||output.length<(phase+samples/2)/3)
            throw new IllegalArgumentException("Invalid stereo block");
        int n=0;
        for(int i=0;i<samples;i+=2){
            float v=channel==WakeCaptureOptions.LEFT?input[i]:
                channel==WakeCaptureOptions.RIGHT?input[i+1]:((int)input[i]+(int)input[i+1])*.5f;
            history[pos]=history[pos+TAPS]=v;
            if(++pos==TAPS)pos=0;
            if(++phase!=3)continue;
            phase=0;
            float acc=0;
            for(int j=0;j<TAPS;j++)acc+=history[pos+j]*COEFF[j];
            output[n++]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,Math.round(acc)));
        }
        return n;
    }
}

package tom.friday;
import java.util.Arrays;

/** 48k stereo -> 16k mono. Streaming, DC-normalized 181-tap symmetric Kaiser sinc (beta 5.8),
 * 7500Hz cutoff, 90 input frame delay. Compute only retained outputs.
 * Mirrored history avoids modulo in convolution; no per-block allocations. */
final class StereoWakeFir {
    static final int TAPS=181, DELAY=90;
    private static final int LAST=TAPS-1;
    private static final float[] COEFF=coefficients();
    private final float[] history=new float[TAPS*2];
    private final int channel;
    private int pos, phase;
    StereoWakeFir(int channel){this.channel=WakeCaptureOptions.channel(channel);}
    private static double besselI0(double x){
        double sum=1,term=1,y=x*x/4;
        for(int k=1;k<=20;k++){term*=y/(k*(double)k);sum+=term;if(term<sum*1e-16)break;}
        return sum;
    }
    static float[] coefficients(){
        float[] h=new float[TAPS];double sum=0;
        double fc=7500.0/48000.0,beta=5.8,denominator=besselI0(beta);
        for(int i=0;i<TAPS;i++){
            int m=i-DELAY;
            double sinc=m==0?2*fc:Math.sin(2*Math.PI*fc*m)/(Math.PI*m);
            double ratio=m/(double)DELAY;
            double window=besselI0(beta*Math.sqrt(Math.max(0,1-ratio*ratio)))/denominator;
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
        final float[] h=history,c=COEFF;
        for(int i=0;i<samples;i+=2){
            float v=channel==WakeCaptureOptions.LEFT?input[i]:
                channel==WakeCaptureOptions.RIGHT?input[i+1]:((int)input[i]+(int)input[i+1])*.5f;
            h[pos]=h[pos+TAPS]=v;
            if(++pos==TAPS)pos=0;
            if(++phase!=3)continue;
            phase=0;
            final int p=pos;
            float acc=h[p+DELAY]*c[DELAY];
            for(int j=0;j<DELAY;j++)acc+=(h[p+j]+h[p+LAST-j])*c[j];
            output[n++]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,Math.round(acc)));
        }
        return n;
    }
}

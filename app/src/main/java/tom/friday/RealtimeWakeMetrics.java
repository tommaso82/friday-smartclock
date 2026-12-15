package tom.friday;
import java.util.Locale;
import java.util.Arrays;

/** Numeric samples from inference worker, formatted by the control worker. */
final class RealtimeWakeMetrics {
    private final int[] waitHistogram=new int[251],pcmHistogram=new int[251];
    private long inputFrames,cpuNs,inferenceNs,maxInferenceNs,frames;
    private long l2,r2,lr,lSum,rSum,clipped;
    private int anchored,estimated;
    synchronized void block(WakeBlockQueue.Block b,int channels,long now){
        int count=b.samples/channels;inputFrames+=count;
        bin(waitHistogram,now-b.enqueuedNs);
        if(b.anchored){anchored++;bin(pcmHistogram,now-b.firstNs);}else estimated++;
        if(channels==2)for(int i=0;i<b.samples;i+=2){
            int l=b.pcm[i],r=b.pcm[i+1];l2+=(long)l*l;r2+=(long)r*r;lr+=(long)l*r;lSum+=l;rSum+=r;
            if(l==32767||l==-32768||r==32767||r==-32768)clipped++;
        }
    }
    synchronized void inference(long ns){frames++;inferenceNs+=ns;maxInferenceNs=Math.max(maxInferenceNs,ns);}
    synchronized void cpu(long ns){if(ns>0)cpuNs+=ns;}
    private static void bin(int[] hist,long ns){hist[(int)Math.max(0,Math.min(250,ns/1_000_000L))]++;}
    private static int percentile(int[] hist,double q){
        int count=0;for(int n:hist)count+=n;if(count==0)return -1;
        int target=(int)Math.ceil(count*q),sum=0;for(int i=0;i<hist.length;i++){sum+=hist[i];if(sum>=target)return i;}return 250;
    }
    private static String ms(int n){return n<0?"n/d":n==250?">=250":Integer.toString(n);}
    String report(int channels){
        long n,el,er,cross,sl,sr,clip,cpu,total,max,f;int a,e,wp50,wp95,wp99,wmax,pp95;
        synchronized(this){
            n=inputFrames;el=l2;er=r2;cross=lr;sl=lSum;sr=rSum;clip=clipped;cpu=cpuNs;total=inferenceNs;max=maxInferenceNs;f=frames;
            a=anchored;e=estimated;wp50=percentile(waitHistogram,.5);wp95=percentile(waitHistogram,.95);
            wp99=percentile(waitHistogram,.99);wmax=percentile(waitHistogram,1);pp95=percentile(pcmHistogram,.95);
            inputFrames=l2=r2=lr=lSum=rSum=clipped=cpuNs=inferenceNs=maxInferenceNs=frames=0;
            anchored=estimated=0;Arrays.fill(waitHistogram,0);Arrays.fill(pcmHistogram,0);
        }
        String stereo="";
        if(channels==2&&n>0){
            double vl=el-(double)sl*sl/n,vr=er-(double)sr*sr/n,cov=cross-(double)sl*sr/n;
            double corr=vl>0&&vr>0?Math.max(-1,Math.min(1,cov/Math.sqrt(vl*vr))):Double.NaN;
            stereo=" rms_l="+Math.round(Math.sqrt((double)el/n))+" rms_r="+Math.round(Math.sqrt((double)er/n))+
                " rms_mix="+Math.round(Math.sqrt(Math.max(0,((double)el+er+2.0*cross)/(4*n))))+
                " corr="+(Double.isNaN(corr)?"n/d":String.format(Locale.ROOT,"%.3f",corr))+" clipped_frames="+clip;
        }
        return "wait_p50_ms="+ms(wp50)+" wait_p95_ms="+ms(wp95)+" wait_p99_ms="+ms(wp99)+" wait_max_ms="+ms(wmax)+
            " pcm_age_p95_ms="+ms(pp95)+" anchored_blocks="+a+" estimated_blocks="+e+
            " input_frames="+n+" worker_cpu_ms="+cpu/1_000_000L+" process_avg_us="+(f==0?0:total/f/1000L)+
            " process_max_us="+max/1000L+" inference_count="+f+" infer_ms="+(f==0?0:total/(f*1_000_000.0))+
            " infer_max_ms="+max/1_000_000.0+stereo;
    }
}

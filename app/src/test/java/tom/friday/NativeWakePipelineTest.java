package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class NativeWakePipelineTest {
    @Test public void profileAndBlockGeometry(){
        assertEquals(WakeCaptureOptions.NATIVE,WakeCaptureOptions.profile(-1));
        assertEquals(3840,WakeCaptureOptions.rate(WakeCaptureOptions.NATIVE)/50*WakeCaptureOptions.channels(WakeCaptureOptions.NATIVE)*2);
        assertEquals(640,WakeCaptureOptions.rate(WakeCaptureOptions.MONO)/50*WakeCaptureOptions.channels(WakeCaptureOptions.MONO)*2);
        assertEquals(WakeCaptureOptions.MIX,WakeCaptureOptions.channel(99));
    }
    @Test public void filterResponse(){
        float[] h=StereoWakeFir.coefficients();double dc=0;for(float x:h)dc+=x;
        assertEquals(1,dc,1e-5);
        for(int hz=0;hz<=7000;hz+=25)assertTrue("passband "+hz,amplitude(h,hz)>.99);
        for(int hz=8000;hz<=24000;hz+=25)assertTrue("stopband "+hz,amplitude(h,hz)<.001);
    }
    @Test public void kaiserGeometryAndSymmetricConvolution(){
        float[] h=StereoWakeFir.coefficients();
        assertEquals(181,h.length);assertEquals(90,StereoWakeFir.DELAY);
        for(int i=0;i<h.length;i++)assertEquals(h[i],h[h.length-1-i],0f);
        short[] raw=new short[1920],out=new short[320];
        for(int i=0;i<raw.length;i++)raw[i]=(short)(Math.sin(i*.17)*17000);
        assertEquals(320,new StereoWakeFir(WakeCaptureOptions.MIX).process(raw,raw.length,out));
        for(int i=0;i<out.length;i++){
            int at=3*i+2;double expected=0;
            for(int j=0;j<h.length;j++){
                int k=at-(h.length-1-j);
                if(k>=0)expected+=h[j]*((raw[2*k]+raw[2*k+1])*.5);
            }
            assertEquals(Math.round(expected),out[i],1);
        }
    }
    private static double amplitude(float[] h,int hz){
        double re=0,im=0;
        for(int i=0;i<h.length;i++){double a=2*Math.PI*hz*i/48000;re+=h[i]*Math.cos(a);im+=h[i]*Math.sin(a);}
        return Math.hypot(re,im);
    }
    @Test public void channelsAndReset(){
        short[] raw=new short[1920],out=new short[320];
        for(int i=0;i<raw.length;i+=2){raw[i]=12000;raw[i+1]=-8000;}
        for(int c=0;c<3;c++){
            StereoWakeFir f=new StereoWakeFir(c);assertEquals(320,f.process(raw,raw.length,out));
            assertEquals(c==0?12000:c==1?-8000:2000,out[319],2);
            f.reset();short[] zero=new short[1920];assertEquals(320,f.process(zero,zero.length,out));
            for(short x:out)assertEquals(0,x);
        }
    }
    @Test public void chunkContinuity(){
        short[] raw=new short[1920];for(int i=0;i<raw.length;i++)raw[i]=(short)(Math.sin(i*.17)*17000);
        StereoWakeFir a=new StereoWakeFir(2),b=new StereoWakeFir(2);
        short[] expected=new short[320],actual=new short[320];
        assertEquals(320,a.process(raw,raw.length,expected));int out=0;
        for(int start=0;start<raw.length;){
            int end=Math.min(raw.length,start+118);short[] chunk=Arrays.copyOfRange(raw,start,end),temp=new short[40];
            int n=b.process(chunk,chunk.length,temp);System.arraycopy(temp,0,actual,out,n);out+=n;start=end;
        }
        assertEquals(320,out);assertArrayEquals(expected,actual);
    }
    @Test public void queueDropsOldEpochAndRejectsLateProducer() throws Exception {
        WakeBlockQueue q=new WakeBlockQueue(2,4);short[] data={1,2,3,4};
        long e=q.epoch();assertTrue(q.offer(data,4,0,0,false,1,e));
        assertTrue(q.offer(data,4,2,0,false,2,e));
        assertTrue(q.offer(data,4,4,0,false,3,e));
        assertEquals(2,q.droppedBlocks());assertEquals(8,q.droppedSamples());assertEquals(1,q.overflows());assertFalse(q.current(e));
        WakeBlockQueue.Block b=new WakeBlockQueue.Block(4);
        assertTrue(q.poll(b,1));assertEquals(4,b.firstFrame);assertTrue(q.current(b.epoch));
        q.policy(true,true);assertFalse(q.current(b.epoch));
        assertFalse(q.offer(data,4,6,0,false,4,b.epoch));
        q.policy(false,true);assertTrue(q.offer(data,4,8,0,false,5,q.epoch()));
        q.close();assertFalse(q.poll(b,1));assertFalse(q.current(q.epoch()));
    }
    @Test public void staleAndPolicyEpoch() throws Exception {
        WakeBlockQueue q=new WakeBlockQueue(5,2);short[] data={1,2};long e=q.epoch();
        assertTrue(q.offer(data,2,0,0,false,1,e));assertTrue(q.offer(data,2,1,0,false,2,e));
        WakeBlockQueue.Block b=new WakeBlockQueue.Block(2);assertTrue(q.poll(b,1));q.discard(b);
        assertEquals(1,q.staleBlocks());assertEquals(2,q.droppedBlocks());assertFalse(q.current(e));
        assertFalse(q.offer(data,2,2,0,false,3,e));assertEquals(0,q.size());
        assertTrue(q.offer(data,2,3,0,false,4,q.epoch()));q.invalidate();assertEquals(0,q.size());
    }
    @Test public void clockInterpolationAndStaleAnchor(){
        WakeCaptureClock c=new WakeCaptureClock(48000);
        assertFalse(c.anchored(0,1_000_000_000L));
        assertTrue(c.update(48000,1_000_000_000L,1_020_000_000L));
        assertEquals(980_000_000L,c.time(47040));
        assertTrue(c.anchored(48000,1_020_000_000L));
        assertFalse(c.update(48000,1_001_000_000L,1_020_000_000L));
        assertTrue(c.update(60000,1_252_000_000L,1_260_000_000L));assertEquals(2_000_000L,c.driftNs());
        assertFalse(c.anchored(60000,4_000_000_000L));
        assertEquals(1_000_000_000L,c.estimate(1_020_000_000L,960));
    }
}

package tom.friday;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class FrameBusTest {
    private static short[] pcm(int x){short[] p=new short[160];Arrays.fill(p,(short)x);return p;}
    @Test public void onlyPostActivationAndIndependentCopies() throws Exception{
        FrameBus b=new FrameBus(4);long n=System.nanoTime();
        assertFalse(b.offer(pcm(1),5,n,n,false));
        long t=b.open(5,n);
        assertFalse(b.offer(pcm(1),5,n-1,n,false));
        short[] p=pcm(2);assertTrue(b.offer(p,5,n,n,false));p[0]=99;
        FrameBus.Frame f=new FrameBus.Frame();assertTrue(b.poll(t,f,0));
        assertEquals(2,f.pcm[0]);assertEquals(5,f.epoch);
        assertFalse(b.poll(t,f,0));
    }
    @Test public void cueKeepsApprovedHistoryButRejectsCueAndPlayback() throws Exception{
        FrameBus b=new FrameBus(4);long n=System.nanoTime(),t=b.open(7,n);
        assertTrue(b.offer(pcm(1),7,n,n,false));b.pause(t);
        assertFalse(b.offer(pcm(2),7,n+1,n,false));
        b.resume(t,n+3);assertFalse(b.offer(pcm(3),7,n+2,n,false));
        assertTrue(b.offer(pcm(4),7,n+3,n,false));
        FrameBus.Frame f=new FrameBus.Frame();assertTrue(b.poll(t,f,0));assertEquals(1,f.pcm[0]);
        assertTrue(b.poll(t,f,0));assertEquals(4,f.pcm[0]);
        b.endTurn(t);assertFalse(b.offer(pcm(5),7,n+4,n,false));
        b.resume(t,n+5);assertTrue(b.offer(pcm(6),7,n+5,n,false));
    }
    @Test public void overflowAndEpochFailClosed() throws Exception{
        FrameBus b=new FrameBus(1);long n=System.nanoTime(),t=b.open(1,n);
        assertTrue(b.offer(pcm(1),1,n,n,false));assertFalse(b.offer(pcm(2),1,n,n,false));
        assertFalse(b.valid(t));assertEquals("live_overflow",b.reason());
        long next=b.open(2,n);assertFalse(b.valid(t));assertTrue(b.valid(next));
        assertFalse(b.offer(pcm(1),1,n,n,false));assertFalse(b.valid(next));
        assertEquals("capture_epoch",b.reason());
    }
    @Test public void staleAndMuteNeverReplay() throws Exception{
        FrameBus b=new FrameBus(2);long n=System.nanoTime(),t=b.open(3,n);
        assertTrue(b.offer(pcm(1),3,n,n-FrameBus.MAX_AGE_NS-1,false));
        assertFalse(b.poll(t,new FrameBus.Frame(),0));assertFalse(b.valid(t));
        long next=b.open(4,n);assertTrue(b.offer(pcm(2),4,n,n,false));
        b.invalidate("mute");assertFalse(b.poll(next,new FrameBus.Frame(),0));assertEquals(0,b.size());
    }
    @Test public void softInvalidationDuringCaptureCancelsPcmLease()throws Exception{
        FrameBus b=new FrameBus(4);long n=System.nanoTime(),t=b.open(4,n);
        assertTrue(b.collecting());assertTrue(b.offer(pcm(3),4,n,n,false));
        assertTrue(b.invalidateSoft("stale_pcm"));
        assertFalse(b.collecting());assertFalse(b.valid(t));assertEquals(0,b.size());
        assertFalse(b.poll(t,new FrameBus.Frame(),0));assertFalse(b.endTurn(t));
        assertFalse(b.invalidateSoft("capture_closed"));assertEquals("stale_pcm",b.reason());
    }
    @Test public void softInvalidationAfterCaptureDisallowsFollowUpWithoutCollecting(){
        FrameBus b=new FrameBus(4);long n=System.nanoTime(),t=b.open(4,n);
        assertTrue(b.endTurn(t));assertTrue(b.valid(t));assertFalse(b.collecting());
        assertFalse(b.invalidateSoft("repeated_discontinuity"));
        assertFalse(b.valid(t));b.resume(t,n+1);
        assertFalse(b.collecting());assertFalse(b.offer(pcm(1),4,n+2,n,false));
    }
    @Test public void resetTurnDropsAllPreCuePcmAndAdvancesWatermark()throws Exception{
        FrameBus b=new FrameBus(4);long n=System.nanoTime(),t=b.open(8,n);
        assertTrue(b.offer(pcm(1),8,n,n,false));
        assertTrue(b.offer(pcm(2),8,n+1,n,false));
        b.pause(t);
        assertFalse(b.offer(pcm(3),8,n+2,n,false));
        b.resetTurn(t,n+10);
        assertTrue(b.valid(t));assertTrue(b.collecting());assertEquals(0,b.size());
        assertFalse(b.offer(pcm(4),8,n+9,n,false));
        assertTrue(b.offer(pcm(5),8,n+10,n,false));
        FrameBus.Frame f=new FrameBus.Frame();assertTrue(b.poll(t,f,0));
        assertEquals(5,f.pcm[0]);assertFalse(b.poll(t,f,0));
        b.resetTurn(t,n+5); // watermark never goes backwards
        assertFalse(b.offer(pcm(6),8,n+9,n,false));
        assertTrue(b.offer(pcm(7),8,n+11,n,false));
    }
    @Test public void resetTurnNeverReopensInvalidOrOtherLease()throws Exception{
        FrameBus b=new FrameBus(4);long n=System.nanoTime(),old=b.open(8,n);
        b.invalidateSoft("stale_pcm");b.resetTurn(old,n+1);
        assertFalse(b.valid(old));assertFalse(b.collecting());
        long next=b.open(9,n+2);
        assertTrue(b.offer(pcm(8),9,n+2,n,false));
        b.pause(next);b.resetTurn(old,n+100);
        assertFalse(b.collecting());assertEquals(1,b.size());
        b.resetTurn(next,n+3);assertTrue(b.collecting());assertEquals(0,b.size());
        assertTrue(b.offer(pcm(9),9,n+3,n,false));
    }
    @Test public void coldStartupCapacityAcceptsFourSecondsAndStillFailsClosed()throws Exception{
        FrameBus b=new FrameBus();long n=System.nanoTime(),t=b.open(10,n-3_000_000_000L);
        short[] p=pcm(42);
        assertEquals(400,FrameBus.CAPACITY);
        assertEquals(4_000_000_000L,FrameBus.MAX_AGE_NS);
        for(int i=0;i<400;i++)assertTrue(b.offer(p,10,n-3_000_000_000L,n-3_000_000_000L,false));
        assertEquals(400,b.highWater());assertTrue(b.valid(t));
        FrameBus.Frame f=new FrameBus.Frame();
        assertTrue(b.poll(t,f,0));assertEquals(42,f.pcm[0]);
        assertTrue(b.offer(p,10,n,n,false));
        assertFalse(b.offer(p,10,n,n,false));
        assertFalse(b.valid(t));assertEquals("live_overflow",b.reason());assertEquals(0,b.size());
    }
}

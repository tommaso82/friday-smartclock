package tom.friday;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class OpenWakeWordPipelineTest {
    private static final class Fake implements OpenWakeWordPipeline.Backend {
        int melCalls,embCalls,clsCalls;
        float score=.8f;
        float[] pcm,mel,features;
        StringBuilder order=new StringBuilder();
        public void runMel(float[] in,float[] out){
            melCalls++;order.append('M');pcm=in.clone();
            Arrays.fill(out,melCalls*10f);
        }
        public void runEmbedding(float[] in,float[] out){
            embCalls++;order.append('E');mel=in.clone();
            Arrays.fill(out,embCalls*100f);
        }
        public float runClassifier(float[] in){
            clsCalls++;order.append('C');features=in.clone();return score;
        }
    }
    private static boolean chunk(OpenWakeWordPipeline p,short value,boolean valid){
        short[] frame=new short[160];Arrays.fill(frame,value);
        for(int i=0;i<7;i++){assertFalse(p.process(frame,valid));assertFalse(p.ranInferenceOnLastFrame());}
        boolean hit=p.process(frame,valid);assertTrue(p.ranInferenceOnLastFrame());return hit;
    }
    private static void range(float[] v,int start,int end,float expected){
        for(int i=start;i<end;i++)assertEquals("index "+i,expected,v[i],0f);
    }
    @Test public void strideOverlapPcmScaleRollingAndOrder(){
        Fake f=new Fake();OpenWakeWordPipeline p=new OpenWakeWordPipeline(f,2,.5f,2);
        short[] frame=new short[160];Arrays.fill(frame,(short)-32768);
        for(int i=0;i<7;i++){
            assertFalse(p.process(frame,true));assertFalse(p.ranInferenceOnLastFrame());assertEquals(0,f.melCalls);
        }
        Arrays.fill(frame,(short)32767);
        assertFalse(p.process(frame,true));assertTrue(p.ranInferenceOnLastFrame());assertEquals("ME",f.order.toString());
        assertEquals(1760,f.pcm.length);range(f.pcm,0,480,0);range(f.pcm,480,1600,-32768);range(f.pcm,1600,1760,32767);
        assertEquals(2432,f.mel.length);range(f.mel,0,2176,1);range(f.mel,2176,2432,3);
        assertEquals(-1,p.lastIgnoreWindows());assertEquals(-1f,p.lastScore(),0f);
        assertFalse(chunk(p,(short)1234,true));
        range(f.pcm,0,320,-32768);range(f.pcm,320,480,32767);range(f.pcm,480,1760,1234);
        range(f.mel,0,1920,1);range(f.mel,1920,2176,3);range(f.mel,2176,2432,4);
        assertEquals(0,p.lastIgnoreWindows());assertEquals(-1f,p.lastScore(),0f);
        assertFalse(chunk(p,(short)2345,true));
        assertEquals("MEMEMEC",f.order.toString());assertEquals(192,f.features.length);
        range(f.features,0,96,200);range(f.features,96,192,300);
        assertEquals(.8f,p.lastScore(),0f);assertEquals(1,f.clsCalls);
        assertTrue(chunk(p,(short)0,true));
    }
    @Test public void warmupAndPatienceAndInvalidRate(){
        Fake f=new Fake();OpenWakeWordPipeline p=new OpenWakeWordPipeline(f,16,.5f,2);
        for(int i=0;i<16;i++){
            assertEquals(i-16,p.lastIgnoreWindows());assertFalse(chunk(p,(short)0,true));
            assertEquals(-1f,p.lastScore(),0f);assertEquals(0,f.clsCalls);
        }
        assertEquals(0,p.lastIgnoreWindows());
        assertFalse(chunk(p,(short)0,true));f.score=.49f;assertFalse(chunk(p,(short)0,true));
        f.score=.5f;assertFalse(chunk(p,(short)0,true));assertTrue(chunk(p,(short)0,true));
        assertFalse(chunk(p,(short)0,true));assertFalse(chunk(p,(short)0,false));assertFalse(chunk(p,(short)0,true));
        short[] frame=new short[160];assertFalse(p.process(frame,false));
        for(int i=1;i<8;i++)assertFalse(p.process(frame,true));
        assertFalse(chunk(p,(short)0,true));assertTrue(chunk(p,(short)0,true));
    }
    @Test public void resetClearsPartialPcmHistoryAndHitStreak(){
        Fake f=new Fake();OpenWakeWordPipeline p=new OpenWakeWordPipeline(f,3,.5f,2);
        for(int i=0;i<4;i++)assertFalse(chunk(p,(short)900,true));
        short[] partial=new short[160];Arrays.fill(partial,(short)999);p.process(partial,true);p.reset();
        assertFalse(p.ranInferenceOnLastFrame());assertEquals(-3,p.lastIgnoreWindows());assertEquals(-1f,p.lastScore(),0f);
        assertFalse(chunk(p,(short)12,true));range(f.pcm,0,480,0);range(f.pcm,480,1760,12);range(f.mel,0,2176,1);
        assertFalse(chunk(p,(short)12,true));assertFalse(chunk(p,(short)12,true));
        assertFalse(chunk(p,(short)12,true));assertTrue(chunk(p,(short)12,true));
    }
    @Test public void boundsAndPatienceOneOrThree(){
        Fake f=new Fake();
        assertThrows(IllegalArgumentException.class,()->new OpenWakeWordPipeline(f,0,.5f,1));
        assertThrows(IllegalArgumentException.class,()->new OpenWakeWordPipeline(f,65,.5f,1));
        assertThrows(IllegalArgumentException.class,()->new OpenWakeWordPipeline(f,1,Float.NaN,1));
        assertThrows(IllegalArgumentException.class,()->new OpenWakeWordPipeline(f,1,.5f,4));
        for(int patience:new int[]{1,3}){
            OpenWakeWordPipeline p=new OpenWakeWordPipeline(f,1,.5f,patience);assertFalse(chunk(p,(short)0,true));
            for(int i=1;i<patience;i++)assertFalse(chunk(p,(short)0,true));
            assertTrue(chunk(p,(short)0,true));
        }
    }
}

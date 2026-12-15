package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
public class WakeOptionsTest {
    @Test public void defaultsAndBounds(){
        assertEquals(.55f,WakeOptions.threshold("friday",0),0f);
        assertEquals(.72f,WakeOptions.threshold("jarvis",0),0f);
        assertEquals(.55f,WakeOptions.threshold("friday",9),0f);
        assertEquals(.66f,WakeOptions.threshold("friday",66),0f);
        assertEquals(.85f,WakeOptions.threshold("nabu",100),0f);
        assertEquals(.50f,WakeOptions.threshold("nabu",50),0f);
        assertEquals(0,WakeOptions.effect(-1));
        assertEquals(2,WakeOptions.effect(2));
        assertEquals(100,WakeOptions.remaining(-100));
        assertEquals(0,WakeOptions.remaining(0));
    }
    @Test public void cueVolumeDefaultsAndBounds(){
        assertEquals(85,WakeOptions.DEFAULT_CUE_VOLUME);
        assertEquals(85,WakeOptions.cueVolume(-1));
        assertEquals(85,WakeOptions.cueVolume(0));
        assertEquals(85,WakeOptions.cueVolume(101));
        for(int i=1;i<=100;i++)assertEquals(i,WakeOptions.cueVolume(i));
    }
    @Test public void monitorTracksPeakRearmAndPartialHit(){
        ArrayList<String> lines=new ArrayList<>();
        WakeMonitor m=new WakeMonitor(1000,lines::add);
        short[] frame=new short[160];Arrays.fill(frame,(short)-320);
        for(int i=0;i<10;i++)m.frame(frame,i==0?.9f:-1,i==0?-5:0,"false");
        m.frame(frame,.8f,0,"false");m.report(1200,true,"session=1");
        assertTrue(lines.get(0).contains("max_mean=0.9000 max_rms100=320"));
        assertTrue(lines.get(0).contains("rearm_remaining=0 rearm_at_max=5 ready_inferences=1"));
        assertTrue(lines.get(0).contains("detected=true"));
        assertTrue(m.due(2200));m.report(2200,false,"session=1");
        assertTrue(lines.get(1).contains("frames=0 inferences=0 max_mean=n/d"));
    }
    @Test public void openWakeWordOptionsAreIndependent(){
        assertEquals("oww",WakeOptions.engine(null));assertEquals("oww",WakeOptions.engine("unknown"));
        assertEquals("micro",WakeOptions.engine("micro"));assertEquals("oww",WakeOptions.engineId(-1));
        assertEquals(0,WakeOptions.engineIndex("oww"));assertEquals(1,WakeOptions.engineIndex("micro"));
        assertEquals("nabu",WakeOptions.model("micro","nabu"));assertEquals("friday",WakeOptions.model("oww","nabu"));
        assertEquals("jarvis",WakeOptions.model("oww","jarvis"));assertEquals("friday",WakeOptions.owwId(99));
        assertEquals("openwakeword/hey_friday.tflite",WakeOptions.owwAsset("nabu"));
        assertEquals("openwakeword/hey_jarvis_v0.1.tflite",WakeOptions.owwAsset("jarvis"));
        assertEquals(.50f,WakeOptions.owwThreshold(0),0f);assertEquals(.50f,WakeOptions.owwThreshold(9),0f);
        assertEquals(.10f,WakeOptions.owwThreshold(10),0f);assertEquals(.99f,WakeOptions.owwThreshold(99),0f);
        assertEquals(.50f,WakeOptions.owwThreshold(100),0f);
        assertEquals(2,WakeOptions.owwPatience(-1));assertEquals(2,WakeOptions.owwPatience(4));
        for(int p=1;p<=3;p++)assertEquals(p,WakeOptions.owwPatience(p));
        assertEquals("Hey Friday (OWW)",WakeOptions.engineLabel("oww","nabu"));
        assertEquals("Okay Nabu (MWW)",WakeOptions.engineLabel("micro","nabu"));
    }
}

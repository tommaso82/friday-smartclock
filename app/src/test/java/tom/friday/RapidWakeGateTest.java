package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
public class RapidWakeGateTest {
    @Test public void fullWindowAndRate(){
        RapidWakeGate g=new RapidWakeGate(2,.66f);
        assertFalse(g.step(255,true));assertFalse(g.step(255,false));assertTrue(g.step(255,true));
    }
    @Test public void resetInvalidatesHistory(){
        RapidWakeGate g=new RapidWakeGate(2,.66f);
        g.step(255,true);g.reset();assertFalse(g.step(255,true));assertTrue(g.step(255,true));
    }
    @Test public void releaseLatchedAndCooldown(){
        RapidWakeGate g=new RapidWakeGate(1,.66f);
        assertTrue(g.step(255,true));
        for(int i=0;i<70;i++)assertFalse(g.step(255,true));
        for(int i=0;i<3;i++)assertFalse(g.step(0,true));
        assertTrue(g.step(255,true));
        for(int i=0;i<3;i++)assertFalse(g.step(0,true));
        for(int i=0;i<56;i++)assertFalse(g.step(255,true));
        assertTrue(g.step(255,true));
    }
    @Test public void skippedScoresAndQuantizedThreshold(){
        RapidWakeGate g=new RapidWakeGate(1,.66f);
        assertFalse(g.step(-1,true));assertFalse(g.step(168,true));assertTrue(g.step(169,true));
    }
}

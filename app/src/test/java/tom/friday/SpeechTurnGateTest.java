package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
public class SpeechTurnGateTest {
    @Test public void silenceAndShortNoiseDoNotStart(){
        SpeechTurnGate g=new SpeechTurnGate();
        for(int i=0;i<600;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
        for(int i=0;i<7;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(true));
        for(int i=0;i<12;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
        assertFalse(g.started());
    }
    @Test public void speechStartsAndEndsExactlyOnce(){
        SpeechTurnGate g=new SpeechTurnGate();
        for(int i=0;i<7;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(true));
        assertEquals(SpeechTurnGate.Event.START,g.step(true));
        for(int i=0;i<89;i++)assertEquals(SpeechTurnGate.Event.SPEECH,g.step(false));
        assertEquals(SpeechTurnGate.Event.SPEECH,g.step(true));
        for(int i=0;i<89;i++)assertEquals(SpeechTurnGate.Event.SPEECH,g.step(false));
        assertEquals(SpeechTurnGate.Event.END,g.step(false));
        g.reset();assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
    }
    @Test public void configurableProfileAndOnset(){
        SpeechTurnGate g=new SpeechTurnGate(25,14,70);
        assertFalse(g.onsetInProgress());
        assertEquals(SpeechTurnGate.Event.WAIT,g.step(true));
        assertTrue(g.onsetInProgress());
        for(int i=0;i<25;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
        assertFalse(g.onsetInProgress());
        for(int i=0;i<13;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(true));
        assertTrue(g.onsetInProgress());
        assertEquals(SpeechTurnGate.Event.START,g.step(true));
        assertFalse(g.onsetInProgress());
        for(int i=0;i<69;i++)assertEquals(SpeechTurnGate.Event.SPEECH,g.step(false));
        assertEquals(SpeechTurnGate.Event.END,g.step(false));
        g.reset();assertFalse(g.started());assertFalse(g.onsetInProgress());
    }
    @Test public void invalidProfilesRejected(){
        for(int[] args:new int[][]{{0,1,1},{5,0,1},{5,6,1},{5,1,0},{-1,1,1}}){
            try{new SpeechTurnGate(args[0],args[1],args[2]);fail("invalid profile");}
            catch(IllegalArgumentException expected){}
        }
    }
}

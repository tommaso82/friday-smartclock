package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
public class WakeModelOptionsTest {
    @Test public void allModels(){
        assertEquals("jarvis",WakeOptions.id(2));
        assertEquals(2,WakeOptions.index("jarvis"));
        assertEquals("Hey Jarvis",WakeOptions.label("jarvis"));
        assertEquals("wakeword/hey_jarvis.b64",WakeOptions.asset("jarvis"));
        assertEquals(5,WakeOptions.window("jarvis"));
        assertEquals(.72f,WakeOptions.threshold("jarvis",0),0f);
        assertEquals(.80f,WakeOptions.threshold("jarvis",80),0f);
        assertEquals(.55f,WakeOptions.threshold("friday",0),0f);
        assertEquals(.85f,WakeOptions.threshold("nabu",0),0f);
        assertEquals(10,WakeOptions.window("friday"));
        assertEquals(0,WakeOptions.index("unknown"));
    }
}

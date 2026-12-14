package tom.friday;

import org.junit.Test;
import org.json.JSONObject;
import static org.junit.Assert.*;

public class MediaKeyControlTest {
    @Test public void keysAndStopPairs(){
        assertArrayEquals(new int[]{127},MediaKeyControl.keyCodes("pause"));
        assertArrayEquals(new int[]{126},MediaKeyControl.keyCodes("resume"));
        assertArrayEquals(new int[]{86,127},MediaKeyControl.keyCodes("stop"));
        assertArrayEquals(new int[]{86,127},MediaKeyControl.keyCodes("close"));
        assertArrayEquals(new int[]{87},MediaKeyControl.keyCodes("next"));
        assertArrayEquals(new int[]{88},MediaKeyControl.keyCodes("previous"));
        assertArrayEquals(new int[]{90},MediaKeyControl.keyCodes("fast_forward"));
        assertArrayEquals(new int[]{89},MediaKeyControl.keyCodes("rewind"));
        assertArrayEquals(new int[0],MediaKeyControl.keyCodes("seek"));
    }
    @Test public void clockPolicy(){
        assertTrue(MediaKeyControl.clockRequested("close",false,false));
        assertTrue(MediaKeyControl.clockRequested("stop",true,false));
        assertTrue(MediaKeyControl.clockRequested("stop",false,true));
        assertFalse(MediaKeyControl.clockRequested("stop",false,false));
        assertFalse(MediaKeyControl.clockRequested("pause",true,true));
    }
    @Test public void relativeCastPosition(){
        assertEquals(35,CastMedia.relativePosition(20,100.0,"fast_forward"),0);
        assertEquals(5,CastMedia.relativePosition(20,100.0,"rewind"),0);
        assertEquals(0,CastMedia.relativePosition(5,100.0,"rewind"),0);
        assertEquals(100,CastMedia.relativePosition(98,100.0,"fast_forward"),0);
        assertEquals(35,CastMedia.relativePosition(20,null,"fast_forward"),0);
    }
    @Test public void schemaAndValidation()throws Exception{
        org.json.JSONArray tools=DeviceTools.declarations(false);
        org.json.JSONArray actions=null;
        for(int i=0;i<tools.length();i++){
            JSONObject tool=tools.getJSONObject(i);
            if("control_media".equals(tool.getString("name")))
                actions=tool.getJSONObject("parameters").getJSONObject("properties").getJSONObject("action").getJSONArray("enum");
        }
        assertNotNull(actions);assertEquals(9,actions.length());
        for(String action:new String[]{"pause","resume","stop","next","previous","seek","fast_forward","rewind","close"}){
            boolean found=false;
            for(int i=0;i<actions.length();i++)if(action.equals(actions.getString(i)))found=true;
            assertTrue(action,found);assertEquals(action,CastMedia.action(new JSONObject().put("action",action)));
        }
        assertThrows(IllegalArgumentException.class,()->CastMedia.action(new JSONObject().put("action","launch")));
    }
}

package tom.friday;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
public class DeviceToolsTest {
    @Test public void fixedVoiceAndAllowlist()throws Exception{
        assertEquals(GeminiProtocol.VOICES.length,GeminiProtocol.VOICE_LABELS.length);
        assertEquals("Charon",GeminiProtocol.DEFAULT_VOICE);
        assertEquals("Charon",GeminiProtocol.VOICES[0]);
        boolean seenFemale=false;
        for(int i=0;i<GeminiProtocol.VOICES.length;i++){
            String voice=GeminiProtocol.VOICES[i];
            String label=GeminiProtocol.VOICE_LABELS[i];
            assertEquals(i,GeminiProtocol.voiceIndex(voice));
            assertTrue(label.startsWith(voice+" "));
            if(label.contains("(F)"))seenFemale=true;
            else {assertTrue(label.contains("(M"));assertFalse("Male voice after female voice: "+voice,seenFemale);}
            JSONObject gen=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,voice).getJSONObject("setup").getJSONObject("generationConfig");
            assertEquals(voice,gen.getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"));
        }
        assertTrue(seenFemale);
        assertEquals("Charon",GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL).getJSONObject("setup").getJSONObject("generationConfig").getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"));
        try{GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"invalid");fail("invalid voice accepted");}catch(IllegalArgumentException expected){}
    }
    @Test public void nativeHotwordBooleanContract(){
        assertFalse(HotwordControl.decode(0));assertTrue(HotwordControl.decode(1));
        try{HotwordControl.decode(2);fail("invalid state accepted");}catch(IllegalStateException expected){}
        assertEquals(5,HotwordControl.GET);assertEquals(6,HotwordControl.SET);
    }
    @Test public void toolsAreOptIn()throws Exception{
        java.util.Set<String> basic=new java.util.HashSet<>(java.util.Arrays.asList("get_device_status","set_volume","set_brightness","set_auto_brightness","get_media_status","control_media","play_radio","open_youtube"));
        java.util.Set<String> extended=new java.util.HashSet<>(basic);
        extended.addAll(java.util.Arrays.asList("list_events","create_alarm","create_recurring_alarm","edit_alarm","disable_alarm","enable_alarm","delete_alarm","pause_timer","resume_timer","delete_timer","skip_next_alarm","snooze_alarm","stop_ringing","create_timer","add_time_to_timer","reset_timer"));
        assertEquals(8,basic.size());assertEquals(24,extended.size());
        for(boolean timed:new boolean[]{false,true}){
            java.util.Set<String> expected=timed?extended:basic;
            JSONArray declarations=DeviceTools.declarations(timed);
            assertEquals(expected,toolNames(declarations));
            JSONObject setup=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,timed).getJSONObject("setup");
            assertEquals(expected,toolNames(setup.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")));
        }
    }
    private static java.util.Set<String> toolNames(JSONArray declarations)throws JSONException{
        java.util.Set<String> names=new java.util.HashSet<>();
        for(int i=0;i<declarations.length();i++){
            String name=declarations.getJSONObject(i).getString("name");
            assertTrue("Duplicate tool: "+name,names.add(name));
        }
        return names;
    }
    @Test public void integerValidation()throws Exception{
        assertEquals(30,DeviceTools.intArg(new JSONObject().put("percent",30),"percent",0,100));
        for(Object value:new Object[]{-1,101,2.5,"30"})try{DeviceTools.intArg(new JSONObject().put("percent",value),"percent",0,100);fail("accepted "+value);}catch(IllegalArgumentException expected){}
    }
    @Test public void listWireRoundTrip(){
        long id=1234567L;assertEquals(id,TimedProtocol.requestId(TimedProtocol.parse(TimedProtocol.list(id))));
    }
    @Test public void brightnessAndTimerArgumentsAreStrict()throws Exception{
        assertEquals(0,DeviceTools.brightnessRaw(0));
        assertEquals(128,DeviceTools.brightnessRaw(50));
        assertEquals(255,DeviceTools.brightnessRaw(100));
        assertThrows(IllegalArgumentException.class,()->DeviceTools.brightnessRaw(-1));
        assertThrows(IllegalArgumentException.class,()->DeviceTools.brightnessRaw(101));
        assertEquals("manual",DeviceTools.brightnessMode(0));assertEquals("auto",DeviceTools.brightnessMode(1));
        assertEquals("unknown",DeviceTools.brightnessMode(-1));
        assertTrue(DeviceTools.booleanArg(new JSONObject().put("enabled",true),"enabled"));
        assertFalse(DeviceTools.booleanArg(new JSONObject().put("enabled",false),"enabled"));
        for(Object value:new Object[]{"true",1,JSONObject.NULL})
            assertThrows(IllegalArgumentException.class,()->DeviceTools.booleanArg(new JSONObject().put("enabled",value),"enabled"));
        assertThrows(IllegalArgumentException.class,()->DeviceTools.booleanArg(new JSONObject(),"enabled"));
        for(int seconds:new int[]{1,86400})assertEquals(seconds,DeviceTools.intArg(new JSONObject().put("seconds",seconds),"seconds",1,86400));
        for(Object value:new Object[]{0,-1,86401,1.5,"60",JSONObject.NULL})
            assertThrows(IllegalArgumentException.class,()->DeviceTools.intArg(new JSONObject().put("seconds",value),"seconds",1,86400));
    }
    private static JSONObject schema(String name)throws Exception{
        JSONArray tools=DeviceTools.declarations(true);
        for(int i=0;i<tools.length();i++){
            JSONObject tool=tools.getJSONObject(i);
            if(name.equals(tool.getString("name")))return tool.getJSONObject("parameters");
        }
        throw new AssertionError("missing tool");
    }
    @Test public void newDeclarationsRequireOnlyIntendedArguments()throws Exception{
        JSONObject edit=schema("edit_alarm");
        assertEquals(1,edit.getJSONArray("required").length());
        assertEquals("ref",edit.getJSONArray("required").getString(0));
        for(String key:new String[]{"hour","minute","date","days"})assertTrue(edit.getJSONObject("properties").has(key));
        assertEquals("INTEGER",schema("set_brightness").getJSONObject("properties").getJSONObject("percent").getString("type"));
        assertEquals("BOOLEAN",schema("set_auto_brightness").getJSONObject("properties").getJSONObject("enabled").getString("type"));
        assertEquals(1,schema("create_timer").getJSONArray("required").length());
        assertEquals("seconds",schema("create_timer").getJSONArray("required").getString(0));
        assertTrue(schema("create_timer").getJSONObject("properties").has("label"));
        assertEquals(2,schema("add_time_to_timer").getJSONArray("required").length());
        assertEquals(0,schema("stop_ringing").getJSONObject("properties").length());
        assertFalse(schema("stop_ringing").has("required"));
        assertEquals(1,schema("play_radio").getJSONObject("properties").length());
        assertEquals("station",schema("play_radio").getJSONArray("required").getString(0));
        assertFalse(schema("play_radio").getJSONObject("properties").has("url"));
        JSONObject youtube=schema("open_youtube");
        assertEquals(2,youtube.getJSONObject("properties").length());
        assertEquals(1,youtube.getJSONArray("required").length());
        assertEquals("query",youtube.getJSONArray("required").getString(0));
        assertEquals("STRING",youtube.getJSONObject("properties").getJSONObject("query").getString("type"));
        assertEquals("BOOLEAN",youtube.getJSONObject("properties").getJSONObject("instant_play").getString("type"));
        assertFalse(youtube.getJSONObject("properties").has("url"));
    }
}

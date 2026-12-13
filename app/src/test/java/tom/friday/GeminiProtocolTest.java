package tom.friday;

import org.junit.Test;
import static org.junit.Assert.*;

public class GeminiProtocolTest {
    @Test public void setupUsesLiveModelAndAudio() throws Exception {
        org.json.JSONObject setup=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL).getJSONObject("setup");
        assertEquals("models/"+GeminiProtocol.DEFAULT_MODEL,setup.getString("model"));
        assertEquals("AUDIO",setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0));
        assertFalse(setup.has("apiKey"));
    }
    @Test public void audioUsesCurrentField() throws Exception {
        org.json.JSONObject input=GeminiProtocol.audio("AAAA").getJSONObject("realtimeInput");
        assertFalse(input.has("mediaChunks"));
        assertEquals("audio/pcm;rate=16000",input.getJSONObject("audio").getString("mimeType"));
        assertEquals("AAAA",input.getJSONObject("audio").getString("data"));
        assertTrue(GeminiProtocol.endAudio().getJSONObject("realtimeInput").getBoolean("audioStreamEnd"));
    }
    @Test public void rejectsNonLiveModel(){
        assertFalse(GeminiProtocol.validModel("gemini-2.0-flash"));
        assertTrue(GeminiProtocol.validModel("models/gemini-3.8-live"));
    }
    @Test public void searchAndLocalToolsCanBeDeclaredTogether()throws Exception{
        for(boolean search:new boolean[]{false,true}){
            org.json.JSONObject setup=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,true,"Kore",true,search).getJSONObject("setup");
            org.json.JSONArray tools=setup.getJSONArray("tools");
            assertEquals(search?2:1,tools.length());
            if(search)assertEquals(0,tools.getJSONObject(0).getJSONObject("googleSearch").length());
            org.json.JSONArray local=tools.getJSONObject(search?1:0).getJSONArray("functionDeclarations");
            java.util.Map<String,String> descriptions=new java.util.HashMap<>();
            for(int i=0;i<local.length();i++){
                org.json.JSONObject f=local.getJSONObject(i);
                descriptions.put(f.getString("name"),f.getString("description"));
            }
            assertEquals(22,descriptions.size());
            assertTrue(descriptions.containsKey("get_media_status"));assertTrue(descriptions.containsKey("control_media"));
            assertTrue(descriptions.get("stop_ringing").contains("timer"));assertTrue(descriptions.get("stop_ringing").contains("stato 3"));
            assertTrue(descriptions.get("snooze_alarm").contains("stato 3"));
            String prompt=setup.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text");
            assertTrue(prompt.contains("chiama direttamente stop_ringing"));
            assertTrue(prompt.contains("Non chiedere mai riferimenti o ID tecnici"));
            assertEquals(search,prompt.contains("usa la ricerca Google integrata"));
            assertTrue(setup.getJSONObject("realtimeInputConfig").getJSONObject("automaticActivityDetection").getBoolean("disabled"));
        }
    }
    @Test public void groundingMetadataNeverConsumesAudioQueue()throws Exception{
        TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
        org.json.JSONObject content=new org.json.JSONObject().put("groundingMetadata",new org.json.JSONObject().put("webSearchQueries",new org.json.JSONArray().put("fixture")));
        assertFalse(GeminiProtocol.retainServerMessage(new org.json.JSONObject().put("serverContent",content),tail));
        assertFalse(content.has("groundingMetadata"));
        content.put("groundingMetadata",new org.json.JSONObject()).put("outputTranscription",new org.json.JSONObject().put("text","Prego!"));
        assertFalse(GeminiProtocol.retainServerMessage(new org.json.JSONObject().put("serverContent",content),tail));
        assertFalse(content.has("outputTranscription"));assertFalse(content.has("groundingMetadata"));
        content.put("groundingMetadata",new org.json.JSONObject()).put("turnComplete",true);
        assertTrue(GeminiProtocol.retainServerMessage(new org.json.JSONObject().put("serverContent",content),tail));
        assertTrue(content.getBoolean("turnComplete"));assertFalse(content.has("groundingMetadata"));
        assertTrue(tail.snapshot(false,false,false,false,false,false,false).closingReply);
    }
}

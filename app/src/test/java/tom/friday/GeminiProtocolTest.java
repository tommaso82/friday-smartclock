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
}

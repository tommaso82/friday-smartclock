package tom.friday;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
public class ManualVadProtocolTest {
    @Test public void manualAndLegacySetupAreSeparate() throws Exception{
        JSONObject manual=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"Aoede",true).getJSONObject("setup");
        assertTrue(manual.getJSONObject("realtimeInputConfig").getJSONObject("automaticActivityDetection").getBoolean("disabled"));
        assertEquals("NO_INTERRUPTION",manual.getJSONObject("realtimeInputConfig").getString("activityHandling"));
        JSONObject legacy=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"Aoede",false).getJSONObject("setup");
        assertFalse(legacy.has("realtimeInputConfig"));
        for(JSONObject setup:new JSONObject[]{manual,legacy}){
            assertEquals(0,setup.getJSONObject("outputAudioTranscription").length());
            assertEquals("AUDIO",setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0));
            assertEquals(0,setup.getJSONObject("inputAudioTranscription").length());
            String prompt=setup.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text");
            assertTrue(prompt.contains("Non aggiungere mai domande di cortesia finali"));
            assertTrue(prompt.contains("Non chiedere mai riferimenti o ID tecnici all'utente"));
        }
    }
    @Test public void activitySignalsAreNotStreamEnd() throws Exception{
        JSONObject start=GeminiProtocol.activityStart().getJSONObject("realtimeInput");
        JSONObject end=GeminiProtocol.activityEnd().getJSONObject("realtimeInput");
        assertTrue(start.has("activityStart"));assertFalse(start.has("audioStreamEnd"));
        assertTrue(end.has("activityEnd"));assertFalse(end.has("audioStreamEnd"));
        assertTrue(GeminiProtocol.endAudio().getJSONObject("realtimeInput").getBoolean("audioStreamEnd"));
    }
    @Test public void transcriptionDeltasCannotConsumeQueueSlots() throws Exception{
        TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();
        tail.begin();
        for(int i=0;i<512;i++){
            JSONObject content=new JSONObject().put("outputTranscription",new JSONObject().put("text","x"));
            assertFalse(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",content),tail));
            assertFalse(content.has("outputTranscription"));
        }
        JSONObject last=new JSONObject().put("outputTranscription",new JSONObject().put("text","?"))
                .put("turnComplete",true);
        assertTrue(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",last),tail));
        assertTrue(last.getBoolean("turnComplete"));
        assertFalse(last.has("outputTranscription"));
        assertEquals(256,tail.retainedLength());
        assertEquals(513,tail.nonSpaceCount());
        tail.append("late");
        assertTrue(tail.snapshot(false,false,false,false,false,false,false).endedWithQuestion);
    }
    @Test public void mixedTranscriptionPreservesControlAndAudioFields() throws Exception{
        for(String field:new String[]{"modelTurn","generationComplete","interrupted","waitingForInput","voiceActivity"}){
            TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
            JSONObject content=new JSONObject().put("outputTranscription",new JSONObject().put("text","Prego!")).put(field,true);
            assertTrue(field,GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",content),tail));
            assertTrue(content.has(field));assertFalse(content.has("outputTranscription"));
            assertTrue(tail.snapshot(false,false,false,false,false,false,false).closingReply);
        }
        for(String field:new String[]{"toolCall","goAway","voiceActivity","setupComplete"}){
            TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
            JSONObject content=new JSONObject().put("outputTranscription",new JSONObject().put("text","?"));
            JSONObject message=new JSONObject().put("serverContent",content).put(field,new JSONObject());
            assertTrue(field,GeminiProtocol.retainServerMessage(message,tail));
            assertTrue(message.has(field));assertFalse(content.has("outputTranscription"));
        }
        assertTrue(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",new JSONObject().put("turnComplete",true)),new TurnPolicy.TranscriptTail()));
    }
    @Test public void inputSpeechIsBooleanOnlyAndPureDeltasAreDropped() throws Exception{
        for(Object value:new Object[]{"","  \t\n\u00a0","Ciao",JSONObject.NULL,42}){
            TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
            JSONObject content=new JSONObject().put("inputTranscription",new JSONObject().put("text",value));
            assertFalse(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",content),tail));
            assertFalse(content.has("inputTranscription"));
            assertEquals("Ciao".equals(value),tail.snapshot(false,false,false,false,false,false,true).hadInputSpeech);
            assertEquals(0,tail.retainedLength());
        }
        TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
        JSONObject marker=new JSONObject().put("inputTranscription",new JSONObject());
        assertFalse(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",marker),tail));
        assertTrue(tail.snapshot(false,false,false,false,false,false,true).hadInputSpeech);
        tail.begin();
        JSONObject absent=new JSONObject().put("inputTranscription",JSONObject.NULL);
        assertFalse(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",absent),tail));
        assertFalse(tail.snapshot(false,false,false,false,false,false,true).hadInputSpeech);
    }
    @Test public void mixedInputOutputAndControlPreserveOnlyAllowedData() throws Exception{
        TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
        JSONObject content=new JSONObject()
                .put("inputTranscription",new JSONObject().put("text","voce"))
                .put("outputTranscription",new JSONObject().put("text","A che ora?"))
                .put("turnComplete",true);
        assertTrue(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",content),tail));
        assertFalse(content.has("inputTranscription"));assertFalse(content.has("outputTranscription"));
        assertTrue(content.getBoolean("turnComplete"));
        TurnPolicy.TurnSignals signals=tail.snapshot(false,false,false,false,false,false,true);
        assertTrue(signals.hadInputSpeech);assertTrue(signals.endedWithQuestion);
        tail.clear();assertFalse(tail.snapshot(false,false,false,false,false,false,true).hadInputSpeech);
    }
}

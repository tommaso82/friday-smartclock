package tom.friday;

import org.junit.Test;
import static org.junit.Assert.*;
import static tom.friday.TurnPolicy.FollowUpMode.*;
import static tom.friday.TurnPolicy.UserMode.*;

public class TurnPolicyTest {
    private static TurnPolicy.TurnSignals signals(boolean mutating,boolean status,boolean list,
            boolean failure,boolean present,boolean question,boolean closing,boolean empty,boolean error){
        return new TurnPolicy.TurnSignals(mutating,status,list,failure,present,question,closing,empty,error,false,false);
    }
    private static TurnPolicy.TurnSignals discursive(){
        return signals(false,false,false,false,true,false,false,false,false);
    }
    private static TurnPolicy.TurnSignals question(){
        return signals(false,false,false,false,true,true,false,false,false);
    }
    private static void expect(TurnPolicy.Decision d,TurnPolicy.FollowUpMode mode,long window,String reason){
        assertEquals(mode,d.mode);assertEquals(window,d.listenWindowMs);assertEquals(reason,d.reason);
    }
    private static TurnPolicy.TurnSignals transcript(String... chunks){
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();
        b.begin();for(String c:chunks)b.append(c);
        b.seal();return b.snapshot(false,false,false,false,false,false,false);
    }
    @Test public void terminalSignalsTakePrecedence(){
        TurnPolicy p=new TurnPolicy(NATURAL);
        expect(p.decide(signals(false,false,false,false,false,true,false,false,false),0),COMPLETE,0,"missing_transcript");
        expect(p.decide(signals(true,false,false,false,true,true,false,true,false),1),COMPLETE,0,"empty_or_error");
        expect(p.decide(signals(true,false,false,false,true,true,false,false,true),2),COMPLETE,0,"empty_or_error");
        expect(p.decide(signals(true,false,false,false,true,true,false,false,false),3),EXPECT_REPLY,7000,"question");
        expect(p.decide(signals(false,false,true,false,true,true,false,false,false),4),EXPECT_REPLY,7000,"question");
        expect(p.decide(transcript("Prego!"),5),COMPLETE,0,"closing_reply");
        expect(p.decide(transcript("Ciao, a presto."),6),COMPLETE,0,"closing_reply");
    }
    @Test public void toolResultsAndModes(){
        for(TurnPolicy.UserMode mode:TurnPolicy.UserMode.values()){
            TurnPolicy p=new TurnPolicy(mode);
            expect(p.decide(signals(true,false,false,false,true,false,false,false,false),0),COMPLETE,0,"tool_verified");
            expect(p.decide(signals(false,true,false,false,true,false,false,false,false),1),COMPLETE,0,"tool_verified");
            TurnPolicy.Decision list=p.decide(signals(false,false,true,false,true,false,false,false,false),2);
            if(mode==ESSENTIAL)expect(list,COMPLETE,0,"essential_mode");
            else expect(list,CONTINUE,mode==NATURAL?4000:6000,"conversational_continue");
            TurnPolicy.Decision failure=p.decide(signals(false,false,false,true,true,false,false,false,false),3);
            if(mode==ESSENTIAL)expect(failure,COMPLETE,0,"essential_mode");
            else expect(failure,CONTINUE,mode==NATURAL?4000:6000,"conversational_continue");
            expect(p.decide(question(),4),EXPECT_REPLY,mode==CONTINUOUS?10000:mode==ESSENTIAL?5000:7000,"question");
        }
    }
    @Test public void consecutiveCapsAndQuestionReset(){
        for(TurnPolicy.UserMode mode:new TurnPolicy.UserMode[]{NATURAL,CONTINUOUS}){
            TurnPolicy p=new TurnPolicy(mode);
            int cap=mode==NATURAL?3:8;
            long wait=mode==NATURAL?4000:6000,reply=mode==NATURAL?7000:10000;
            for(int i=0;i<cap;i++)expect(p.decide(discursive(),i),CONTINUE,wait,"conversational_continue");
            expect(p.decide(discursive(),cap),COMPLETE,0,"continue_cap");
            expect(p.decide(question(),cap+1),EXPECT_REPLY,reply,"question");
            expect(p.decide(discursive(),cap+2),CONTINUE,wait,"conversational_continue");
        }
    }
    @Test public void slidingLimitExpiresAtExactBoundary(){
        // Essential with default follow-up disabled cannot reach its sliding cap in one session.
        for(TurnPolicy.UserMode mode:new TurnPolicy.UserMode[]{NATURAL,CONTINUOUS}){
            TurnPolicy p=new TurnPolicy(mode);
            int cap=mode==CONTINUOUS?16:8;
            long window=mode==CONTINUOUS?120_000L:90_000L;
            long reply=mode==CONTINUOUS?10000:7000;
            long spontaneous=mode==CONTINUOUS?6000:4000;
            for(int i=0;i<cap;i++){
                if(i%2==0)expect(p.decide(question(),i*10),EXPECT_REPLY,reply,"question");
                else expect(p.decide(discursive(),i*10),CONTINUE,spontaneous,"conversational_continue");
            }
            expect(p.decide(question(),window-1),COMPLETE,0,"rate_limited");
            expect(p.decide(question(),window),EXPECT_REPLY,reply,"question");
            expect(p.decide(question(),window+1),COMPLETE,0,"rate_limited");
            expect(p.decide(question(),window+10),EXPECT_REPLY,reply,"question");
        }
    }
    @Test public void rateLimitAlsoBlocksSpontaneousReopen(){
        TurnPolicy p=new TurnPolicy(NATURAL);
        for(int i=0;i<4;i++){
            expect(p.decide(discursive(),i*2),CONTINUE,4000,"conversational_continue");
            expect(p.decide(question(),i*2+1),EXPECT_REPLY,7000,"question");
        }
        expect(p.decide(discursive(),8),COMPLETE,0,"rate_limited");
        expect(p.decide(discursive(),90_000),CONTINUE,4000,"conversational_continue");
    }
    @Test public void inputSpeechRequiredOnlyForFollowUp(){
        TurnPolicy p=new TurnPolicy(NATURAL);
        expect(p.decide(question(),0),EXPECT_REPLY,7000,"question");
        TurnPolicy.TurnSignals noSpeech=new TurnPolicy.TurnSignals(false,false,false,false,true,true,false,false,false,true,false);
        expect(p.decide(noSpeech,1),COMPLETE,0,"no_input_speech");
        TurnPolicy.TurnSignals empty=new TurnPolicy.TurnSignals(false,false,false,false,false,false,false,true,false,true,false);
        expect(p.decide(empty,2),COMPLETE,0,"empty_or_error");
        TurnPolicy.TurnSignals missing=new TurnPolicy.TurnSignals(false,false,false,false,false,false,false,false,false,true,false);
        expect(p.decide(missing,3),COMPLETE,0,"no_input_speech");
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();
        b.begin();b.markInputSpeech();b.append("A che ora?");b.seal();
        TurnPolicy.TurnSignals heard=b.snapshot(false,false,false,false,false,false,true);
        assertTrue(heard.isFollowUp);assertTrue(heard.hadInputSpeech);
        expect(p.decide(heard,4),EXPECT_REPLY,7000,"question");
        b.begin();b.append("A che ora?");b.seal();b.markInputSpeech();
        assertFalse(b.snapshot(false,false,false,false,false,false,true).hadInputSpeech);
        b.begin();b.markInputSpeech();b.clear();
        assertFalse(b.snapshot(false,false,false,false,false,false,true).hadInputSpeech);
    }
    @Test public void consecutiveExpectReplyCapAndReset(){
        for(TurnPolicy.UserMode mode:TurnPolicy.UserMode.values()){
            TurnPolicy p=new TurnPolicy(mode);
            int cap=mode==CONTINUOUS?6:mode==ESSENTIAL?2:4;
            long reply=mode==CONTINUOUS?10000:mode==ESSENTIAL?5000:7000;
            for(int i=0;i<cap;i++)expect(p.decide(question(),i),EXPECT_REPLY,reply,"question");
            expect(p.decide(question(),cap),COMPLETE,0,"expect_reply_cap");
            if(mode!=ESSENTIAL){
                expect(p.decide(discursive(),cap+1),CONTINUE,mode==CONTINUOUS?6000:4000,"conversational_continue");
                expect(p.decide(question(),cap+2),EXPECT_REPLY,reply,"question");
                expect(p.decide(question(),cap+3),EXPECT_REPLY,reply,"question");
            }
        }
    }
    @Test public void profilesAndPreferenceSanitization(){
        assertEquals(NATURAL,TurnPolicy.UserMode.fromPreference(null));
        assertEquals(NATURAL,TurnPolicy.UserMode.fromPreference("broken"));
        assertEquals(NATURAL,TurnPolicy.UserMode.fromPreference("natural"));
        assertEquals(ESSENTIAL,TurnPolicy.UserMode.fromPreference("essential"));
        assertEquals(CONTINUOUS,TurnPolicy.UserMode.fromPreference("continuous"));
        TurnPolicy.Decision initial=TurnPolicy.initial(true);
        assertEquals(12000,initial.listenWindowMs);assertTrue(initial.playCue);
        assertFalse(TurnPolicy.initial(false).playCue);
        TurnPolicy p=new TurnPolicy(NATURAL);
        TurnPolicy.Decision reply=p.decide(question(),0);
        TurnPolicy.Decision spontaneous=p.decide(discursive(),1);
        for(TurnPolicy.Decision d:new TurnPolicy.Decision[]{initial,reply}){
            assertEquals(2,d.vadMode);assertEquals(15,d.startWindowFrames);
            assertEquals(10,d.startVoicedFrames);assertEquals(80,d.endQuietFrames);
            assertEquals(20,d.leadFrames);assertEquals(30000,d.maxCaptureMs);
        }
        assertEquals(3,spontaneous.vadMode);assertEquals(25,spontaneous.startWindowFrames);
        assertEquals(14,spontaneous.startVoicedFrames);assertEquals(70,spontaneous.endQuietFrames);
        assertEquals(30,spontaneous.leadFrames);assertEquals(12000,spontaneous.maxCaptureMs);
        assertFalse(reply.playCue);assertFalse(spontaneous.playCue);
        for(TurnPolicy.Decision d:new TurnPolicy.Decision[]{initial,reply,spontaneous}){
            assertEquals(250,d.postPlaybackGuardMs);assertEquals(300,d.onsetGraceMs);
        }
    }
    @Test public void replyGateRequiresTenVoicedFramesAndEndsAfterEightyQuiet(){
        TurnPolicy.Decision d=TurnPolicy.initial(true);
        SpeechTurnGate gate=new SpeechTurnGate(d.startWindowFrames,d.startVoicedFrames,d.endQuietFrames);
        for(int i=0;i<9;i++)assertEquals(SpeechTurnGate.Event.WAIT,gate.step(true));
        assertFalse(gate.started());
        assertEquals(SpeechTurnGate.Event.START,gate.step(true));
        for(int i=0;i<79;i++)assertEquals(SpeechTurnGate.Event.SPEECH,gate.step(false));
        assertEquals(SpeechTurnGate.Event.END,gate.step(false));
    }
    @Test public void questionAndClosingExtraction(){
        TurnPolicy.TurnSignals q=transcript("A che"," ora?"," \u201d)  ");
        assertTrue(q.transcriptPresent);assertTrue(q.endedWithQuestion);assertFalse(q.closingReply);
        assertFalse(transcript("Che ora? Ho capito.").endedWithQuestion);
        assertFalse(transcript(" \t ").transcriptPresent);
        for(String c:new String[]{"Prego!","di nulla","Di niente.","Figurati.","A presto",
                "Alla prossima","BUONANOTTE","buona  notte!","Ciao, a presto.",
                "Va bene ciao","Perfetto ciao","OK CIAO"}){
            assertTrue(c,transcript(c).closingReply);
        }
        assertFalse(transcript("Ciao?").closingReply);
        assertFalse(transcript("ciaone").closingReply);
        assertFalse(transcript("Ciao, ti racconto una lunga storia che richiede molto tempo per essere raccontata.").closingReply);
        assertFalse(transcript("Grazie, ho impostato il timer.").closingReply);
    }
    @Test public void tailIsBoundedAcrossDeltasAndReset(){
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();
        b.append("ignored");assertFalse(b.snapshot(false,false,false,false,false,false,false).transcriptPresent);
        b.begin();
        for(int i=0;i<1000;i++)b.append("abcdefghij");
        b.append("?");
        assertEquals(256,b.retainedLength());assertEquals(10001,b.nonSpaceCount());
        b.seal();b.append("late text");
        assertTrue(b.snapshot(false,false,false,false,false,false,false).endedWithQuestion);
        assertFalse(b.snapshot(false,false,false,false,false,false,false).closingReply);
        b.clear();assertEquals(0,b.retainedLength());assertEquals(0,b.nonSpaceCount());
        assertFalse(b.snapshot(false,false,false,false,false,false,false).transcriptPresent);
        b.begin();b.append("Prego.");
        assertTrue(b.snapshot(false,false,false,false,false,false,false).closingReply);
        b.clear();b.begin();b.append("Ciao");
        for(int i=0;i<300;i++)b.append(" ");
        assertFalse(b.snapshot(false,false,false,false,false,false,false).closingReply);
    }
    @Test public void allTwentyThreeToolNamesAreClassified(){
        String[] mutations={"set_volume","create_alarm","create_recurring_alarm","edit_alarm",
                "enable_alarm","disable_alarm","delete_alarm","pause_timer","resume_timer","delete_timer",
                "set_brightness","set_auto_brightness","skip_next_alarm","snooze_alarm","stop_ringing",
                "create_timer","add_time_to_timer","reset_timer","control_media","play_radio","open_youtube"};
        assertEquals(21,mutations.length);
        for(String name:mutations){assertTrue(TurnPolicy.isMutatingTool(name));assertEquals(name,TurnPolicy.safeToolName(name));}
        for(String name:new String[]{"get_device_status","get_media_status","list_events"}){
            assertFalse(TurnPolicy.isMutatingTool(name));assertEquals(name,TurnPolicy.safeToolName(name));
        }
        assertEquals("unknown",TurnPolicy.safeToolName("arbitrary"));
        assertEquals("unknown",TurnPolicy.safeToolName(null));
    }
    @Test public void courtesyQuestionsAreNotExpectedReplies(){
        String[] phrases={"serve altro","ti serve altro","le serve altro","c'è altro","ce altro",
                "hai bisogno di altro","hai altre domande","altre domande","posso aiutarti con altro",
                "posso aiutarti con qualcos'altro","posso fare altro","posso fare qualcos'altro",
                "vuoi sapere altro","vuoi sapere qualcos'altro","desideri altro","qualcos'altro","altro"};
        for(String phrase:phrases){
            assertFalse(phrase,transcript("Fatto. «"+phrase+"?»").endedWithQuestion);
            assertFalse(phrase,transcript("Fatto! "+phrase+"?").endedWithQuestion);
            assertFalse(phrase,transcript("Fatto\n"+phrase+"?").endedWithQuestion);
            assertFalse(phrase,transcript("Fatto; "+phrase+"?").endedWithQuestion);
            assertFalse(phrase,transcript("Fatto: "+phrase+"?").endedWithQuestion);
        }
        assertFalse(transcript("C’è altro?").endedWithQuestion);
        assertFalse(transcript("Posso  aiutarti con","  qualcos’altro?").endedWithQuestion);
        for(String q:new String[]{"A che ora?","Quale sveglia vuoi disabilitare?","Vuoi che proceda?",
                "Ti serve altro per la ricetta?","Vuoi sapere altro su Marte?"}){
            assertTrue(q,transcript("Bene. "+q).endedWithQuestion);
        }
        TurnPolicy.TurnSignals courtesy=transcript("Fatto. Serve altro?");
        expect(new TurnPolicy(NATURAL).decide(courtesy,0),CONTINUE,4000,"conversational_continue");
        expect(new TurnPolicy(ESSENTIAL).decide(courtesy,0),COMPLETE,0,"essential_mode");
        TurnPolicy.TurnSignals verified=new TurnPolicy.TurnSignals(true,false,false,false,true,
                courtesy.endedWithQuestion,courtesy.closingReply,false,false,false,false);
        expect(new TurnPolicy(NATURAL).decide(verified,0),COMPLETE,0,"tool_verified");
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();b.begin();
        for(int i=0;i<100;i++)b.append("testo lungo ");
        b.append(". Serve altro?");
        assertFalse(b.snapshot(false,false,false,false,false,false,false).endedWithQuestion);
    }
    @Test public void closingsRequireExactShortUntruncatedUtterance(){
        for(String phrase:new String[]{"prego","prego figurati","prego di nulla","prego di niente",
                "di nulla","di niente","figurati","a presto","alla prossima","buonanotte","buona notte",
                "ciao","ciao ciao","ciao a presto","va bene ciao","perfetto ciao","ok ciao","grazie a te","a dopo"}){
            assertTrue(phrase,transcript("«"+phrase+"!»").closingReply);
        }
        assertTrue(transcript("Prego, figurati!").closingReply);
        assertTrue(transcript("Grazie a te!").closingReply);
        assertFalse(transcript("Ciao! Dimmi pure.").closingReply);
        assertFalse(transcript("Prego, dimmi pure.").closingReply);
        assertFalse(transcript("A presto, ci vediamo domani.").closingReply);
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();b.begin();
        for(int i=0;i<300;i++)b.append(" ");
        b.append("Ciao");
        assertFalse(b.snapshot(false,false,false,false,false,false,false).closingReply);
    }
    @Test public void explicitWindowsAndDisabledContinue(){
        for(TurnPolicy.UserMode mode:TurnPolicy.UserMode.values()){
            for(int sec:new int[]{4,6,8,10,12,15})
                expect(new TurnPolicy(mode,sec,-1,-1).decide(question(),0),EXPECT_REPLY,sec*1000L,"question");
            TurnPolicy off=new TurnPolicy(mode,-1,0,15);
            expect(off.decide(discursive(),0),COMPLETE,0,mode==ESSENTIAL?"essential_mode":"continue_disabled");
            expect(off.decide(question(),1),EXPECT_REPLY,mode==ESSENTIAL?5000:mode==NATURAL?7000:10000,"question");
            for(int sec:new int[]{2,4,6,8,10})
                expect(new TurnPolicy(mode,-1,sec,-1).decide(discursive(),0),CONTINUE,sec*1000L,"conversational_continue");
        }
        TurnPolicy essentialOverride=new TurnPolicy(ESSENTIAL,-1,4,-1);
        for(int i=0;i<2;i++)expect(essentialOverride.decide(discursive(),i),CONTINUE,4000,"conversational_continue");
        expect(essentialOverride.decide(discursive(),2),COMPLETE,0,"continue_cap");
    }
    @Test public void maxOverrideSetsBothCapsAndExpandsRateLimit(){
        for(TurnPolicy.UserMode mode:TurnPolicy.UserMode.values()){
            for(int cap:new int[]{2,4,6,8,12,15}){
                TurnPolicy q=new TurnPolicy(mode,6,4,cap);
                TurnPolicy c=new TurnPolicy(mode,6,4,cap);
                for(int i=0;i<cap;i++){
                    expect(q.decide(question(),i),EXPECT_REPLY,6000,"question");
                    expect(c.decide(discursive(),i),CONTINUE,4000,"conversational_continue");
                }
                expect(q.decide(question(),cap),COMPLETE,0,"expect_reply_cap");
                expect(c.decide(discursive(),cap),COMPLETE,0,"continue_cap");
                int rate=Math.max(mode==ESSENTIAL?6:mode==NATURAL?8:16,cap);
                long window=mode==ESSENTIAL?60_000L:mode==NATURAL?90_000L:120_000L;
                TurnPolicy alternating=new TurnPolicy(mode,6,4,cap);
                for(int i=0;i<rate;i++){
                    if(i%2==0)expect(alternating.decide(question(),i),EXPECT_REPLY,6000,"question");
                    else expect(alternating.decide(discursive(),i),CONTINUE,4000,"conversational_continue");
                }
                expect(alternating.decide(question(),window-1),COMPLETE,0,"rate_limited");
                expect(alternating.decide(question(),window),EXPECT_REPLY,6000,"question");
            }
        }
    }
    @Test public void invalidOverridesFallBackToPreset(){
        for(int value:new int[]{Integer.MIN_VALUE,-2,1,3,5,7,9,11,13,14,16,Integer.MAX_VALUE}){
            assertEquals(-1,TurnPolicy.sanitizeOverride(value,TurnPolicy.REPLY_CHOICES));
            assertEquals(-1,TurnPolicy.sanitizeOverride(value,TurnPolicy.CONTINUE_CHOICES));
            assertEquals(-1,TurnPolicy.sanitizeOverride(value,TurnPolicy.MAX_CHOICES));
            TurnPolicy p=new TurnPolicy(NATURAL,value,value,value);
            expect(p.decide(question(),0),EXPECT_REPLY,7000,"question");
            for(int i=0;i<3;i++)expect(p.decide(discursive(),i+1),CONTINUE,4000,"conversational_continue");
            expect(p.decide(discursive(),4),COMPLETE,0,"continue_cap");
        }
        assertEquals(-1,TurnPolicy.sanitizeOverride(0,TurnPolicy.REPLY_CHOICES));
        assertEquals(-1,TurnPolicy.sanitizeOverride(0,TurnPolicy.MAX_CHOICES));
        assertEquals(0,TurnPolicy.sanitizeOverride(0,TurnPolicy.CONTINUE_CHOICES));
        assertEquals(12000,TurnPolicy.initial(true).listenWindowMs);
    }
}

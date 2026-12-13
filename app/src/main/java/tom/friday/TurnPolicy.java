package tom.friday;

/** Local, deterministic follow-up policy. One instance per Live session. */
final class TurnPolicy {
    enum UserMode {
        ESSENTIAL, NATURAL, CONTINUOUS;
        static UserMode fromPreference(String value){
            if("essential".equals(value))return ESSENTIAL;
            if("continuous".equals(value))return CONTINUOUS;
            return NATURAL;
        }
        String preference(){return name().toLowerCase(java.util.Locale.ROOT);}
    }
    enum FollowUpMode { COMPLETE, CONTINUE, EXPECT_REPLY }

    static final class TurnSignals {
        final boolean hadMutatingToolVerified,hadStatusToolVerified,hadListToolVerified,hadToolFailure;
        final boolean transcriptPresent,endedWithQuestion,closingReply,emptyTurn,errorOrCancelled;
        final boolean isFollowUp,hadInputSpeech;
        TurnSignals(boolean mutating,boolean status,boolean list,boolean failure,
                boolean present,boolean question,boolean closing,boolean empty,boolean error,
                boolean isFollowUp,boolean hadInputSpeech){
            hadMutatingToolVerified=mutating;hadStatusToolVerified=status;hadListToolVerified=list;
            hadToolFailure=failure;transcriptPresent=present;endedWithQuestion=question;
            closingReply=closing;emptyTurn=empty;errorOrCancelled=error;
            this.isFollowUp=isFollowUp;this.hadInputSpeech=hadInputSpeech;
        }
    }

    static final class Decision {
        final FollowUpMode mode;
        final long listenWindowMs,maxCaptureMs,postPlaybackGuardMs,onsetGraceMs;
        final int vadMode,startWindowFrames,startVoicedFrames,endQuietFrames,leadFrames;
        final boolean playCue;
        final String reason;
        private Decision(FollowUpMode mode,long window,boolean playCue,String reason){
            this.mode=mode;listenWindowMs=window;this.playCue=playCue;this.reason=reason;
            boolean spontaneous=mode==FollowUpMode.CONTINUE;
            vadMode=spontaneous?3:2;
            startWindowFrames=spontaneous?25:15;
            startVoicedFrames=spontaneous?14:10;
            endQuietFrames=spontaneous?70:80;
            leadFrames=spontaneous?30:20;
            maxCaptureMs=spontaneous?12_000:30_000;
            postPlaybackGuardMs=250;
            onsetGraceMs=300;
        }
    }

    // UI and stored preferences share these discrete choices. -1 selects the preset.
    static final int[] REPLY_CHOICES={-1,4,6,8,10,12,15};
    static final int[] CONTINUE_CHOICES={-1,0,2,4,6,8,10};
    static final int[] MAX_CHOICES={-1,2,4,6,8,12,15};

    static int sanitizeOverride(int value,int[] choices){
        for(int choice:choices)if(value==choice)return value;
        return -1;
    }

    private final UserMode userMode;
    private final long[] reopenTimes;
    private final long reopenWindowMs,replyWaitMs,continueWaitMs;
    private final int continueCap,expectReplyCap;
    private int consecutiveContinue,consecutiveExpectReply,oldest,count;

    TurnPolicy(UserMode userMode){this(userMode,-1,-1,-1);}
    TurnPolicy(UserMode userMode,int replyWaitSec,int continueWaitSec,int maxFollowUp){
        if(userMode==null)throw new IllegalArgumentException("user mode");
        this.userMode=userMode;
        replyWaitSec=sanitizeOverride(replyWaitSec,REPLY_CHOICES);
        continueWaitSec=sanitizeOverride(continueWaitSec,CONTINUE_CHOICES);
        maxFollowUp=sanitizeOverride(maxFollowUp,MAX_CHOICES);
        boolean essential=userMode==UserMode.ESSENTIAL,continuous=userMode==UserMode.CONTINUOUS;
        long presetReply=essential?5000:continuous?10000:7000;
        long presetContinue=essential?0:continuous?6000:4000;
        int presetReplyCap=essential?2:continuous?6:4;
        int presetContinueCap=essential?0:continuous?8:3;
        int presetReopenCap=essential?6:continuous?16:8;
        replyWaitMs=replyWaitSec<0?presetReply:replyWaitSec*1000L;
        continueWaitMs=continueWaitSec<0?presetContinue:continueWaitSec*1000L;
        expectReplyCap=maxFollowUp<0?presetReplyCap:maxFollowUp;
        // A positive explicit wait enables CONTINUE even in Essential. Without
        // a max override, use its existing restrictive reply cap (2).
        continueCap=continueWaitMs==0?0:maxFollowUp>=0?maxFollowUp:
                essential?presetReplyCap:presetContinueCap;
        reopenTimes=new long[Math.max(presetReopenCap,maxFollowUp)];
        reopenWindowMs=essential?60_000L:continuous?120_000L:90_000L;
    }

    /** Initial capture uses the reply profile, not a counted microphone reopening. */
    static Decision initial(boolean playCue){
        return new Decision(FollowUpMode.EXPECT_REPLY,12_000,playCue,"initial");
    }
    static Decision complete(String reason){
        return new Decision(FollowUpMode.COMPLETE,0,false,reason);
    }
    private boolean allowReopen(long nowMs){
        while(count>0&&nowMs-reopenTimes[oldest]>=reopenWindowMs){
            oldest=(oldest+1)%reopenTimes.length;count--;
        }
        if(count==reopenTimes.length)return false;
        reopenTimes[(oldest+count)%reopenTimes.length]=nowMs;count++;
        return true;
    }
    Decision decide(TurnSignals s,long nowMs){
        if(s.emptyTurn||s.errorOrCancelled)return complete("empty_or_error");
        if(s.isFollowUp&&!s.hadInputSpeech)return complete("no_input_speech");
        if(!s.transcriptPresent)return complete("missing_transcript");
        if(s.endedWithQuestion){
            if(consecutiveExpectReply>=expectReplyCap)return complete("expect_reply_cap");
            if(!allowReopen(nowMs))return complete("rate_limited");
            consecutiveExpectReply++;
            consecutiveContinue=0;
            return new Decision(FollowUpMode.EXPECT_REPLY,replyWaitMs,false,"question");
        }
        if(s.closingReply)return complete("closing_reply");
        if(s.hadMutatingToolVerified||s.hadStatusToolVerified)return complete("tool_verified");
        if(continueWaitMs==0)return complete(userMode==UserMode.ESSENTIAL?"essential_mode":"continue_disabled");
        if(consecutiveContinue>=continueCap)return complete("continue_cap");
        if(!allowReopen(nowMs))return complete("rate_limited");
        consecutiveContinue++;
        consecutiveExpectReply=0;
        return new Decision(FollowUpMode.CONTINUE,continueWaitMs,false,"conversational_continue");
    }

    static boolean isMutatingTool(String name){
        if(name==null)return false;
        switch(name){
            case "set_volume":case "create_alarm":case "create_recurring_alarm":
            case "edit_alarm":case "enable_alarm":case "disable_alarm":case "delete_alarm":
            case "pause_timer":case "resume_timer":case "delete_timer":
            case "set_brightness":case "set_auto_brightness":case "skip_next_alarm":
            case "snooze_alarm":case "stop_ringing":case "create_timer":
            case "add_time_to_timer":case "reset_timer":case "control_media":case "play_radio":case "open_youtube":return true;
            default:return false;
        }
    }
    static String safeToolName(String name){
        return isMutatingTool(name)||"get_device_status".equals(name)||"get_media_status".equals(name)||"list_events".equals(name)?name:"unknown";
    }

    /** Socket callback and conversation worker share only this bounded, erasable tail.
     * No transcript strings are returned, logged or retained by the policy. */
    static final class TranscriptTail {
        private static final String[] CLOSINGS={"prego","prego figurati","prego di nulla","prego di niente",
                "di nulla","di niente","figurati","a presto","alla prossima","buonanotte","buona notte",
                "ciao","ciao ciao","ciao a presto","va bene ciao","perfetto ciao","ok ciao","grazie a te","a dopo"};
        private static final String[] COURTESY={"serve altro","ti serve altro","le serve altro","c'è altro",
                "ce altro","hai bisogno di altro","hai altre domande","altre domande",
                "posso aiutarti con altro","posso aiutarti con qualcos'altro","posso fare altro",
                "posso fare qualcos'altro","vuoi sapere altro","vuoi sapere qualcos'altro",
                "desideri altro","qualcos'altro","altro"};
        private final char[] tail=new char[256];
        private int head,size;
        private long nonSpace;
        private boolean present,active,hadInputSpeech,truncated;

        synchronized void begin(){clear();active=true;}
        synchronized void clear(){
            java.util.Arrays.fill(tail,'\0');head=size=0;nonSpace=0;
            present=active=hadInputSpeech=truncated=false;
        }
        synchronized void seal(){active=false;}
        synchronized void markInputSpeech(){if(active)hadInputSpeech=true;}
        synchronized void append(String delta){
            if(!active||delta==null)return;
            for(int i=0;i<delta.length();i++){
                char c=delta.charAt(i);
                if(!space(c)){present=true;if(nonSpace<Long.MAX_VALUE)nonSpace++;}
                if(size<tail.length){tail[(head+size)%tail.length]=c;size++;}
                else{tail[head]=c;head=(head+1)%tail.length;truncated=true;}
            }
        }
        synchronized int retainedLength(){return size;}
        synchronized long nonSpaceCount(){return nonSpace;}
        private char at(int i){return tail[(head+i)%tail.length];}
        private static boolean space(char c){return Character.isWhitespace(c)||Character.isSpaceChar(c);}
        private static boolean closingWrapper(char c){
            return c=='"'||c=='\''||c=='\u2019'||c=='\u201d'||c=='\u00bb'||c==')'||c==']'||c=='}';
        }
        private static boolean punctuation(char c){
            int t=Character.getType(c);
            return t==Character.CONNECTOR_PUNCTUATION||t==Character.DASH_PUNCTUATION||
                    t==Character.START_PUNCTUATION||t==Character.END_PUNCTUATION||
                    t==Character.INITIAL_QUOTE_PUNCTUATION||t==Character.FINAL_QUOTE_PUNCTUATION||
                    t==Character.OTHER_PUNCTUATION;
        }
        private boolean question(){
            for(int i=size-1;i>=0;i--){
                char c=at(i);
                if(!space(c)&&!closingWrapper(c))return c=='?';
            }
            return false;
        }
        private static boolean sentenceBoundary(char c){
            return c=='.'||c=='!'||c=='\n'||c==';'||c==':';
        }
        /** Exact bounded comparison; the temporary buffer never escapes this method. */
        private boolean matches(int start,int end,String[] phrases,boolean punctuationAsSpace){
            while(start<end&&(space(at(start))||punctuation(at(start))))start++;
            while(end>start&&(space(at(end-1))||punctuation(at(end-1))))end--;
            char[] normalized=new char[256];
            int length=0;
            boolean gap=false;
            try{
                for(int i=start;i<end;i++){
                    char c=at(i);
                    if(space(c)||(punctuationAsSpace&&punctuation(c))){gap=length>0;continue;}
                    if(gap){normalized[length++]=' ';gap=false;}
                    // Recognize both straight and typographic Italian apostrophes.
                    normalized[length++]=c=='\u2019'?'\'':Character.toLowerCase(c);
                }
                for(String phrase:phrases){
                    if(length!=phrase.length())continue;
                    boolean match=true;
                    for(int i=0;i<length;i++)if(normalized[i]!=phrase.charAt(i)){match=false;break;}
                    if(match)return true;
                }
                return false;
            }finally{java.util.Arrays.fill(normalized,'\0');}
        }
        private boolean courtesyQuestion(){
            int start=0,end=size;
            while(end>0&&(space(at(end-1))||closingWrapper(at(end-1))))end--;
            // question() already established the final question mark.
            for(int i=end-2;i>=0;i--){
                if(sentenceBoundary(at(i))){start=i+1;break;}
            }
            // If the beginning was discarded, only a known sentence boundary is safe.
            if(truncated&&start==0)return false;
            return matches(start,end,COURTESY,false);
        }
        private boolean closing(){
            return present&&!truncated&&nonSpace<=40&&matches(0,size,CLOSINGS,true);
        }
        synchronized TurnSignals snapshot(boolean mutating,boolean status,boolean list,
                boolean failure,boolean empty,boolean error,boolean isFollowUp){
            boolean rawQuestion=present&&question();
            boolean q=rawQuestion&&!courtesyQuestion();
            return new TurnSignals(mutating,status,list,failure,present,q,!rawQuestion&&closing(),
                    empty,error,isFollowUp,hadInputSpeech);
        }
    }
}

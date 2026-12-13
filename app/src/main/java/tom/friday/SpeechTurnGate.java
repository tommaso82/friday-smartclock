package tom.friday;

import java.util.Arrays;

/** Local VAD evidence, not RMS. All durations are in 10 ms PCM frames. */
final class SpeechTurnGate {
    enum Event { WAIT, START, SPEECH, END }
    static final int START_WINDOW=12, START_VOICED=8, END_QUIET=90;
    private final boolean[] recent;
    private final int startVoiced,endQuiet;
    private int pos,voiced,quiet;
    private boolean started,ended;
    SpeechTurnGate(){this(START_WINDOW,START_VOICED,END_QUIET);}
    SpeechTurnGate(int startWindow,int startVoiced,int endQuiet){
        if(startWindow<=0||startVoiced<=0||startVoiced>startWindow||endQuiet<=0)
            throw new IllegalArgumentException("Invalid speech gate");
        recent=new boolean[startWindow];
        this.startVoiced=startVoiced;this.endQuiet=endQuiet;
    }
    Event step(boolean voice){
        if(ended)throw new IllegalStateException("turn ended");
        if(!started){
            if(recent[pos])voiced--;
            recent[pos]=voice;if(voice)voiced++;
            pos=(pos+1)%recent.length;
            if(voiced>=startVoiced){started=true;quiet=0;return Event.START;}
            return Event.WAIT;
        }
        quiet=voice?0:quiet+1;
        if(quiet>=endQuiet){ended=true;return Event.END;}
        return Event.SPEECH;
    }
    boolean started(){return started;}
    boolean onsetInProgress(){return !started&&voiced>0;}
    void reset(){Arrays.fill(recent,false);pos=voiced=quiet=0;started=ended=false;}
}

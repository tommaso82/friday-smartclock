package tom.friday;

/** Friday voice session lifecycle. */
interface VoiceSession {
    interface Listener { void onState(String text); void onEvent(String event, String detail); }
    void run();
    void cancel();
    void cancelFollowUp();
    void finishSpeech();
}

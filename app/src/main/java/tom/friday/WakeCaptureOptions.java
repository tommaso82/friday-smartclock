package tom.friday;

/** Wake profiles only. No fallback or changes to Live. */
final class WakeCaptureOptions {
    static final int LEGACY=0, MONO=1, NATIVE=2;
    static final int LEFT=0, RIGHT=1, MIX=2;
    static int profile(int p){return p>=LEGACY&&p<=NATIVE?p:NATIVE;}
    static int channel(int c){return c>=LEFT&&c<=MIX?c:MIX;}
    static int rate(int p){return p==NATIVE?48000:16000;}
    static int channels(int p){return p==NATIVE?2:1;}
    static String name(int p){return p==LEGACY?"legacy":p==MONO?"mono":"native";}
    static String channelName(int c){return c==LEFT?"left":c==RIGHT?"right":"mix";}
    static String[] labels(){return new String[]{"Legacy 0.4.1 (diagnostica)", "Realtime 16 kHz mono", "Native 48 kHz stereo"};}
    static String[] channelLabels(){return new String[]{"Sinistro (L)", "Destro (R)", "Media L/R"};}
}

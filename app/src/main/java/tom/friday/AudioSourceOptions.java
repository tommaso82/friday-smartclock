package tom.friday;

/** Public Android recording sources only; no privileged hotword/remote-submix source. */
final class AudioSourceOptions {
    static final int DEFAULT=6;
    private static final int[] IDS={6,7,1,9,0};
    private static final String[] LABELS={"6 · VOICE_RECOGNITION (originale)","7 · VOICE_COMMUNICATION (priorità)","1 · MIC","9 · UNPROCESSED","0 · DEFAULT"};
    static int sanitize(int value){for(int id:IDS)if(id==value)return value;return DEFAULT;}
    static int index(int value){int safe=sanitize(value);for(int i=0;i<IDS.length;i++)if(IDS[i]==safe)return i;return 0;}
    static int at(int index){return index>=0&&index<IDS.length?IDS[index]:DEFAULT;}
    static String label(int value){return LABELS[index(value)];}
    static String[] labels(){return LABELS.clone();}
}

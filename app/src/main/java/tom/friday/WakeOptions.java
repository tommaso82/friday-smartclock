package tom.friday;
final class WakeOptions {
    static final int AUTO=0, OFF=1, ON=2;
    static final int DEFAULT_CUE_VOLUME=85;
    static int cueVolume(int value){return value>=1 && value<=100?value:DEFAULT_CUE_VOLUME;}
    static final String[] IDS={"friday","nabu","jarvis"};
    static final String[] LABELS={"Hey Friday","Okay Nabu","Hey Jarvis"};
    static int index(String model){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(model))return i;return 0;}
    static String id(int i){return IDS[i>=0&&i<IDS.length?i:0];}
    static String label(String model){return LABELS[index(model)];}
    static String asset(String model){return "wakeword/"+("jarvis".equals(model)?"hey_jarvis.b64":"nabu".equals(model)?"okay_nabu.tflite":"hey_friday.b64");}
    static int window(String model){return "friday".equals(model)?10:5;}
    static int effect(int value){return value>=AUTO && value<=ON?value:AUTO;}
    static int cutoff(int value){return value>=10 && value<=99?value:0;}
    static float threshold(String model,int percent){
        int value=cutoff(percent);
        return value==0?("jarvis".equals(model)?0.72f:"friday".equals(model)?0.55f:0.85f):value/100f;
    }
    static int remaining(int ignoreWindows){return Math.max(0,-ignoreWindows);}
}

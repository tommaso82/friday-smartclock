package tom.friday;
final class WakeOptions {
    static final String ENGINE_MICRO="micro",ENGINE_OWW="oww";
    static final String[] ENGINE_IDS={ENGINE_OWW,ENGINE_MICRO};
    static final String[] ENGINE_LABELS={"openWakeWord (TFLite · anti-TV)","microWakeWord (25 KB legacy)"};
    static final String[] OWW_IDS={"friday","jarvis"};
    static final String[] OWW_LABELS={"Hey Friday","Hey Jarvis"};
    static String engine(String value){return ENGINE_MICRO.equals(value)?ENGINE_MICRO:ENGINE_OWW;}
    static int engineIndex(String value){return ENGINE_MICRO.equals(value)?1:0;}
    static String engineId(int index){return index==1?ENGINE_MICRO:ENGINE_OWW;}
    static int owwIndex(String model){return "jarvis".equals(model)?1:0;}
    static String owwId(int index){return OWW_IDS[index==1?1:0];}
    static String owwAsset(String model){return "openwakeword/"+("jarvis".equals(model)?"hey_jarvis_v0.1.tflite":"hey_friday.tflite");}
    static String model(String engine,String selected){return ENGINE_MICRO.equals(engine)?id(index(selected)):owwId(owwIndex(selected));}
    static float owwThreshold(int percent){int v=cutoff(percent);return v==0?.50f:v/100f;}
    static int owwPatience(int value){return value>=1&&value<=3?value:2;}
    static String engineLabel(String engine,String selected){return label(model(engine,selected))+(ENGINE_MICRO.equals(engine)?" (MWW)":" (OWW)");}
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

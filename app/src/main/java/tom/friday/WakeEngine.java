package tom.friday;

interface WakeEngine extends AutoCloseable {
    boolean process(short[] frame160,boolean rateValid);
    float lastScore();
    int lastIgnoreWindows();
    boolean resetInPlace();
    String engineName();
    String configSummary();
    boolean ranInferenceOnLastFrame();
    @Override void close();
}

interface WakeEngineFactory {
    WakeEngine create() throws Exception;
}

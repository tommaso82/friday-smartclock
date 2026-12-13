package tom.friday;

import java.util.Locale;
import java.util.function.Consumer;

/** Wall-clock trial schedule; only numeric measurements leave the wake loop. */
final class WakeTrial {
    private final Consumer<String> log;
    private static final String[] PHASES = {"warmup", "silence", "call1", "call2", "call3", "call4", "call5"};
    private final StringBuilder summaries = new StringBuilder();
    private long nextPhase;
    private int phase, frames, inferences, hits, silencedFrames, unknownFrames;
    private int blockFrames, blockPeak, loudestRms, slotPeak, detectedSlots;
    private double blockEnergy;
    private float blockScore = -1, maxScore = -1;
    private boolean completed,verboseLevels=true;
    void setVerboseLevels(boolean enabled){verboseLevels=enabled;}

    WakeTrial(Consumer<String> log) { this.log = log; }

    void start(long now) {
        nextPhase = now + 10000;
        log.accept("begin warmup duration_ms=10000");
    }

    boolean advance(long now) {
        while (!completed && now >= nextPhase) {
            finishBlock();
            String score = maxScore < 0 ? "n/d" : format(maxScore);
            log.accept("end " + PHASES[phase] + " frames=" + frames + " inferences=" + inferences
                + " max_mean=" + score + " max_rms100=" + loudestRms + " peak=" + slotPeak
                + " detections=" + hits + " silenced_frames=" + silencedFrames + " unknown_policy_frames=" + unknownFrames);
            if (phase > 0) {
                if (summaries.length() > 0) summaries.append(", ");
                summaries.append(phase == 1 ? "silenzio" : String.valueOf(phase - 1)).append("=").append(score);
                if (phase > 1 && hits > 0) detectedSlots++;
            }
            if (++phase == PHASES.length) {
                completed = true;
            } else {
                nextPhase += 5000;
                frames = inferences = hits = silencedFrames = unknownFrames = loudestRms = slotPeak = 0;
                maxScore = -1;
                log.accept("begin " + PHASES[phase] + " duration_ms=5000");
            }
        }
        return completed;
    }

    void frame(short[] samples, float score, boolean detected, String silenced, int factor) {
        frames++;
        if ("true".equals(silenced)) silencedFrames++;
        if ("unknown".equals(silenced)) unknownFrames++;
        if (detected) hits++;
        if (score >= 0) {
            inferences++;
            maxScore = Math.max(maxScore, score);
            blockScore = Math.max(blockScore, score);
        }
        for (short sample : samples) {
            blockEnergy += (double) sample * sample;
            blockPeak = Math.max(blockPeak, Math.abs((int) sample));
        }
        if (++blockFrames == 10) {
            if(verboseLevels)log.accept("level " + PHASES[phase] + " rms100=" + blockRms() + " peak=" + blockPeak
                + " max_mean=" + (blockScore < 0 ? "n/d" : format(blockScore))
                + " decim=" + factor + " silenced=" + silenced);
            finishBlock();
        }
    }

    private int blockRms() {
        return (int) Math.round(Math.sqrt(blockEnergy / (160.0 * blockFrames)));
    }

    private void finishBlock() {
        if (blockFrames == 0) return;
        if (blockFrames == 10) loudestRms = Math.max(loudestRms, blockRms());
        slotPeak = Math.max(slotPeak, blockPeak);
        blockFrames = blockPeak = 0;
        blockEnergy = 0;
        blockScore = -1;
    }

    String result() {
        return completed ? "Finestre attivate " + detectedSlots + "/5 · massimi " + summaries
                         : "Prova interrotta (arresto o microfono disattivato)";
    }

    private static String format(float value) { return String.format(Locale.ROOT, "%.4f", value); }
}

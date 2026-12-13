package tom.friday;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class WakeTrialTest {
    @Test public void capturesActualHitsAndMaximumMeanIncludingDetectionFrame() {
        ArrayList<String> log = new ArrayList<>();
        WakeTrial trial = new WakeTrial(log::add);
        trial.start(1200);
        short[] frame = new short[160];
        Arrays.fill(frame, (short) -320);
        assertFalse(trial.advance(11200)); // silence
        trial.frame(frame, .12f, false, "false", 1);
        assertFalse(trial.advance(16200)); // first prompt
        for (int i=0;i<9;i++) trial.frame(frame, -1, false, "false", 1);
        trial.frame(frame, .71f, true, "false", 1);
        assertTrue(trial.advance(41200));
        assertTrue(trial.result().contains("1/5"));
        assertTrue(trial.result().contains("silenzio=0.1200, 1=0.7100, 2=n/d"));
        assertTrue(log.stream().anyMatch(s -> s.contains("end call1 frames=10 inferences=1 max_mean=0.7100 max_rms100=320 peak=320 detections=1")));
    }
    @Test public void interruptedTrialIsNotReportedAsCompleted() {
        WakeTrial trial = new WakeTrial(line -> {});
        trial.start(0);
        assertFalse(trial.advance(9000));
        assertTrue(trial.result().contains("interrotta"));
    }
}

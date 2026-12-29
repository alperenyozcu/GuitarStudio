package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Noise gate: silences the hum of the guitar/amp while you are not playing.
 *
 * Two things keep it from "chattering" (opening and closing on the hum by itself):
 *   - the detector listens through a high-pass filter, so mains hum (50/100 Hz) alone
 *     can't open the gate; the sound itself is not filtered;
 *   - hysteresis: it opens at the threshold but closes only HYSTERESIS_DB below it, so a
 *     note that fades out around the threshold doesn't flutter.
 */
final class NoiseGate extends BuiltInPlugin {

    private static final double HOLD_MS = 30;
    private static final double HYSTERESIS_DB = 6;
    private static final double DETECTOR_HZ = 160;

    private final Param threshold = add("threshold", "Eşik", -90, -10, -55, "dB");
    private final Param release = addLog("release", "Kapanma", 5, 500, 80, "ms");

    private final Dsp.Bq[] detL = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] detR = {new Dsp.Bq(), new Dsp.Bq()};
    private double level;   // detector envelope
    private double gain;    // 0 = closed, 1 = open
    private boolean open;
    private int holdLeft;

    NoiseGate() {
        super("noisegate", "Gürültü kapısı");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        for (int i = 0; i < 2; i++) {
            detL[i].highPass(sr, DETECTOR_HZ, 0.7071).reset();
            detR[i].highPass(sr, DETECTOR_HZ, 0.7071).reset();
        }
        level = 0;
        gain = 0;
        open = false;
        holdLeft = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double thrOpen = Math.pow(10, threshold.get() / 20.0);
        double thrClose = Math.pow(10, (threshold.get() - HYSTERESIS_DB) / 20.0);
        double envRel = Math.exp(-1.0 / (0.010 * sr));
        double attack = 1 - Math.exp(-1.0 / (0.001 * sr));
        double close = 1 - Math.exp(-1.0 / (release.get() / 1000.0 * sr));
        int hold = (int) (HOLD_MS / 1000.0 * sr);

        for (int i = 0; i < n; i++) {
            double dl = detL[1].run(detL[0].run(l[i]));
            double dr = detR[1].run(detR[0].run(r[i]));
            double peak = Math.max(Math.abs(dl), Math.abs(dr));
            level = peak > level ? peak : level * envRel;
            if (level > thrOpen) open = true;
            else if (level < thrClose) open = false;
            if (open) holdLeft = hold;
            else if (holdLeft > 0) holdLeft--;
            double target = holdLeft > 0 ? 1 : 0;
            gain += (target - gain) * (target > gain ? attack : close);
            l[i] *= (float) gain;
            r[i] *= (float) gain;
        }
        if (level < 1e-20) level = 0;
    }
}

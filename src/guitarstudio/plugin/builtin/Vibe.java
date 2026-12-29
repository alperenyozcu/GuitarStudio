package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Vibe: the throbbing, watery swirl of the late 60s. In the original a lamp flickers in front
 * of four light sensors that steer four phase stages; the stages are not equal and the lamp
 * glows up fast and fades slowly, which gives the uneven "pulse" a phaser does not have.
 * "Karışım" at the middle: chorus-like; at the top: only the wobbling copy (vibrato).
 */
final class Vibe extends BuiltInPlugin {

    private static final double[] STAGE_FREQ = {90, 240, 680, 1800};   // the unequal stages

    private final Param rate = addLog("rate", "Hız", 0.3f, 10f, 2f, "Hz");
    private final Param intensity = add("intensity", "Yoğunluk", 0, 100, 70, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 50, "%");

    private final double[][] x1 = new double[2][4], y1 = new double[2][4];
    private double phase, lamp;

    Vibe() {
        super("vibe", "Vibe");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        for (int c = 0; c < 2; c++) { java.util.Arrays.fill(x1[c], 0); java.util.Arrays.fill(y1[c], 0); }
        phase = lamp = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate(), inc = 2 * Math.PI * rate.get() / sr;
        double d = intensity.get() / 100.0, wet = mix.get() / 100.0;
        double rise = 1 - Math.exp(-1 / (0.004 * sr)), fall = 1 - Math.exp(-1 / (0.03 * sr));
        for (int i = 0; i < n; i++) {
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            double target = 0.5 + 0.5 * Math.sin(phase);
            lamp += (target - lamp) * (target > lamp ? rise : fall);   // bulb: fast on, slow off
            double sweep = Math.pow(4, (lamp - 0.5) * 2 * d);           // the sensors: ×¼ .. ×4
            l[i] = (float) run(0, l[i], sweep, sr, wet);
            r[i] = (float) run(1, r[i], sweep, sr, wet);
        }
    }

    private double run(int ch, double x, double sweep, double sr, double wet) {
        double y = x;
        for (int s = 0; s < 4; s++) {
            double f = Math.min(sr * 0.45, STAGE_FREQ[s] * sweep);
            double t = Math.tan(Math.PI * f / sr), c = (t - 1) / (t + 1);
            double o = c * y + x1[ch][s] - c * y1[ch][s];
            x1[ch][s] = y;
            y1[ch][s] = Math.abs(o) < 1e-25 ? 0 : o;
            y = o;
        }
        return x * (1 - wet) + y * wet;
    }
}

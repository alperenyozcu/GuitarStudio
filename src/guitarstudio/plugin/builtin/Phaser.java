package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Four-stage phaser: notches that sweep up and down, the swirl of 70s funk and rock. */
final class Phaser extends BuiltInPlugin {

    private static final int STAGES = 4;

    private final Param rate = addLog("rate", "Hız", 0.05f, 5f, 0.5f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 70, "%");
    private final Param feedback = add("feedback", "Geri besleme", 0, 90, 40, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 100, "%");

    private final double[][] x1 = new double[2][STAGES], y1 = new double[2][STAGES];
    private final double[] last = new double[2];
    private double phase;

    Phaser() {
        super("phaser", "Phaser");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        for (int c = 0; c < 2; c++) {
            java.util.Arrays.fill(x1[c], 0);
            java.util.Arrays.fill(y1[c], 0);
            last[c] = 0;
        }
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate(), inc = 2 * Math.PI * rate.get() / sr;
        double d = depth.get() / 100.0, fb = feedback.get() / 100.0, wet = mix.get() / 100.0;
        for (int i = 0; i < n; i++) {
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            l[i] = (float) run(0, l[i], phase, sr, d, fb, wet);
            r[i] = (float) run(1, r[i], phase + Math.PI / 2, sr, d, fb, wet); // right a quarter turn later: wider
        }
    }

    private double run(int ch, double x, double ph, double sr, double d, double fb, double wet) {
        double lfo = 0.5 + 0.5 * Math.sin(ph);
        double f = 300 * Math.pow(8, lfo * d);                  // 300 Hz .. 2.4 kHz
        double t = Math.tan(Math.PI * f / sr), a = (t - 1) / (t + 1);
        double y = x + last[ch] * fb;
        for (int s = 0; s < STAGES; s++) {                       // first-order all-pass stages
            double o = a * y + x1[ch][s] - a * y1[ch][s];
            x1[ch][s] = y;
            y1[ch][s] = Math.abs(o) < 1e-25 ? 0 : o;
            y = o;
        }
        last[ch] = y;
        return x * (1 - wet * 0.5) + y * wet * 0.5; // 100% = dry and phased half and half: deepest notches
    }
}

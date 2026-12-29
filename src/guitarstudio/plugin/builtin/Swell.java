package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Auto swell ("slow gear"): every note that starts after a pause fades in instead of being
 * picked, like turning up the guitar's volume knob with the little finger. Violin-like
 * sounds, great with delay and reverb behind it.
 */
final class Swell extends BuiltInPlugin {

    private final Param threshold = add("threshold", "Hassasiyet", -70, -20, -48, "dB");
    private final Param rise = addLog("rise", "Yükselme", 50, 2000, 450, "ms");

    private double env, gain;
    private boolean quiet = true;

    Swell() {
        super("swell", "Swell");
    }

    @Override protected void onPrepare(double sr, int maxBlock) { env = 0; gain = 0; quiet = true; }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double thr = Dsp.gain(threshold.get());
        double att = 1 - Math.exp(-1 / (0.002 * sr)), rel = 1 - Math.exp(-1 / (0.08 * sr));
        double up = 1 / (rise.get() / 1000 * sr);
        for (int i = 0; i < n; i++) {
            double a = Math.max(Math.abs(l[i]), Math.abs(r[i]));
            env += (a - env) * (a > env ? att : rel);
            if (env < thr * 0.5) quiet = true;               // a pause: the next note swells again
            else if (quiet && env > thr) { quiet = false; gain = 0; }
            if (!quiet) gain = Math.min(1, gain + up);
            double g = gain * gain;                           // slow start, like a hand on the knob
            l[i] *= g;
            r[i] *= g;
        }
    }
}

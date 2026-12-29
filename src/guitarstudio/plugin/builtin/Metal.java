package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * High-gain metal distortion: tight lows (bass cut before the clipping), two hard clipping
 * stages for a dense, saturated wall of sound, and an EQ with a movable middle after it,
 * like the metal boxes with a parametric mid.
 */
final class Metal extends ChannelPedal implements Dsp.Curve {

    private final Param gain = add("gain", "Gain", 0, 10, 7, "");
    private final Param low = add("low", "Bas", -12, 12, 3, "dB");
    private final Param mid = add("mid", "Orta", -12, 12, -3, "dB");
    private final Param midFreq = addLog("midfreq", "Orta frek.", 200, 3000, 800, "Hz");
    private final Param high = add("high", "Tiz", -12, 12, 2, "dB");
    private final Param level = add("level", "Seviye", 0, 10, 5, "");

    private final Dsp.Bq[] tight = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] between = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] eqLow = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] eqMid = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] eqHigh = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] fizz = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Oversampler[] os = {new Dsp.Oversampler(), new Dsp.Oversampler()};
    private double g1, g2, out;

    Metal() {
        super("metal", "Metal");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) {
            tight[c].reset(); between[c].reset(); eqLow[c].reset(); eqMid[c].reset(); eqHigh[c].reset(); fizz[c].reset();
            os[c].prepare(sr);
        }
    }

    @Override
    protected void update(double sr) {
        double g = Dsp.unit(gain.get());
        g1 = 3 + 120 * g * g;
        g2 = 2 + 8 * g;
        for (int c = 0; c < 2; c++) {
            tight[c].highPass(sr, 160, 0.8);
            between[c].lowPass(sr, 6000, 0.7);
            eqLow[c].lowShelf(sr, 120, low.get());
            eqMid[c].peak(sr, midFreq.get(), 0.9, mid.get());
            eqHigh[c].highShelf(sr, 3000, high.get());
            fizz[c].lowPass(sr, 7500, 0.7);
        }
        out = 0.3 * Dsp.gain(-12 + level.get() * 2.4);
    }

    @Override public double shape(double v) { return Math.max(-1, Math.min(1, v * 1.5)) * 0.6 + Dsp.soft(v) * 0.4; }

    @Override
    protected double sample(int ch, double x) {
        double y = os[ch].run(tight[ch].run(x) * g1, this);
        y = Dsp.soft(between[ch].run(y) * g2);
        y = eqHigh[ch].run(eqMid[ch].run(eqLow[ch].run(y)));
        return fizz[ch].run(y) * out;
    }
}

package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * "Transparent" overdrive, like the famous gold boxes: the clean signal is kept and blended
 * with the clipped one, so the guitar still sounds like itself, just bigger and pushed.
 * The more gain, the less clean is mixed in.
 */
final class CleanDrive extends ChannelPedal implements Dsp.Curve {

    private final Param gain = add("gain", "Gain", 0, 10, 3, "");
    private final Param treble = add("treble", "Tiz", -10, 10, 0, "dB");
    private final Param output = add("output", "Çıkış", 0, 10, 6, "");

    private final Dsp.Bq[] pre = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] body = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] tilt = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Oversampler[] os = {new Dsp.Oversampler(), new Dsp.Oversampler()};
    private double g, clean, out;

    CleanDrive() {
        super("cleandrive", "Şeffaf Drive");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) { pre[c].reset(); body[c].reset(); tilt[c].reset(); os[c].prepare(sr); }
    }

    @Override
    protected void update(double sr) {
        double u = Dsp.unit(gain.get());
        g = 1.5 + 40 * u * u;
        clean = 0.9 * (1 - u * 0.75);
        for (int c = 0; c < 2; c++) {
            pre[c].highPass(sr, 80, 0.7);
            body[c].peak(sr, 1000, 0.6, 3);       // a gentle mid lift, not a hump
            tilt[c].highShelf(sr, 1800, treble.get());
        }
        out = Dsp.gain(-22 + output.get() * 3);
    }

    @Override public double shape(double v) { return Dsp.soft(v * 0.8) * 1.1; } // germanium diodes: soft

    @Override
    protected double sample(int ch, double x) {
        double driven = os[ch].run(body[ch].run(pre[ch].run(x)) * g, this) * 0.6;
        return tilt[ch].run(x * clean + driven) * out;
    }
}

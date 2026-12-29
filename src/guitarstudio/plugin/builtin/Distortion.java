package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Hard distortion (rat / orange box style): lots of gain, harder clipping, a tone filter after it. */
final class Distortion extends ChannelPedal implements Dsp.Curve {

    private final Param drive = add("drive", "Gain", 0, 10, 6, "");
    private final Param tone = add("tone", "Ton", 0, 10, 5, "");
    private final Param level = add("level", "Seviye", 0, 10, 5, "");

    private final Dsp.Bq[] pre = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] post1 = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] post2 = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Oversampler[] os = {new Dsp.Oversampler(), new Dsp.Oversampler()};
    private double gain, out;

    Distortion() {
        super("distortion", "Distortion");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) { pre[c].reset(); post1[c].reset(); post2[c].reset(); os[c].prepare(sr); }
    }

    @Override
    protected void update(double sr) {
        double d = Dsp.unit(drive.get());
        gain = 2 + 600 * d * d;
        double f = 1200 * Math.pow(7.5, Dsp.unit(tone.get()));   // 1.2 .. 9 kHz
        for (int c = 0; c < 2; c++) {
            pre[c].highPass(sr, 90, 0.7);
            post1[c].lowPass(sr, f, 0.7);
            post2[c].peak(sr, 900, 0.8, 2);
        }
        out = 0.35 * Dsp.gain(-15 + level.get() * 3);
    }

    /** Sharper knee than tanh: sounds harder, like silicon diodes to ground. */
    @Override public double shape(double v) { return v / Math.sqrt(Math.sqrt(1 + v * v * v * v)); }

    @Override
    protected double sample(int ch, double x) {
        double y = os[ch].run(pre[ch].run(x) * gain, this);
        return post2[ch].run(post1[ch].run(y)) * out;
    }
}

package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Big, woolly fuzz with two clipping stages. Its tone knob blends a low-pass and a high-pass,
 * which scoops the mids in the middle position, like the famous muffy fuzz boxes.
 */
final class Fuzz extends ChannelPedal implements Dsp.Curve {

    private static final double BIAS = 0.25; // uneven clipping: adds the "spitty" even harmonics

    private final Param sustain = add("sustain", "Sustain", 0, 10, 7, "");
    private final Param tone = add("tone", "Ton", 0, 10, 5, "");
    private final Param level = add("level", "Seviye", 0, 10, 5, "");

    private final Dsp.Bq[] pre = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.OnePole[] lp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.OnePole[] hp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.OnePole[] dc = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.Oversampler[] os = {new Dsp.Oversampler(), new Dsp.Oversampler()};
    private double g1, g2, t, out;

    Fuzz() {
        super("fuzz", "Fuzz");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) { pre[c].reset(); lp[c].reset(); hp[c].reset(); dc[c].reset(); os[c].prepare(sr); }
    }

    @Override
    protected void update(double sr) {
        double s = Dsp.unit(sustain.get());
        g1 = 4 + 60 * s;
        g2 = 3 + 20 * s;
        t = Dsp.unit(tone.get());
        for (int c = 0; c < 2; c++) {
            pre[c].highPass(sr, 110, 0.7);
            lp[c].cutoff(sr, 700);
            hp[c].cutoff(sr, 1600);
            dc[c].cutoff(sr, 15);
        }
        out = 0.5 * Dsp.gain(-15 + level.get() * 3);
    }

    @Override
    public double shape(double v) {
        double a = Dsp.soft(v * g1 + BIAS) - Dsp.soft(BIAS);
        return Dsp.soft(a * g2);
    }

    @Override
    protected double sample(int ch, double x) {
        double y = dc[ch].high(os[ch].run(pre[ch].run(x), this));
        return (lp[ch].low(y) * (1 - t) + hp[ch].high(y) * t * 1.4) * out;
    }
}

package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Tube amp head: two preamp stages (soft, slightly uneven clipping like triodes), the usual
 * Bass/Middle/Treble tone stack, Presence and Master. Low gain gives a clean amp, middle
 * gain a crunchy "plexi", full gain a modern high-gain lead. Put a cabinet after it.
 * Knobs 0..10, 5 = flat for the tone controls.
 */
final class Amp extends ChannelPedal implements Dsp.Curve {

    private final Param drive = add("gain", "Gain", 0, 10, 5, "");
    private final Param bass = add("bass", "Bas", 0, 10, 5, "");
    private final Param mid = add("mid", "Orta", 0, 10, 5, "");
    private final Param treble = add("treble", "Tiz", 0, 10, 5, "");
    private final Param presence = add("presence", "Presence", 0, 10, 5, "");
    private final Param master = add("master", "Master", 0, 10, 6, "");

    private final Dsp.Bq[] tight = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] bright = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] low = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] middle = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] high = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] pres = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.OnePole[] couple = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.Oversampler[] os = {new Dsp.Oversampler(), new Dsp.Oversampler()};
    private int curveChannel;
    private double g1, g2, out;

    Amp() {
        super("amp", "Amfi");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) {
            tight[c].reset(); bright[c].reset(); low[c].reset(); middle[c].reset(); high[c].reset(); pres[c].reset();
            couple[c].reset();
            os[c].prepare(sr);
        }
    }

    @Override
    protected void update(double sr) {
        double d = Dsp.unit(drive.get());
        g1 = 1 + 59 * d * d;
        g2 = 1 + 14 * d;
        for (int c = 0; c < 2; c++) {
            tight[c].highPass(sr, 70 + 60 * d, 0.7);              // more gain, tighter lows (less mud)
            bright[c].highShelf(sr, 2500, 4 * (1 - d));          // bright cap: matters at low gain
            low[c].lowShelf(sr, 120, (bass.get() - 5) * 2.4);
            middle[c].peak(sr, 700, 0.8, (mid.get() - 5) * 2.4);
            high[c].highShelf(sr, 2800, (treble.get() - 5) * 2.4);
            pres[c].highShelf(sr, 5000, (presence.get() - 5) * 1.6);
            couple[c].cutoff(sr, 30);
        }
        // master 6 = -6 dB; more gain is also more level, so it is evened out a little
        // (a high-gain tone and a clean tone come out about equally loud)
        out = Dsp.gain(-30 + master.get() * 4 - 10 * d);
    }

    @Override
    public double shape(double v) {
        // stage 1, a coupling capacitor (removes the offset of the uneven clip), stage 2
        double a = Dsp.soft(v * g1 + 0.2) - Dsp.soft(0.2);
        a = couple[curveChannel].high(a);
        return Dsp.soft(a * g2) * 0.9;
    }

    @Override
    protected double sample(int ch, double x) {
        curveChannel = ch;
        double y = os[ch].run(bright[ch].run(tight[ch].run(x)), this);
        y = pres[ch].run(high[ch].run(middle[ch].run(low[ch].run(y))));
        return Dsp.soft(y * 1.2) * out;                          // a little power-amp squash
    }
}

package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Green "screamer" style overdrive. As in the classic circuit only the part of the signal above
 * about 720 Hz is clipped and added to the clean sound, which gives the famous mid hump and
 * keeps the low end tight. Knobs 0..10 like the real pedal.
 */
final class Overdrive extends ChannelPedal implements Dsp.Curve {

    private final Param drive = add("drive", "Drive", 0, 10, 4, "");
    private final Param tone = add("tone", "Ton", 0, 10, 5, "");
    private final Param level = add("level", "Seviye", 0, 10, 6, "");

    private final Dsp.OnePole[] hp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.OnePole[] lp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.Oversampler[] os = {new Dsp.Oversampler(), new Dsp.Oversampler()};
    private double gain, out;

    Overdrive() {
        super("overdrive", "Overdrive");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) { hp[c].reset(); lp[c].reset(); os[c].prepare(sr); }
    }

    @Override
    protected void update(double sr) {
        double d = Dsp.unit(drive.get());
        gain = 1 + 117 * Math.pow(d, 1.6);                // about 0..41 dB, as in the original
        for (int c = 0; c < 2; c++) {
            hp[c].cutoff(sr, 720);
            lp[c].cutoff(sr, 700 * Math.pow(10, Dsp.unit(tone.get())));  // 700 Hz .. 7 kHz
        }
        out = Dsp.gain(-24 + level.get() * 3);           // 6 = -6 dB, 10 = +6 dB
    }

    @Override public double shape(double v) { return Dsp.soft(v / 0.5) * 0.5; } // two diodes

    @Override
    protected double sample(int ch, double x) {
        double clipped = os[ch].run(hp[ch].high(x) * gain, this);
        return lp[ch].low(x + clipped) * out;
    }
}

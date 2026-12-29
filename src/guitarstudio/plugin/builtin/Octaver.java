package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Analog-style octave pedal. One octave down: a flip-flop changes sign at every second zero
 * crossing of the (low-passed) note, and the note is multiplied by it, which halves its
 * frequency, like the classic analog octavers. One octave up: full-wave rectifying (taking the
 * absolute value) doubles the frequency, the trick of the 60s octave fuzzes.
 * Like the real ones it tracks single notes best; chords get messy.
 */
final class Octaver extends ChannelPedal {

    private final Param sub = add("sub", "Alt oktav", 0, 100, 70, "%");
    private final Param up = add("up", "Üst oktav", 0, 100, 0, "%");
    private final Param dry = add("dry", "Temiz", 0, 100, 80, "%");

    private final Dsp.Bq[] track = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] subLp = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.OnePole[] upHp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.OnePole[] env = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final double[] last = new double[2];
    private final int[] crossings = new int[2];
    private final double[] sign = {1, 1};
    private double gSub, gUp, gDry;

    Octaver() {
        super("octave", "Octave");
    }

    @Override
    protected void reset(double sr) {
        for (int c = 0; c < 2; c++) {
            track[c].lowPass(sr, 500, 0.7); track[c].reset();
            subLp[c].lowPass(sr, 900, 0.7); subLp[c].reset();
            upHp[c].cutoff(sr, 120); upHp[c].reset();
            env[c].cutoff(sr, 30); env[c].reset();
            last[c] = 0; crossings[c] = 0; sign[c] = 1;
        }
    }

    @Override
    protected void update(double sr) {
        gSub = sub.get() / 100.0 * 1.4;
        gUp = up.get() / 100.0 * 1.6;
        gDry = dry.get() / 100.0;
    }

    @Override
    protected double sample(int ch, double x) {
        double t = track[ch].run(x);
        if ((t >= 0) != (last[ch] >= 0) && ++crossings[ch] % 2 == 0) sign[ch] = -sign[ch]; // flip-flop
        last[ch] = t;
        double down = subLp[ch].run(t * sign[ch]);
        double e = env[ch].low(Math.abs(x));
        double octUp = upHp[ch].high(Math.abs(x)) * (e > 1e-4 ? 1 : 0);
        return x * gDry + down * gSub + octUp * gUp;
    }
}

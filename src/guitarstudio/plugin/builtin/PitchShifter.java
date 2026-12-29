package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Pitch shifter / harmonizer: plays what you play higher or lower by any interval.
 *
 * The classic "two read heads" method: a delay line is read faster (higher) or slower (lower)
 * than it is written. A head that runs out of room jumps back by one window; to hide the jump
 * there are two heads half a window apart and the sound cross-fades between them, always
 * listening to the one far from its jump.
 */
final class PitchShifter extends BuiltInPlugin {

    private static final double WINDOW_MS = 45;

    private final Param semis = add("semis", "Yarım ton", -12, 12, 7, "st");
    private final Param fine = add("fine", "İnce", -50, 50, 0, "cent");
    private final Param mix = add("mix", "Karışım", 0, 100, 50, "%");

    private final Dsp.Line lineL = new Dsp.Line(), lineR = new Dsp.Line();
    private double window, phase;

    PitchShifter() {
        super("pitch", "Pitch Shifter");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        window = sr * WINDOW_MS / 1000.0;
        lineL.prepare((int) window + 8);
        lineR.prepare((int) window + 8);
        phase = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double ratio = Math.pow(2, (semis.get() + fine.get() / 100.0) / 12.0);
        double step = (1 - ratio) / window; // how fast the delay changes, in windows per sample
        double wet = mix.get() / 100.0, dry = 1 - wet;
        for (int i = 0; i < n; i++) {
            lineL.write(l[i]);
            lineR.write(r[i]);
            phase += step;
            phase -= Math.floor(phase);
            double p2 = phase + 0.5;
            if (p2 >= 1) p2 -= 1;
            double d1 = 2 + phase * window, d2 = 2 + p2 * window;
            // sin² cross-fade: each head is silent where it jumps (0 and 1), and g1 + g2 = 1
            double s1 = Math.sin(Math.PI * phase), s2 = Math.sin(Math.PI * p2);
            double g1 = s1 * s1, g2 = s2 * s2;
            double outL = lineL.read(d1) * g1 + lineL.read(d2) * g2;
            double outR = lineR.read(d1) * g1 + lineR.read(d2) * g2;
            l[i] = (float) (l[i] * dry + outL * wet);
            r[i] = (float) (r[i] * dry + outR * wet);
        }
    }
}

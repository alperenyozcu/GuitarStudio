package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Ring modulator: multiplies the guitar with a sine wave. Out come the sum and the difference
 * of the frequencies instead of the notes: bell-like, robotic, out-of-tune sounds.
 */
final class RingMod extends BuiltInPlugin {

    private final Param freq = addLog("freq", "Frekans", 20, 2000, 220, "Hz");
    private final Param lfo = add("lfo", "Gezinme", 0, 100, 0, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 70, "%");

    private double phase, lfoPhase;

    RingMod() {
        super("ringmod", "Ring Mod");
    }

    @Override protected void onPrepare(double sr, int maxBlock) { phase = lfoPhase = 0; }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate(), wet = mix.get() / 100.0, sweep = lfo.get() / 100.0;
        for (int i = 0; i < n; i++) {
            lfoPhase += 2 * Math.PI * 0.3 / sr;
            if (lfoPhase > 2 * Math.PI) lfoPhase -= 2 * Math.PI;
            double f = freq.get() * Math.pow(2, sweep * Math.sin(lfoPhase)); // ± one octave slowly
            phase += 2 * Math.PI * f / sr;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            double c = Math.sin(phase);
            l[i] = (float) (l[i] * (1 - wet) + l[i] * c * wet);
            r[i] = (float) (r[i] * (1 - wet) + r[i] * c * wet);
        }
    }
}

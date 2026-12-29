package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Tremolo: the level goes up and down, like the vibrato channel of old combo amps. */
final class Tremolo extends BuiltInPlugin {

    private final Param rate = addLog("rate", "Hız", 1f, 12f, 5f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 50, "%");
    private final Param shape = add("shape", "Sertlik", 0, 100, 0, "%");

    private double phase;

    Tremolo() {
        super("tremolo", "Tremolo");
    }

    @Override protected void onPrepare(double sr, int maxBlock) { phase = 0; }

    @Override
    public void process(float[] l, float[] r, int n) {
        double inc = 2 * Math.PI * rate.get() / sampleRate(), d = depth.get() / 100.0;
        double k = 1 + shape.get() / 100.0 * 9, norm = Math.tanh(k); // harder = closer to a square wave
        for (int i = 0; i < n; i++) {
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            double w = Math.tanh(Math.sin(phase) * k) / norm;
            float g = (float) (1 - d * (0.5 + 0.5 * w));
            l[i] *= g;
            r[i] *= g;
        }
    }
}

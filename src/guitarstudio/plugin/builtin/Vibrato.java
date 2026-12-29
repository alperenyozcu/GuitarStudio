package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Vibrato: the pitch wavers up and down, like a singer's vibrato or a whammy bar shaken gently.
 * It is a chorus without the dry sound: only the delayed copy, whose delay a sine wave moves.
 */
final class Vibrato extends BuiltInPlugin {

    private static final double BASE_MS = 5, MAX_DEPTH_MS = 4;

    private final Param rate = addLog("rate", "Hız", 0.5f, 10f, 5f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 40, "%");

    private final Dsp.Line lineL = new Dsp.Line(), lineR = new Dsp.Line();
    private double phase;

    Vibrato() {
        super("vibrato", "Vibrato");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        int size = (int) (sr * (BASE_MS + MAX_DEPTH_MS + 2) / 1000) + 4;
        lineL.prepare(size);
        lineR.prepare(size);
        phase = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate(), inc = 2 * Math.PI * rate.get() / sr;
        double base = BASE_MS * sr / 1000, dep = depth.get() / 100.0 * MAX_DEPTH_MS * sr / 1000 / 2;
        for (int i = 0; i < n; i++) {
            lineL.write(l[i]);
            lineR.write(r[i]);
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            double d = base + dep * (1 + Math.sin(phase));
            l[i] = (float) lineL.read(d);
            r[i] = (float) lineR.read(d);
        }
    }
}

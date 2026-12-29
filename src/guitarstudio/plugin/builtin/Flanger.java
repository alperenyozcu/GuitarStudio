package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Flanger: a very short, sweeping delay mixed with the dry sound. The "jet plane" whoosh. */
final class Flanger extends BuiltInPlugin {

    private final Param rate = addLog("rate", "Hız", 0.05f, 5f, 0.25f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 70, "%");
    private final Param feedback = add("feedback", "Geri besleme", -90, 90, 50, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 50, "%");

    private float[][] buf = new float[2][1];
    private int write;
    private double phase;

    Flanger() {
        super("flanger", "Flanger");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        buf = new float[2][(int) (sr * 0.02) + 4]; // 20 ms
        write = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        int size = buf[0].length;
        if (size < 8) return;
        double sr = sampleRate(), inc = 2 * Math.PI * rate.get() / sr;
        double d = depth.get() / 100.0, fb = feedback.get() / 100.0, wet = mix.get() / 100.0;
        double minD = 0.0004 * sr, range = 0.004 * sr * d;
        for (int i = 0; i < n; i++) {
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            l[i] = (float) run(0, l[i], minD + range * (0.5 + 0.5 * Math.sin(phase)), fb, wet, size);
            r[i] = (float) run(1, r[i], minD + range * (0.5 + 0.5 * Math.sin(phase + Math.PI / 2)), fb, wet, size);
            if (++write == size) write = 0;
        }
    }

    private double run(int ch, double x, double delay, double fb, double wet, int size) {
        float[] b = buf[ch];
        double pos = write - delay;
        if (pos < 0) pos += size;
        int i0 = (int) pos, i1 = i0 + 1 == size ? 0 : i0 + 1;
        double frac = pos - i0;
        double dl = b[i0] + (b[i1] - b[i0]) * frac;
        double in = x + dl * fb;
        b[write] = (float) (Math.abs(in) < 1e-25 ? 0 : Math.max(-4, Math.min(4, in)));
        return x * (1 - wet * 0.5) + dl * wet * 0.7;
    }
}

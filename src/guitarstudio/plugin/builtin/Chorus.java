package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Chorus: a short delay whose length is moved by a slow sine wave, left and right out of phase. */
final class Chorus extends BuiltInPlugin {

    private static final double BASE_MS = 12;
    private static final double MAX_DEPTH_MS = 6;

    private final Param rate = addLog("rate", "Hız", 0.1f, 5f, 0.8f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 50, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 50, "%");

    private float[] bufL = new float[1], bufR = new float[1];
    private int write;
    private double phase;

    Chorus() {
        super("chorus", "Chorus");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        int size = (int) (sr * (BASE_MS + MAX_DEPTH_MS + 2) / 1000.0) + 4;
        bufL = new float[size];
        bufR = new float[size];
        write = 0;
        phase = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        float[] bl = bufL, br = bufR;
        int size = bl.length;
        if (size < 8) return;
        double sr = sampleRate();
        double inc = 2 * Math.PI * rate.get() / sr;
        double base = BASE_MS * sr / 1000.0;
        double dep = depth.get() / 100.0 * MAX_DEPTH_MS * sr / 1000.0;
        float wet = mix.get() / 100f, dry = 1f - wet * 0.5f;

        for (int i = 0; i < n; i++) {
            float inL = l[i], inR = r[i];
            bl[write] = inL;
            br[write] = inR;
            float dl = read(bl, write - (base + dep * (0.5 + 0.5 * Math.sin(phase))));
            float dr = read(br, write - (base + dep * (0.5 + 0.5 * Math.cos(phase))));
            if (++write == size) write = 0;
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            l[i] = inL * dry + dl * wet;
            r[i] = inR * dry + dr * wet;
        }
    }

    private static float read(float[] buf, double pos) {
        int size = buf.length;
        while (pos < 0) pos += size;
        int i0 = (int) pos;
        if (i0 >= size) i0 -= size;
        int i1 = i0 + 1 == size ? 0 : i0 + 1;
        float frac = (float) (pos - Math.floor(pos));
        return buf[i0] + (buf[i1] - buf[i0]) * frac;
    }
}

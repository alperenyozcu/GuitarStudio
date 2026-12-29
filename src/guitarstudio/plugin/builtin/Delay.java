package guitarstudio.plugin.builtin;

import java.util.Arrays;

import guitarstudio.model.Param;

/** Stereo echo. The repeats get darker (low-pass in the feedback loop), like an analog delay. */
final class Delay extends BuiltInPlugin {

    private static final double MAX_SECONDS = 2.1;

    private final Param time = addLog("time", "Süre", 20, 2000, 380, "ms");
    private final Param feedback = add("feedback", "Tekrar", 0, 90, 35, "%");
    private final Param tone = addLog("tone", "Ton", 800, 12000, 5000, "Hz");
    private final Param mix = add("mix", "Karışım", 0, 100, 25, "%");

    private float[] bufL = new float[1], bufR = new float[1];
    private int write;
    private double smoothDelay = -1;
    private float lpL, lpR;

    Delay() {
        super("delay", "Delay");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        int size = (int) (sr * MAX_SECONDS) + 4;
        bufL = new float[size];
        bufR = new float[size];
        write = 0;
        smoothDelay = -1;
        lpL = lpR = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        float[] bl = bufL, br = bufR;
        int size = bl.length;
        if (size < 8) return;
        double target = Math.min(size - 4, time.get() * sampleRate() / 1000.0);
        if (smoothDelay < 0) smoothDelay = target;
        float fb = feedback.get() / 100f;
        float wet = mix.get() / 100f, dry = 1f - wet * 0.5f;
        float lp = (float) (1 - Math.exp(-2 * Math.PI * tone.get() / sampleRate()));

        for (int i = 0; i < n; i++) {
            smoothDelay += (target - smoothDelay) * 0.0005; // glide instead of clicking when the knob moves
            double readPos = write - smoothDelay;
            if (readPos < 0) readPos += size;
            int i0 = (int) readPos;
            int i1 = i0 + 1 == size ? 0 : i0 + 1;
            float frac = (float) (readPos - i0);
            float dl = bl[i0] + (bl[i1] - bl[i0]) * frac;
            float dr = br[i0] + (br[i1] - br[i0]) * frac;

            lpL += (dl - lpL) * lp;
            lpR += (dr - lpR) * lp;
            float inL = l[i], inR = r[i];
            bl[write] = inL + lpL * fb;
            br[write] = inR + lpR * fb;
            if (++write == size) write = 0;

            l[i] = inL * dry + dl * wet;
            r[i] = inR * dry + dr * wet;
        }
        if (Math.abs(lpL) < 1e-20f) lpL = 0;
        if (Math.abs(lpR) < 1e-20f) lpR = 0;
    }

    @Override
    public void close() {
        Arrays.fill(bufL, 0f);
        Arrays.fill(bufR, 0f);
    }
}

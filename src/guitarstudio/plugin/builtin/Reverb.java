package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Room reverb based on "Freeverb" (Jezar at Dreampoint, public domain):
 * 8 parallel comb filters and 4 allpass filters per side, slightly different lengths left/right.
 */
final class Reverb extends BuiltInPlugin {

    private static final int[] COMBS = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
    private static final int[] ALLPASSES = {556, 441, 341, 225};
    private static final int SPREAD = 23;
    private static final float INPUT_GAIN = 0.015f;

    private final Param size = add("size", "Oda", 0, 100, 60, "%");
    private final Param damping = add("damping", "Yumuşaklık", 0, 100, 45, "%");
    private final Param predelay = add("predelay", "Ön gecikme", 0, 120, 10, "ms");
    private final Param mix = add("mix", "Karışım", 0, 100, 20, "%");

    private float[][] combL, combR, apL, apR;
    private int[] combPosL, combPosR, apPosL, apPosR;
    private float[] combStoreL, combStoreR;
    private float[] pre = new float[1];
    private int prePos;

    Reverb() {
        super("reverb", "Reverb");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        double scale = sr / 44100.0;
        combL = new float[COMBS.length][];
        combR = new float[COMBS.length][];
        for (int i = 0; i < COMBS.length; i++) {
            combL[i] = new float[(int) (COMBS[i] * scale)];
            combR[i] = new float[(int) ((COMBS[i] + SPREAD) * scale)];
        }
        apL = new float[ALLPASSES.length][];
        apR = new float[ALLPASSES.length][];
        for (int i = 0; i < ALLPASSES.length; i++) {
            apL[i] = new float[(int) (ALLPASSES[i] * scale)];
            apR[i] = new float[(int) ((ALLPASSES[i] + SPREAD) * scale)];
        }
        combPosL = new int[COMBS.length];
        combPosR = new int[COMBS.length];
        combStoreL = new float[COMBS.length];
        combStoreR = new float[COMBS.length];
        apPosL = new int[ALLPASSES.length];
        apPosR = new int[ALLPASSES.length];
        pre = new float[(int) (sr * 0.125) + 1];
        prePos = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        if (combL == null) return;
        float room = 0.7f + size.get() / 100f * 0.28f;   // comb feedback 0.70 .. 0.98
        float damp = damping.get() / 100f * 0.4f;
        float wet = mix.get() / 100f, dry = 1f - wet * 0.5f;
        int preLen = Math.min(pre.length - 1, (int) (predelay.get() * sampleRate() / 1000.0));

        for (int i = 0; i < n; i++) {
            float inL = l[i], inR = r[i];
            // pre-delay on the (mono) reverb input
            pre[prePos] = (inL + inR) * INPUT_GAIN;
            int readPre = prePos - preLen;
            if (readPre < 0) readPre += pre.length;
            float input = pre[readPre];
            if (++prePos == pre.length) prePos = 0;

            float outL = 0, outR = 0;
            for (int c = 0; c < COMBS.length; c++) {
                outL += comb(combL[c], combPosL, combStoreL, c, input, room, damp);
                outR += comb(combR[c], combPosR, combStoreR, c, input, room, damp);
            }
            for (int a = 0; a < ALLPASSES.length; a++) {
                outL = allpass(apL[a], apPosL, a, outL);
                outR = allpass(apR[a], apPosR, a, outR);
            }
            l[i] = inL * dry + outL * wet * 3f;
            r[i] = inR * dry + outR * wet * 3f;
        }
    }

    private static float comb(float[] buf, int[] pos, float[] store, int c, float input, float feedback, float damp) {
        int p = pos[c];
        float out = buf[p];
        float s = out * (1 - damp) + store[c] * damp;
        if (Math.abs(s) < 1e-20f) s = 0;
        store[c] = s;
        buf[p] = input + s * feedback;
        pos[c] = p + 1 == buf.length ? 0 : p + 1;
        return out;
    }

    private static float allpass(float[] buf, int[] pos, int a, float input) {
        int p = pos[a];
        float b = buf[p];
        buf[p] = input + b * 0.5f;
        pos[a] = p + 1 == buf.length ? 0 : p + 1;
        return b - input;
    }
}

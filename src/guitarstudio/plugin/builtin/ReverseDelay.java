package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Reverse delay: what you played a moment ago comes back backwards, swelling in, like a tape
 * played the wrong way round. The input is cut into pieces of "Süre"; while one piece is being
 * recorded, the previous one plays from its end to its start, with soft edges.
 */
final class ReverseDelay extends BuiltInPlugin {

    private static final double MAX_SECONDS = 1.6;

    private final Param time = addLog("time", "Süre", 200, 1500, 600, "ms");
    private final Param feedback = add("feedback", "Tekrar", 0, 80, 20, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 50, "%");

    private float[] recL = new float[1], recR = new float[1], playL = new float[1], playR = new float[1];
    private int pos, len, playLen;

    ReverseDelay() {
        super("reverse", "Reverse Delay");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        int size = (int) (sr * MAX_SECONDS) + 4;
        recL = new float[size]; recR = new float[size];
        playL = new float[size]; playR = new float[size];
        pos = 0;
        len = Math.min(size, (int) (time.get() * sr / 1000));
        playLen = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        if (recL.length < 4) return;
        double fb = feedback.get() / 100.0, wet = mix.get() / 100.0;
        for (int i = 0; i < n; i++) {
            double outL = 0, outR = 0;
            if (playLen > 0 && pos < playLen) {
                int k = playLen - 1 - pos;                                 // backwards
                double win = Math.sin(Math.PI * pos / playLen);            // soft start and end
                outL = playL[k] * win;
                outR = playR[k] * win;
            }
            recL[pos] = (float) (l[i] + outL * fb);
            recR[pos] = (float) (r[i] + outR * fb);
            l[i] = (float) (l[i] * (1 - wet * 0.5) + outL * wet);
            r[i] = (float) (r[i] * (1 - wet * 0.5) + outR * wet);
            if (++pos >= len) { // the piece is full: it plays next, a new one starts
                float[] t = playL; playL = recL; recL = t;
                t = playR; playR = recR; recR = t;
                playLen = len;
                pos = 0;
                len = Math.max(16, Math.min(recL.length, (int) (time.get() * sampleRate() / 1000))); // a new time takes effect here
            }
        }
    }
}

package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Seven-band graphic EQ, with the bands of the classic guitar EQ pedals (100 Hz .. 6.4 kHz,
 * one octave apart) and a level slider. Good for a mid boost before a solo, or to cut a
 * boomy or fizzy frequency.
 */
final class GraphicEq extends BuiltInPlugin {

    private static final double[] FREQS = {100, 200, 400, 800, 1600, 3200, 6400};
    private static final String[] NAMES = {"100", "200", "400", "800", "1,6k", "3,2k", "6,4k"};

    private final Param[] bands = new Param[FREQS.length];
    private final Param level;
    private final Dsp.Bq[][] filters = new Dsp.Bq[2][FREQS.length];
    private final float[] seen = new float[FREQS.length];
    private double lastSr;

    GraphicEq() {
        super("geq", "Grafik EQ");
        for (int b = 0; b < FREQS.length; b++) bands[b] = add("b" + (int) FREQS[b], NAMES[b], -15, 15, 0, "dB");
        level = add("level", "Seviye", -15, 15, 0, "dB"); // last, like the level slider on the right
        for (int c = 0; c < 2; c++) for (int b = 0; b < FREQS.length; b++) filters[c][b] = new Dsp.Bq();
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        lastSr = 0;
        for (Dsp.Bq[] row : filters) for (Dsp.Bq f : row) f.reset();
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        for (int b = 0; b < FREQS.length; b++) {
            float g = bands[b].get();
            if (g != seen[b] || sr != lastSr) { // only when a slider moved
                seen[b] = g;
                filters[0][b].peak(sr, FREQS[b], 1.4, g);
                filters[1][b].peak(sr, FREQS[b], 1.4, g);
            }
        }
        lastSr = sr;
        double out = Dsp.gain(level.get());
        for (int i = 0; i < n; i++) {
            double a = l[i], z = r[i];
            for (int b = 0; b < FREQS.length; b++) {
                a = filters[0][b].run(a);
                z = filters[1][b].run(z);
            }
            l[i] = (float) (a * out);
            r[i] = (float) (z * out);
        }
    }
}

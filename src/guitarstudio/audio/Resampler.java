package guitarstudio.audio;

/**
 * Changes the sample rate of a whole recording (e.g. a 44.1 kHz MP3 into a 48 kHz project).
 *
 * Windowed-sinc interpolation: every output sample is a weighted sum of the 32 nearest input
 * samples. The weights (a sinc function shaped by a Blackman window) are computed once into a
 * table with PHASES rows, one for each fractional position between two input samples.
 * When going down in rate the cutoff is lowered too, so high frequencies that the new rate
 * cannot hold are filtered out instead of folding back as noise (aliasing).
 *
 * Offline only (import, project load): it allocates and is far too slow for the audio thread.
 */
public final class Resampler {

    private static final int TAPS = 32;      // input samples per output sample
    private static final int PHASES = 512;   // fractional positions in the table

    private Resampler() {}

    public static float[][] resample(float[][] in, int fromRate, int toRate) {
        if (fromRate == toRate || fromRate <= 0 || toRate <= 0) return in;
        float[][] out = new float[in.length][];
        float[] table = table(Math.min(1.0, (double) toRate / fromRate) * 0.95);
        for (int c = 0; c < in.length; c++) out[c] = channel(in[c], fromRate, toRate, table);
        return out;
    }

    /** Kernel table: PHASES + 1 rows of TAPS weights. Row p is for fraction p / PHASES. */
    private static float[] table(double cutoff) {
        float[] t = new float[(PHASES + 1) * TAPS];
        int half = TAPS / 2;
        for (int p = 0; p <= PHASES; p++) {
            double frac = (double) p / PHASES;
            double sum = 0;
            for (int k = 0; k < TAPS; k++) {
                double x = k - (half - 1) - frac;          // distance from the output position
                double sinc = x == 0 ? 1 : Math.sin(Math.PI * cutoff * x) / (Math.PI * cutoff * x);
                double w = (x + half) / TAPS;              // 0..1 across the window
                double blackman = 0.42 - 0.5 * Math.cos(2 * Math.PI * w) + 0.08 * Math.cos(4 * Math.PI * w);
                double v = sinc * Math.max(0, blackman);
                t[p * TAPS + k] = (float) v;
                sum += v;
            }
            for (int k = 0; k < TAPS; k++) t[p * TAPS + k] /= (float) sum; // unity gain at DC
        }
        return t;
    }

    private static float[] channel(float[] src, int fromRate, int toRate, float[] table) {
        int n = (int) ((long) src.length * toRate / fromRate);
        float[] dst = new float[n];
        double step = (double) fromRate / toRate;
        int half = TAPS / 2;
        for (int i = 0; i < n; i++) {
            double pos = i * step;
            int i0 = (int) pos;
            int row = (int) Math.round((pos - i0) * PHASES) * TAPS;
            int first = i0 - (half - 1);
            double acc = 0;
            if (first >= 0 && first + TAPS <= src.length) {
                for (int k = 0; k < TAPS; k++) acc += src[first + k] * table[row + k];
            } else {                                         // near the edges: missing samples count as silence
                for (int k = 0; k < TAPS; k++) {
                    int j = first + k;
                    if (j >= 0 && j < src.length) acc += src[j] * table[row + k];
                }
            }
            dst[i] = (float) acc;
        }
        return dst;
    }
}

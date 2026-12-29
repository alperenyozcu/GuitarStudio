package guitarstudio.plugin.builtin;

/**
 * Second-order filter (formulas from the "Audio EQ Cookbook" by Robert Bristow-Johnson).
 * Holds the state of two channels.
 */
final class Biquad {
    private double b0 = 1, b1, b2, a1, a2;
    private double x1L, x2L, y1L, y2L, x1R, x2R, y1R, y2R;

    void highPass(double sr, double freq, double q) {
        double w = 2 * Math.PI * freq / sr, c = Math.cos(w), alpha = Math.sin(w) / (2 * q);
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha);
    }

    void peak(double sr, double freq, double q, double db) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / sr, c = Math.cos(w), alpha = Math.sin(w) / (2 * q);
        set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a);
    }

    void lowShelf(double sr, double freq, double db) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / sr, c = Math.cos(w);
        double alpha = Math.sin(w) / 2 * Math.sqrt(2), sa = 2 * Math.sqrt(a) * alpha;
        set(a * ((a + 1) - (a - 1) * c + sa), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - sa),
                (a + 1) + (a - 1) * c + sa, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - sa);
    }

    void highShelf(double sr, double freq, double db) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / sr, c = Math.cos(w);
        double alpha = Math.sin(w) / 2 * Math.sqrt(2), sa = 2 * Math.sqrt(a) * alpha;
        set(a * ((a + 1) + (a - 1) * c + sa), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sa),
                (a + 1) - (a - 1) * c + sa, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sa);
    }

    private void set(double nb0, double nb1, double nb2, double na0, double na1, double na2) {
        b0 = nb0 / na0;
        b1 = nb1 / na0;
        b2 = nb2 / na0;
        a1 = na1 / na0;
        a2 = na2 / na0;
    }

    void process(float[] l, float[] r, int n) {
        for (int i = 0; i < n; i++) {
            double x = l[i];
            double y = b0 * x + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L;
            x2L = x1L; x1L = x; y2L = y1L; y1L = y;
            l[i] = (float) y;

            x = r[i];
            y = b0 * x + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R;
            x2R = x1R; x1R = x; y2R = y1R; y1R = y;
            r[i] = (float) y;
        }
        // flush denormals (tiny numbers that make the CPU slow after the sound stops)
        if (Math.abs(y1L) < 1e-20) y1L = y2L = 0;
        if (Math.abs(y1R) < 1e-20) y1R = y2R = 0;
    }
}

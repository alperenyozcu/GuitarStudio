package guitarstudio.plugin.builtin;

/**
 * Small building blocks for the guitar pedals: one-channel filters that work sample by
 * sample, a 2x oversampler for the distortion stages and soft-clipping curves.
 * Each pedal keeps one set per channel (left/right).
 */
final class Dsp {

    private Dsp() {}

    /** Second-order filter for one channel (Audio EQ Cookbook formulas). */
    static final class Bq {
        private double b0 = 1, b1, b2, a1, a2, x1, x2, y1, y2;

        Bq lowPass(double sr, double f, double q) {
            double w = 2 * Math.PI * Math.min(f, sr * 0.45) / sr, c = Math.cos(w), al = Math.sin(w) / (2 * q);
            return set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al);
        }

        Bq highPass(double sr, double f, double q) {
            double w = 2 * Math.PI * f / sr, c = Math.cos(w), al = Math.sin(w) / (2 * q);
            return set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al);
        }

        Bq peak(double sr, double f, double q, double db) {
            double a = Math.pow(10, db / 40), w = 2 * Math.PI * f / sr, c = Math.cos(w), al = Math.sin(w) / (2 * q);
            return set(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a);
        }

        Bq lowShelf(double sr, double f, double db) {
            double a = Math.pow(10, db / 40), w = 2 * Math.PI * f / sr, c = Math.cos(w);
            double sa = 2 * Math.sqrt(a) * Math.sin(w) / 2 * Math.sqrt(2);
            return set(a * ((a + 1) - (a - 1) * c + sa), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - sa),
                    (a + 1) + (a - 1) * c + sa, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - sa);
        }

        Bq highShelf(double sr, double f, double db) {
            double a = Math.pow(10, db / 40), w = 2 * Math.PI * Math.min(f, sr * 0.45) / sr, c = Math.cos(w);
            double sa = 2 * Math.sqrt(a) * Math.sin(w) / 2 * Math.sqrt(2);
            return set(a * ((a + 1) + (a - 1) * c + sa), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sa),
                    (a + 1) - (a - 1) * c + sa, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sa);
        }

        private Bq set(double nb0, double nb1, double nb2, double na0, double na1, double na2) {
            b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0;
            return this;
        }

        double run(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x; y2 = y1;
            y1 = Math.abs(y) < 1e-25 ? 0 : y; // no denormals
            return y1;
        }

        void reset() { x1 = x2 = y1 = y2 = 0; }
    }

    /** First-order low-pass / high-pass (6 dB per octave), for tone knobs and DC blocking. */
    static final class OnePole {
        private double a, z;

        OnePole cutoff(double sr, double f) {
            a = 1 - Math.exp(-2 * Math.PI * Math.min(f, sr * 0.49) / sr);
            return this;
        }

        double low(double x) {
            z += (x - z) * a;
            if (Math.abs(z) < 1e-25) z = 0;
            return z;
        }

        double high(double x) { return x - low(x); }

        void reset() { z = 0; }
    }

    /**
     * A delay line for one channel: write one sample, read back from any distance in the past
     * (fractional distances are interpolated). Used by the pitch, vibrato and echo pedals.
     */
    static final class Line {
        private float[] buf = new float[4];
        private int w;

        void prepare(int size) {
            buf = new float[Math.max(4, size)];
            w = 0;
        }

        int size() { return buf.length; }

        void write(double x) {
            buf[w] = Math.abs(x) < 1e-25 ? 0f : (float) x;
            if (++w == buf.length) w = 0;
        }

        /** The sample written delay samples ago (1 = the last one written). */
        double read(double delay) {
            int n = buf.length;
            double pos = w - Math.max(1, Math.min(n - 2, delay));
            if (pos < 0) pos += n;
            int i0 = (int) pos;
            int i1 = i0 + 1 == n ? 0 : i0 + 1;
            double f = pos - i0;
            return buf[i0] + (buf[i1] - buf[i0]) * f;
        }

        void clear() { java.util.Arrays.fill(buf, 0f); }
    }

    /** The curve a distortion stage bends the signal with. */
    interface Curve { double shape(double x); }

    /**
     * Runs a curve at twice the sample rate. Clipping makes new high harmonics; at the normal
     * rate those above half the sample rate fold back as harsh, unmusical tones (aliasing).
     * Working at 2x and filtering before going back keeps most of that out.
     */
    static final class Oversampler {
        private final Bq up1 = new Bq(), up2 = new Bq(), down1 = new Bq(), down2 = new Bq();

        void prepare(double sr) {
            double sr2 = sr * 2, f = sr * 0.45;
            // 4th-order Butterworth = two biquads with these Q values
            up1.lowPass(sr2, f, 0.5412); up2.lowPass(sr2, f, 1.3066);
            down1.lowPass(sr2, f, 0.5412); down2.lowPass(sr2, f, 1.3066);
            up1.reset(); up2.reset(); down1.reset(); down2.reset();
        }

        double run(double x, Curve c) {
            double a = up2.run(up1.run(2 * x)); // zero stuffing: x*2, then 0
            double b = up2.run(up1.run(0));
            down2.run(down1.run(c.shape(a)));
            return down2.run(down1.run(c.shape(b)));
        }
    }

    /** Fast tanh-like soft clip (exact enough for audio, much cheaper than Math.tanh). */
    static double soft(double x) {
        if (x > 3) return 1;
        if (x < -3) return -1;
        double x2 = x * x;
        return x * (27 + x2) / (27 + 9 * x2);
    }

    /** Knob 0..10 to 0..1. */
    static double unit(float knob) { return Math.max(0, Math.min(1, knob / 10.0)); }

    /** dB to gain. */
    static double gain(double db) { return Math.pow(10, db / 20); }
}

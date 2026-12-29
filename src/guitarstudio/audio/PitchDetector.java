package guitarstudio.audio;

/**
 * Finds the pitch of a single note (one guitar string) with the YIN algorithm
 * (de Cheveigné and Kawahara, 2002), the method most software tuners are built on:
 *
 *   1. difference d(tau): how much the sound differs from itself shifted by tau samples
 *   2. cumulative mean normalisation: d'(tau) = d(tau) * tau / sum(d(1..tau)); this removes
 *      the bias towards tau = 0 and makes a threshold possible
 *   3. the first tau where d' dips below the threshold (0.12) is the period; taking the first
 *      dip, not the deepest, avoids "octave too low" mistakes
 *   4. parabolic interpolation around that tau (on the raw difference) gives a fraction of a sample, which is what
 *      makes cent accuracy possible
 *
 * Not thread-safe: one detector per thread.
 */
public final class PitchDetector {

    private static final double THRESHOLD = 0.12;

    private final int sampleRate;
    private final int window;      // samples compared
    private final int maxTau;      // longest period searched (lowest note)
    private final int minTau;      // shortest period (highest note)
    private final double[] diff;
    private final double[] raw;    // difference before normalising (for the interpolation)

    /** Searches between minHz and maxHz; the input given to detect() must be window + maxTau long. */
    public PitchDetector(int sampleRate, double minHz, double maxHz) {
        this.sampleRate = sampleRate;
        this.maxTau = (int) Math.ceil(sampleRate / minHz);
        this.minTau = Math.max(2, (int) Math.floor(sampleRate / maxHz));
        this.window = 4 * maxTau; // several periods of the lowest note, for cent accuracy (~0.1 s)
        this.diff = new double[maxTau + 2];
        this.raw = new double[maxTau + 2];
    }

    /** How many samples detect() needs. */
    public int bufferSize() { return window + maxTau + 2; }

    /** Result: frequency in Hz (0 = no clear note) and how clear it was (0..1, 1 = a perfect tone). */
    public record Pitch(double hz, double clarity) {
        public static final Pitch NONE = new Pitch(0, 0);
    }

    public Pitch detect(float[] x) {
        if (x.length < bufferSize()) throw new IllegalArgumentException("buffer too short");
        // too quiet: no string is ringing
        double energy = 0;
        for (int i = 0; i < window; i++) energy += x[i] * x[i];
        if (Math.sqrt(energy / window) < 0.002) return Pitch.NONE;

        // 1) difference function
        for (int tau = 1; tau <= maxTau + 1; tau++) {
            double sum = 0;
            for (int i = 0; i < window; i++) {
                double d = x[i] - x[i + tau];
                sum += d * d;
            }
            diff[tau] = sum;
            raw[tau] = sum;
        }
        // 2) cumulative mean normalised difference
        diff[0] = 1;
        double running = 0;
        for (int tau = 1; tau <= maxTau + 1; tau++) {
            running += diff[tau];
            diff[tau] = running == 0 ? 1 : diff[tau] * tau / running;
        }
        // 3) first dip under the threshold (then follow it down to its bottom)
        int best = -1;
        for (int tau = minTau; tau <= maxTau; tau++) {
            if (diff[tau] < THRESHOLD) {
                while (tau + 1 <= maxTau && diff[tau + 1] < diff[tau]) tau++;
                best = tau;
                break;
            }
        }
        if (best < 0) return Pitch.NONE; // noise, chord or a fading string
        // 4) parabolic interpolation, on the raw difference (the normalised one is slightly skewed)
        double clarity = Math.max(0, 1 - diff[best]);
        double a = raw[best - 1], b = raw[best], c = raw[best + 1];
        double den = a - 2 * b + c;
        double shift = den == 0 ? 0 : 0.5 * (a - c) / den;
        double period = best + Math.max(-1, Math.min(1, shift));
        return new Pitch(sampleRate / period, clarity);
    }
}

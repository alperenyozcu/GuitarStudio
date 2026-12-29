package guitarstudio.audio;

/**
 * Integrated loudness in LUFS (ITU-R BS.1770-4 / EBU R128):
 * K-weighting filter, 400 ms blocks with 75 % overlap, absolute gate at -70 LUFS,
 * relative gate 10 LU below the ungated level.
 */
public final class Loudness {

    private Loudness() {}

    public static double integratedLufs(float[][] channels, int sampleRate) {
        int n = channels[0].length;
        int block = (int) (0.4 * sampleRate), step = block / 4;
        if (n < block) return Double.NEGATIVE_INFINITY;

        // mean square of the K-weighted signal, summed over channels, per 100 ms step
        int steps = n / step;
        double[] stepPower = new double[steps];
        for (float[] ch : channels) {
            double[] k = kWeight(ch, sampleRate);
            for (int s = 0; s < steps; s++) {
                double sum = 0;
                for (int i = s * step; i < (s + 1) * step; i++) sum += k[i] * k[i];
                stepPower[s] += sum;
            }
        }
        int blocks = steps - 3;
        double[] power = new double[blocks];
        for (int b = 0; b < blocks; b++) {
            power[b] = (stepPower[b] + stepPower[b + 1] + stepPower[b + 2] + stepPower[b + 3]) / block;
        }

        double absGate = Math.pow(10, (-70 + 0.691) / 10);
        double sum = 0;
        int count = 0;
        for (double p : power) if (p > absGate) { sum += p; count++; }
        if (count == 0) return Double.NEGATIVE_INFINITY;
        double relGate = (sum / count) * Math.pow(10, -10 / 10.0);

        sum = 0;
        count = 0;
        for (double p : power) if (p > absGate && p > relGate) { sum += p; count++; }
        if (count == 0) return Double.NEGATIVE_INFINITY;
        return -0.691 + 10 * Math.log10(sum / count);
    }

    /** Two-stage K filter: high shelf (+4 dB above ~1.7 kHz), then high-pass at ~38 Hz. */
    private static double[] kWeight(float[] x, int sr) {
        double[] s1 = shelf(sr), s2 = highPass(sr);
        double[] y = new double[x.length];
        double a1 = 0, a2 = 0, b1 = 0, b2 = 0;
        for (int i = 0; i < x.length; i++) {
            double v = s1[0] * x[i] + a1;
            a1 = s1[1] * x[i] - s1[3] * v + a2;
            a2 = s1[2] * x[i] - s1[4] * v;
            double w = s2[0] * v + b1;
            b1 = s2[1] * v - s2[3] * w + b2;
            b2 = s2[2] * v - s2[4] * w;
            y[i] = w;
        }
        return y;
    }

    // Coefficients derived for any sample rate (same constants as the pyloudnorm reference).
    private static double[] shelf(int sr) {
        double G = 3.999843853973347, Q = 0.7071752369554196, f0 = 1681.974450955533;
        double K = Math.tan(Math.PI * f0 / sr);
        double Vh = Math.pow(10, G / 20), Vb = Math.pow(Vh, 0.4996667741545416);
        double a0 = 1 + K / Q + K * K;
        return new double[]{
                (Vh + Vb * K / Q + K * K) / a0,
                2 * (K * K - Vh) / a0,
                (Vh - Vb * K / Q + K * K) / a0,
                2 * (K * K - 1) / a0,
                (1 - K / Q + K * K) / a0};
    }

    private static double[] highPass(int sr) {
        double Q = 0.5003270373238773, f0 = 38.13547087602444;
        double K = Math.tan(Math.PI * f0 / sr);
        double a0 = 1 + K / Q + K * K;
        return new double[]{1 / a0 * 1, -2 / a0, 1 / a0, 2 * (K * K - 1) / a0, (1 - K / Q + K * K) / a0};
    }
}

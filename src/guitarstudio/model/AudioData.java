package guitarstudio.model;

import java.io.File;

/**
 * Raw samples of one recording or imported file, kept in memory for playback.
 * Several clips can share the same AudioData (e.g. after a split).
 */
public final class AudioData {
    public final float[][] channels;   // [channel][sample], 1 = mono, 2 = stereo
    public final int sampleRate;
    public final File file;            // WAV file on disk that holds the same samples

    private volatile float[] peaks;    // waveform cache: min,max pairs per PEAK_BLOCK samples
    public static final int PEAK_BLOCK = 256;

    public AudioData(float[][] channels, int sampleRate, File file) {
        this.channels = channels;
        this.sampleRate = sampleRate;
        this.file = file;
    }

    public int length() { return channels[0].length; }

    public int channelCount() { return channels.length; }

    /** Min/max pairs used to draw the waveform quickly at any zoom level. */
    public float[] peaks() {
        float[] p = peaks;
        if (p != null) return p;
        int n = length();
        int blocks = (n + PEAK_BLOCK - 1) / PEAK_BLOCK;
        p = new float[blocks * 2];
        for (int b = 0; b < blocks; b++) {
            float lo = 0, hi = 0;
            int end = Math.min(n, (b + 1) * PEAK_BLOCK);
            for (float[] ch : channels) {
                for (int i = b * PEAK_BLOCK; i < end; i++) {
                    float v = ch[i];
                    if (v < lo) lo = v;
                    if (v > hi) hi = v;
                }
            }
            p[b * 2] = lo;
            p[b * 2 + 1] = hi;
        }
        peaks = p;
        return p;
    }
}

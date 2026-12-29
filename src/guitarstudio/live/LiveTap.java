package guitarstudio.live;

/**
 * The master sound of the program (all tracks, tones and plugins, after the master fader),
 * copied by the audio thread for the live stream and its recording.
 *
 * A ring of about ten seconds: the audio thread only copies samples and never waits; every
 * reader (see {@link LiveAudio}) keeps its own position. The metronome is not in it.
 */
public final class LiveTap {

    static final int SIZE = 1 << 19;
    private final float[] left = new float[SIZE], right = new float[SIZE];
    private volatile long written;
    private volatile double rate = 48000;
    private volatile long timelineOffset;

    /** Audio thread: n samples of the mix, faded from gain g0 to g1 (the tuner mutes the sound). */
    public void push(float[] l, float[] r, int n, float g0, float g1, double sampleRate) {
        long w = written;
        rate = sampleRate;
        float step = (g1 - g0) / Math.max(1, n), g = g0;
        for (int i = 0; i < n; i++) {
            int k = (int) ((w + i) & (SIZE - 1));
            g += step;
            left[k] = Math.max(-1f, Math.min(1f, l[i] * g));
            right[k] = Math.max(-1f, Math.min(1f, r[i] * g));
        }
        written = w + n;
    }

    /** Audio thread, before push(): the next sample belongs to this timeline position. */
    public void timeline(long position) { timelineOffset = position - written; }

    /** Samples pushed so far; also the index of the next one. */
    public long written() { return written; }

    public double rate() { return rate; }

    /** index + timelineOffset() = timeline position (while the transport runs). */
    public long timelineOffset() { return timelineOffset; }

    float left(long index) { return index < 0 ? 0f : left[(int) (index & (SIZE - 1))]; }

    float right(long index) { return index < 0 ? 0f : right[(int) (index & (SIZE - 1))]; }
}

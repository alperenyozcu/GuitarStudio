package guitarstudio.live;

/**
 * One reader of the {@link LiveTap}: hands out the sound as an endless 48 kHz stereo stream
 * in real time. When the sound card stops or is changed it goes on with silence, so a live
 * stream survives it. Its length is the clock the pictures follow, so they cannot drift apart.
 *
 * Use one reader from one thread.
 */
public final class LiveAudio {

    public static final int RATE = 48000;
    private static final long STALL_NANOS = 250_000_000L;

    private final LiveTap tap;
    private final double delaySeconds;
    private final boolean keepTime;
    private double rate;
    private long pos;        // next input sample
    private double fraction; // position between pos and pos + 1 (when the rate is converted)
    private long lastWritten, lastProgress, lastChunk;
    private boolean stalled;
    private long silenceOwed; // output frames of silence for sound that was lost

    /**
     * delayMs: how much later the sound comes than it was played, to match the camera's delay.
     * keepTime: sound that was missed becomes silence of the same length (a recording must stay
     * in step with the timeline); otherwise it is skipped (a live stream must stay live).
     */
    public LiveAudio(LiveTap tap, int delayMs, boolean keepTime) {
        this.tap = tap;
        this.delaySeconds = Math.max(0, delayMs) / 1000.0;
        this.keepTime = keepTime;
        rate = tap.rate();
        lastWritten = tap.written();
        lastProgress = lastChunk = System.nanoTime();
        toLive();
    }

    private void toLive() {
        pos = tap.written() - Math.round(delaySeconds * rate);
        fraction = 0;
    }

    /** Tap index of the next sample. */
    public long position() { return pos; }

    /** Seconds of sound that were played but not read yet (more than a little: the reader is late). */
    public double backlog() { return (tap.written() - pos) / rate - delaySeconds; }

    /** Input samples needed for this many output frames. */
    public int inputFor(int frames) { return (int) Math.ceil(frames * rate / RATE) + 4; }

    /** Fills out with frames interleaved stereo samples; waits until they have been played. */
    public void read(float[] out, int frames) throws InterruptedException {
        while (true) {
            if (silenceOwed > 0) {
                silenceOwed -= frames;
                java.util.Arrays.fill(out, 0, frames * 2, 0f);
                return;
            }
            long now = System.nanoTime(), w = tap.written();
            if (w != lastWritten) {
                lastWritten = w;
                lastProgress = now;
                if (stalled || tap.rate() != rate) { // the sound card is back, or runs at another rate
                    stalled = false;
                    rate = tap.rate();
                    toLive();
                }
            }
            long limit = Math.round((delaySeconds + 3) * rate); // further behind than this: not live any more
            if (w - pos > Math.min(limit, LiveTap.SIZE - 16384)) {
                long lost = w - pos - Math.round(delaySeconds * rate);
                if (keepTime) silenceOwed = Math.round(lost * RATE / rate);
                pos += lost;
                continue;
            }
            if (!stalled && w - pos >= inputFor(frames)) {
                convert(out, frames);
                lastChunk = now;
                return;
            }
            if (now - lastProgress > STALL_NANOS) {
                stalled = true;
                long due = lastChunk + frames * 1_000_000_000L / RATE;
                if (now >= due) {
                    lastChunk = due;
                    java.util.Arrays.fill(out, 0, frames * 2, 0f);
                    return;
                }
            }
            Thread.sleep(3);
        }
    }

    private void convert(float[] out, int frames) {
        if (rate == RATE) {
            for (int i = 0; i < frames; i++) {
                out[2 * i] = tap.left(pos + i);
                out[2 * i + 1] = tap.right(pos + i);
            }
            pos += frames;
            return;
        }
        double step = rate / RATE;
        for (int i = 0; i < frames; i++) {
            float f = (float) fraction;
            out[2 * i] = hermite(tap.left(pos - 1), tap.left(pos), tap.left(pos + 1), tap.left(pos + 2), f);
            out[2 * i + 1] = hermite(tap.right(pos - 1), tap.right(pos), tap.right(pos + 1), tap.right(pos + 2), f);
            fraction += step;
            int whole = (int) fraction;
            pos += whole;
            fraction -= whole;
        }
    }

    /** Smooth curve through four samples, at t between b and c. */
    private static float hermite(float a, float b, float c, float d, float t) {
        float c1 = 0.5f * (c - a), c2 = a - 2.5f * b + 2f * c - 0.5f * d, c3 = 0.5f * (d - a) + 1.5f * (b - c);
        return Math.max(-1f, Math.min(1f, ((c3 * t + c2) * t + c1) * t + b));
    }
}

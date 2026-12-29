package guitarstudio.audio;

/**
 * Click generator, mixed into the output only (never into recordings).
 * The first beat of each bar is higher pitched.
 */
public final class Metronome {

    private float[] accent = new float[0], normal = new float[0];
    private float[] playing;
    private int playPos;
    public volatile float volume = 0.5f;

    public void prepare(double sampleRate) {
        accent = click(sampleRate, 1760);
        normal = click(sampleRate, 1100);
        playing = null;
    }

    private static float[] click(double sr, double freq) {
        int n = (int) (sr * 0.03);
        float[] c = new float[n];
        for (int i = 0; i < n; i++) {
            double env = Math.exp(-i / (sr * 0.006));
            c[i] = (float) (Math.sin(2 * Math.PI * freq * i / sr) * env);
        }
        return c;
    }

    /**
     * Adds clicks for the time range [t0, t0+n). t0 is in samples relative to the timeline;
     * it may be negative during the count-in.
     */
    public void mix(float[] left, float[] right, long t0, int n, double samplesPerBeat, int beatsPerBar) {
        float v = volume;
        for (int i = 0; i < n; i++) {
            long t = t0 + i;
            long beat = (long) Math.floor(t / samplesPerBeat);
            long prevBeat = (long) Math.floor((t - 1) / samplesPerBeat);
            if (beat != prevBeat) {
                playing = Math.floorMod(beat, beatsPerBar) == 0 ? accent : normal;
                playPos = 0;
            }
            if (playing != null) {
                float s = playing[playPos++] * v;
                left[i] += s;
                right[i] += s;
                if (playPos >= playing.length) playing = null;
            }
        }
    }

    public void stop() { playing = null; }
}

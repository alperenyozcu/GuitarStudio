package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Auto pan: the sound moves from left to right and back, by itself (a stereo tremolo). */
final class AutoPan extends BuiltInPlugin {

    private final Param rate = addLog("rate", "Hız", 0.1f, 10f, 1f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 80, "%");

    private double phase;

    AutoPan() {
        super("autopan", "Auto Pan");
    }

    @Override protected void onPrepare(double sr, int maxBlock) { phase = 0; }

    @Override
    public void process(float[] l, float[] r, int n) {
        double inc = 2 * Math.PI * rate.get() / sampleRate(), d = depth.get() / 100.0;
        for (int i = 0; i < n; i++) {
            phase += inc;
            if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            double pan = 0.5 + 0.5 * d * Math.sin(phase);           // 0 = left, 1 = right
            double mono = 0.5 * (l[i] + r[i]);
            // equal power: as loud in the middle as on the sides
            l[i] = (float) (mono * Math.cos(pan * Math.PI / 2) * 1.414);
            r[i] = (float) (mono * Math.sin(pan * Math.PI / 2) * 1.414);
        }
    }
}

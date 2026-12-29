package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Volume pedal: turns the sound down and up, with an audio taper (each step sounds equal).
 * The change is smoothed so moving the knob never crackles. Use it for swells by hand or to
 * set a quieter rhythm level.
 */
final class Volume extends BuiltInPlugin {

    private final Param volume = add("volume", "Ses", 0, 10, 10, "");
    private final Param min = add("min", "En az", 0, 10, 0, "");

    private float current = -1;

    Volume() {
        super("volume", "Volume");
    }

    @Override protected void onPrepare(double sr, int maxBlock) { current = -1; }

    @Override
    public void process(float[] l, float[] r, int n) {
        double v = Dsp.unit(volume.get()), m = Dsp.unit(min.get());
        double pos = m + (1 - m) * v;
        float target = (float) (pos <= 0 ? 0 : Math.pow(pos, 2.5)); // audio taper
        if (current < 0) current = target;
        float step = (target - current) / n;
        for (int i = 0; i < n; i++) {
            current += step;
            l[i] *= current;
            r[i] *= current;
        }
        current = target;
    }
}

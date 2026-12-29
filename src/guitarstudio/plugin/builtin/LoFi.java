package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Lo-fi / bit crusher: fewer bits (a grainy, noisy sound) and a lower sample rate (metallic,
 * "broken video game" tones), like old samplers and cheap digital gear.
 */
final class LoFi extends BuiltInPlugin {

    private final Param bits = add("bits", "Bit", 2, 16, 8, "");
    private final Param rate = addLog("rate", "Örnekleme", 1000, 44100, 11025, "Hz");
    private final Param mix = add("mix", "Karışım", 0, 100, 100, "%");

    private double hold, heldL, heldR;

    LoFi() {
        super("lofi", "Lo-Fi");
    }

    @Override protected void onPrepare(double sr, int maxBlock) { hold = 1; heldL = heldR = 0; }

    @Override
    public void process(float[] l, float[] r, int n) {
        double step = Math.min(1, rate.get() / sampleRate());
        double levels = Math.pow(2, bits.get() - 1);
        double wet = mix.get() / 100.0;
        for (int i = 0; i < n; i++) {
            hold += step;
            if (hold >= 1) { // take a new sample, keep it until the next one
                hold -= 1;
                heldL = Math.round(l[i] * levels) / levels;
                heldR = Math.round(r[i] * levels) / levels;
            }
            l[i] = (float) (l[i] * (1 - wet) + heldL * wet);
            r[i] = (float) (r[i] * (1 - wet) + heldR * wet);
        }
    }
}

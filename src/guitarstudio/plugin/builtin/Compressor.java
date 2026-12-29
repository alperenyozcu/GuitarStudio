package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Compressor: turns the sound down when it goes over the threshold. Both sides are linked. */
final class Compressor extends BuiltInPlugin {

    private final Param threshold = add("threshold", "Eşik", -60, 0, -20, "dB");
    private final Param ratio = add("ratio", "Oran", 1, 20, 4, "");
    private final Param attack = addLog("attack", "Atak", 0.1f, 100, 10, "ms");
    private final Param release = addLog("release", "Bırakma", 10, 1000, 120, "ms");
    private final Param makeup = add("makeup", "Kazanç", 0, 24, 4, "dB");

    private double envDb = -120;

    Compressor() {
        super("compressor", "Kompresör");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        envDb = -120;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double att = Math.exp(-1.0 / (attack.get() / 1000.0 * sr));
        double rel = Math.exp(-1.0 / (release.get() / 1000.0 * sr));
        double thr = threshold.get(), slope = 1.0 - 1.0 / ratio.get();
        double gainUp = makeup.get();
        double env = envDb;

        for (int i = 0; i < n; i++) {
            double peak = Math.max(Math.abs(l[i]), Math.abs(r[i]));
            double db = peak > 1e-6 ? 20 * Math.log10(peak) : -120;
            double coeff = db > env ? att : rel;
            env = db + (env - db) * coeff;
            double reduce = env > thr ? (env - thr) * slope : 0;
            float g = (float) Math.pow(10, (gainUp - reduce) / 20.0);
            l[i] *= g;
            r[i] *= g;
        }
        envDb = env;
    }
}

package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Doubler: sounds as if the part was recorded twice, one take on each side. A copy, a few tens
 * of milliseconds late and slightly drifting in time and pitch (no two takes are the same),
 * goes to the right; the original stays left. With "Genişlik" low it stays in the middle.
 */
final class Doubler extends BuiltInPlugin {

    private final Param time = add("time", "Süre", 10, 60, 25, "ms");
    private final Param drift = add("drift", "Kayma", 0, 100, 40, "%");
    private final Param width = add("width", "Genişlik", 0, 100, 80, "%");

    private final Dsp.Line line = new Dsp.Line();
    private double phase1, phase2;

    Doubler() {
        super("doubler", "Doubler");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        line.prepare((int) (sr * 0.075) + 8);
        phase1 = phase2 = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double base = time.get() * sr / 1000, dr = drift.get() / 100.0 * sr * 0.0015;
        double w = width.get() / 100.0;
        for (int i = 0; i < n; i++) {
            double mono = 0.5 * (l[i] + r[i]);
            line.write(mono);
            phase1 += 2 * Math.PI * 0.23 / sr;
            phase2 += 2 * Math.PI * 0.61 / sr;
            if (phase1 > 2 * Math.PI) phase1 -= 2 * Math.PI;
            if (phase2 > 2 * Math.PI) phase2 -= 2 * Math.PI;
            double copy = line.read(base + dr * (0.6 * Math.sin(phase1) + 0.4 * Math.sin(phase2)));
            double left = mono * (0.5 + 0.5 * w) + copy * (0.5 - 0.5 * w);
            double right = copy * (0.5 + 0.5 * w) + mono * (0.5 - 0.5 * w);
            l[i] = (float) (left * 0.9);
            r[i] = (float) (right * 0.9);
        }
    }
}

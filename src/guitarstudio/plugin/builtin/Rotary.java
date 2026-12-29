package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Rotary speaker (the spinning-horn cabinet of organ records). The highs come from a horn and
 * the lows from a drum, both spinning: the sound gets louder and softer, its pitch moves a
 * little (Doppler effect) and it swings between left and right. The horn spins a bit faster
 * than the drum, and both speed up / slow down with some inertia when "Hız" changes, like
 * the real motors.
 */
final class Rotary extends BuiltInPlugin {

    private static final double CROSSOVER = 800;

    private final Param speed = addLog("speed", "Hız", 0.5f, 7f, 1f, "Hz");
    private final Param depth = add("depth", "Derinlik", 0, 100, 70, "%");
    private final Param drive = add("drive", "Drive", 0, 10, 2, "");
    private final Param mix = add("mix", "Karışım", 0, 100, 100, "%");

    private final Dsp.Bq lowL = new Dsp.Bq(), lowR = new Dsp.Bq();
    private final Dsp.Line horn = new Dsp.Line(), drum = new Dsp.Line();
    private double hornPhase, drumPhase, hornRate = -1, drumRate = -1;

    Rotary() {
        super("rotary", "Rotary");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        lowL.lowPass(sr, CROSSOVER, 0.7); lowL.reset();
        lowR.lowPass(sr, CROSSOVER, 0.7); lowR.reset();
        horn.prepare((int) (sr * 0.004) + 8);
        drum.prepare((int) (sr * 0.006) + 8);
        hornRate = drumRate = -1;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double target = speed.get();
        if (hornRate < 0) { hornRate = target * 1.1; drumRate = target * 0.9; }
        double hornGlide = 1 - Math.exp(-1 / (0.8 * sr)), drumGlide = 1 - Math.exp(-1 / (3.0 * sr)); // the heavy drum is slower
        double d = depth.get() / 100.0, wet = mix.get() / 100.0;
        double pre = 1 + drive.get() * 0.8;
        double hornDepth = sr * 0.0012 * d, drumDepth = sr * 0.002 * d;
        for (int i = 0; i < n; i++) {
            hornRate += (target * 1.1 - hornRate) * hornGlide;
            drumRate += (target * 0.9 - drumRate) * drumGlide;
            hornPhase += 2 * Math.PI * hornRate / sr;
            drumPhase += 2 * Math.PI * drumRate / sr;
            if (hornPhase > 2 * Math.PI) hornPhase -= 2 * Math.PI;
            if (drumPhase > 2 * Math.PI) drumPhase -= 2 * Math.PI;

            double mono = 0.5 * (l[i] + r[i]);
            double x = Dsp.soft(mono * pre) / Math.min(pre, 2);  // the cabinet's tube amp
            double low = 0.5 * (lowL.run(x) + lowR.run(x));
            double high = x - low;
            horn.write(high);
            drum.write(low);
            double hs = Math.sin(hornPhase), ds = Math.sin(drumPhase);
            double h = horn.read(2 + hornDepth * (1 + hs)) * (1 - 0.45 * d * (0.5 + 0.5 * Math.cos(hornPhase)));
            double b = drum.read(2 + drumDepth * (1 + ds)) * (1 - 0.25 * d * (0.5 + 0.5 * Math.cos(drumPhase)));
            double panH = 0.5 + 0.4 * d * hs, panD = 0.5 + 0.25 * d * ds;
            double outL = h * (1 - panH) * 2 * 0.7 + b * (1 - panD) * 2 * 0.7;
            double outR = h * panH * 2 * 0.7 + b * panD * 2 * 0.7;
            l[i] = (float) (l[i] * (1 - wet) + outL * wet);
            r[i] = (float) (r[i] * (1 - wet) + outR * wet);
        }
    }
}

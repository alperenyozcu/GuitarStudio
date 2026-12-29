package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Acoustic simulator: makes an electric guitar sound closer to an acoustic one. A magnetic
 * pickup is strong in the low mids and has no air; an acoustic has a body resonance down low,
 * scooped mids and a bright, sparkly top. So this pedal cuts and boosts those areas and adds
 * a tiny bit of "wood" (a very short room).
 */
final class Acoustic extends BuiltInPlugin {

    private final Param bodyAmt = add("body", "Gövde", 0, 10, 6, "");
    private final Param top = add("top", "Parlaklık", 0, 10, 6, "");
    private final Param level = add("level", "Seviye", 0, 10, 6, "");

    private final Dsp.Bq[] hp = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] body = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] scoop = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] air = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Bq[] sparkle = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.Line woodL = new Dsp.Line(), woodR = new Dsp.Line();

    Acoustic() {
        super("acoustic", "Akustik");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        for (int c = 0; c < 2; c++) { hp[c].reset(); body[c].reset(); scoop[c].reset(); air[c].reset(); sparkle[c].reset(); }
        woodL.prepare((int) (sr * 0.02) + 4);
        woodR.prepare((int) (sr * 0.02) + 4);
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double b = Dsp.unit(bodyAmt.get()), t = Dsp.unit(top.get());
        for (int c = 0; c < 2; c++) {
            hp[c].highPass(sr, 90, 0.7);
            body[c].peak(sr, 190, 1.2, 2 + 6 * b);
            scoop[c].peak(sr, 700, 0.8, -9);
            air[c].peak(sr, 3500, 0.8, 1 + 5 * t);
            sparkle[c].highShelf(sr, 8000, 2 + 6 * t);
        }
        double out = 0.6 * Dsp.gain(-15 + level.get() * 3);
        double d1 = sr * 0.0071, d2 = sr * 0.0113;
        for (int i = 0; i < n; i++) {
            double a = sparkle[0].run(air[0].run(scoop[0].run(body[0].run(hp[0].run(l[i])))));
            double z = sparkle[1].run(air[1].run(scoop[1].run(body[1].run(hp[1].run(r[i])))));
            woodL.write(a);
            woodR.write(z);
            double wl = woodL.read(d1) * 0.18 + woodL.read(d2) * 0.1;
            double wr = woodR.read(d2) * 0.18 + woodR.read(d1) * 0.1;
            l[i] = (float) ((a + wl) * out);
            r[i] = (float) ((z + wr) * out);
        }
    }
}

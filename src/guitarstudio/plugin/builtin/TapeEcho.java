package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Tape echo: the delay of the old machines that recorded on a loop of tape. Every repeat is
 * darker, a little thinner and slightly saturated by the tape; the tape speed wobbles
 * ("Yıpranma": wow and flutter), so the repeats waver in pitch. Turned up high, the repeats
 * grow into self-oscillation, which the tape saturation keeps under control.
 */
final class TapeEcho extends BuiltInPlugin {

    private static final double MAX_SECONDS = 1.1;

    private final Param time = addLog("time", "Süre", 60, 1000, 320, "ms");
    private final Param feedback = add("feedback", "Tekrar", 0, 110, 40, "%");
    private final Param wear = add("wear", "Yıpranma", 0, 100, 30, "%");
    private final Param mix = add("mix", "Karışım", 0, 100, 30, "%");

    private final Dsp.Line lineL = new Dsp.Line(), lineR = new Dsp.Line();
    private final Dsp.Bq[] lp = {new Dsp.Bq(), new Dsp.Bq()};
    private final Dsp.OnePole[] hp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private double smooth = -1, wow, flutter, fbL, fbR;
    private long noise = 12345;

    TapeEcho() {
        super("tape", "Tape Echo");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        int size = (int) (sr * MAX_SECONDS) + 8;
        lineL.prepare(size);
        lineR.prepare(size);
        for (int c = 0; c < 2; c++) { lp[c].lowPass(sr, 3200, 0.7); lp[c].reset(); hp[c].cutoff(sr, 140); hp[c].reset(); }
        smooth = -1;
        fbL = fbR = 0;
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        double sr = sampleRate();
        double target = time.get() * sr / 1000;
        if (smooth < 0) smooth = target;
        double fb = feedback.get() / 100.0, w = wear.get() / 100.0, wet = mix.get() / 100.0;
        double wowInc = 2 * Math.PI * 0.7 / sr, flutInc = 2 * Math.PI * 9 / sr;
        for (int i = 0; i < n; i++) {
            smooth += (target - smooth) * 0.00008; // a slow glide: the pitch-bending "tape" sound when the knob turns
            wow += wowInc;
            flutter += flutInc;
            if (wow > 2 * Math.PI) wow -= 2 * Math.PI;
            if (flutter > 2 * Math.PI) flutter -= 2 * Math.PI;
            noise = noise * 6364136223846793005L + 1442695040888963407L;
            double jitter = ((noise >>> 40) / (double) (1L << 24) - 0.5) * 0.15;
            double d = smooth * (1 + w * (0.004 * Math.sin(wow) + 0.0012 * Math.sin(flutter) + 0.0004 * jitter));
            double el = lineL.read(d), er = lineR.read(d);
            // the repeat goes back onto the tape: darker, thinner, saturated
            fbL = Dsp.soft(hp[0].high(lp[0].run(el)) * fb * 1.1);
            fbR = Dsp.soft(hp[1].high(lp[1].run(er)) * fb * 1.1);
            lineL.write(l[i] + fbL);
            lineR.write(r[i] + fbR);
            l[i] = (float) (l[i] * (1 - wet * 0.5) + el * wet);
            r[i] = (float) (r[i] * (1 - wet * 0.5) + er * wet);
        }
    }
}

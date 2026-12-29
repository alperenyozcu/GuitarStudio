package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Simple guitar EQ: low cut, bass shelf, sweepable mid, treble shelf. */
final class Equalizer extends BuiltInPlugin {

    private final Param lowCut = addLog("lowcut", "Alçak kesme", 20, 400, 70, "Hz");
    private final Param bass = add("bass", "Bas", -12, 12, 0, "dB");
    private final Param mid = add("mid", "Orta", -12, 12, 0, "dB");
    private final Param midFreq = addLog("midfreq", "Orta frekans", 200, 5000, 800, "Hz");
    private final Param treble = add("treble", "Tiz", -12, 12, 0, "dB");

    private final Biquad hp = new Biquad(), low = new Biquad(), peak = new Biquad(), high = new Biquad();
    private float lastLowCut = Float.NaN, lastBass, lastMid, lastMidFreq, lastTreble;

    Equalizer() {
        super("eq", "EQ");
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        lastLowCut = Float.NaN; // recompute coefficients for the new sample rate
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        updateCoefficients();
        hp.process(l, r, n);
        if (lastBass != 0) low.process(l, r, n);
        if (lastMid != 0) peak.process(l, r, n);
        if (lastTreble != 0) high.process(l, r, n);
    }

    /** Only when a knob moved: the math (cos, sin, pow) is too slow to run every sample. */
    private void updateCoefficients() {
        float lc = lowCut.get(), b = bass.get(), m = mid.get(), mf = midFreq.get(), t = treble.get();
        if (lc == lastLowCut && b == lastBass && m == lastMid && mf == lastMidFreq && t == lastTreble) return;
        double sr = sampleRate();
        hp.highPass(sr, lc, 0.707);
        low.lowShelf(sr, 120, b);
        peak.peak(sr, mf, 0.9, m);
        high.highShelf(sr, 4000, t);
        lastLowCut = lc;
        lastBass = b;
        lastMid = m;
        lastMidFreq = mf;
        lastTreble = t;
    }
}

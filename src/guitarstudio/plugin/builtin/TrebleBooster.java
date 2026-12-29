package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Treble booster, like the one-transistor germanium boxes of 60s British rock: it boosts the
 * upper frequencies a lot and the lows little, with a soft, slightly uneven clipping.
 * In front of an overdriven amp it cuts through the band.
 */
final class TrebleBooster extends ChannelPedal {

    private final Param level = add("level", "Seviye", 0, 10, 6, "");
    private final Param range = addLog("range", "Aralık", 300, 3000, 1200, "Hz");

    private final Dsp.OnePole[] hp = {new Dsp.OnePole(), new Dsp.OnePole()};
    private final Dsp.OnePole[] dc = {new Dsp.OnePole(), new Dsp.OnePole()};
    private double gain;

    TrebleBooster() {
        super("treble", "Treble Booster");
    }

    @Override protected void reset(double sr) { for (int c = 0; c < 2; c++) { hp[c].reset(); dc[c].reset(); } }

    @Override
    protected void update(double sr) {
        for (int c = 0; c < 2; c++) { hp[c].cutoff(sr, range.get()); dc[c].cutoff(sr, 10); }
        gain = Dsp.gain(level.get() * 2.4);  // up to +24 dB on the highs
    }

    @Override
    protected double sample(int ch, double x) {
        double highs = hp[ch].high(x);
        double y = x * 0.35 + highs * gain;
        y = Dsp.soft(y + 0.1) - Dsp.soft(0.1);  // germanium: slightly uneven
        return dc[ch].high(y) * 0.9;
    }
}

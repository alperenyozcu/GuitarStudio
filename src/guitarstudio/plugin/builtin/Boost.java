package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/** Clean boost: more level for solos, or to push an amp/drive harder. Tone tilts the highs. */
final class Boost extends ChannelPedal {

    private final Param level = add("level", "Seviye", 0, 20, 8, "dB");
    private final Param tone = add("tone", "Ton", -6, 6, 0, "dB");
    private final Dsp.Bq[] shelf = {new Dsp.Bq(), new Dsp.Bq()};
    private double g;

    Boost() {
        super("boost", "Boost");
    }

    @Override protected void reset(double sr) { for (Dsp.Bq b : shelf) b.reset(); }

    @Override
    protected void update(double sr) {
        g = Dsp.gain(level.get());
        for (Dsp.Bq b : shelf) b.highShelf(sr, 2000, tone.get());
    }

    @Override protected double sample(int ch, double x) { return shelf[ch].run(x) * g; }
}

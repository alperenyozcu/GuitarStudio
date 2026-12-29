package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Speaker cabinet (4x12 style) as a set of filters: the low resonance of the box, a dip in the
 * boxy low mids, the speaker's presence peak and its steep roll-off above a few kHz.
 * Without a cabinet an amp or distortion straight into the sound card sounds fizzy.
 */
final class Cabinet extends ChannelPedal {

    private final Param size = add("size", "Boyut", 0, 10, 5, "");
    private final Param bright = add("bright", "Parlaklık", 0, 10, 5, "");
    private final Param mix = add("mix", "Karışım", 0, 100, 100, "%");

    private final Dsp.Bq[][] f = new Dsp.Bq[2][6];
    private double wet;

    Cabinet() {
        super("cab", "Kabin");
        for (Dsp.Bq[] ch : f) for (int i = 0; i < ch.length; i++) ch[i] = new Dsp.Bq();
    }

    @Override protected void reset(double sr) { for (Dsp.Bq[] ch : f) for (Dsp.Bq b : ch) b.reset(); }

    @Override
    protected void update(double sr) {
        double s = Dsp.unit(size.get()), b = Dsp.unit(bright.get());
        double cut = 3000 * Math.pow(7.0 / 3.0, b);   // 3 .. 7 kHz
        for (Dsp.Bq[] ch : f) {
            ch[0].highPass(sr, 70, 0.7);
            ch[1].peak(sr, 140 - 50 * s, 1.4, 5);    // bigger box, lower thump
            ch[2].peak(sr, 450, 1.0, -4);
            ch[3].peak(sr, 2200, 1.2, 3);
            ch[4].lowPass(sr, cut, 0.5412);
            ch[5].lowPass(sr, cut, 1.3066);
        }
        wet = mix.get() / 100.0;
    }

    @Override
    protected double sample(int ch, double x) {
        Dsp.Bq[] c = f[ch];
        double y = x;
        for (Dsp.Bq b : c) y = b.run(y);
        return x + (y - x) * wet;
    }
}

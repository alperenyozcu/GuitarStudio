package guitarstudio.plugin.builtin;

import guitarstudio.model.Param;

/**
 * Wah: a narrow, resonant peak that moves between about 400 Hz and 2.2 kHz.
 * "Pedal" sets where it stands (a half-open "cocked" wah); "Otomatik" moves it with how hard
 * you pick (auto-wah / envelope filter), so funk rhythms quack without a foot pedal.
 */
final class Wah extends ChannelPedal {

    private final Param pedal = add("pedal", "Pedal", 0, 10, 5, "");
    private final Param auto = add("auto", "Otomatik", 0, 10, 0, "");
    private final Param reso = add("q", "Rezonans", 0, 10, 6, "");

    private final double[] low = new double[2], band = new double[2], env = new double[2];
    private double damp, att, rel, sr, pos, sens;

    Wah() {
        super("wah", "Wah");
    }

    @Override
    protected void reset(double rate) {
        for (int c = 0; c < 2; c++) { low[c] = band[c] = env[c] = 0; }
    }

    @Override
    protected void update(double rate) {
        sr = rate;
        damp = 1.0 / (2 + Dsp.unit(reso.get()) * 8);   // Q 2..10
        att = 1 - Math.exp(-1 / (0.004 * rate));
        rel = 1 - Math.exp(-1 / (0.15 * rate));
        pos = Dsp.unit(pedal.get());
        sens = Dsp.unit(auto.get());
    }

    @Override
    protected double sample(int ch, double x) {
        double a = Math.abs(x);
        env[ch] += (a - env[ch]) * (a > env[ch] ? att : rel);
        double p = Math.min(1, pos + sens * Math.min(1, env[ch] * 8));
        double fc = 400 * Math.pow(5.5, p);
        double f = 2 * Math.sin(Math.PI * fc / sr);
        // Chamberlin state-variable filter
        double high = x - low[ch] - 2 * damp * band[ch];
        band[ch] += f * high;
        low[ch] += f * band[ch];
        if (Math.abs(low[ch]) < 1e-25) low[ch] = 0;
        if (Math.abs(band[ch]) < 1e-25) band[ch] = 0;
        return band[ch] * 2 * damp * 2 + x * 0.15; // band peak: x2 at the centre frequency
    }
}

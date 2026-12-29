package guitarstudio.plugin.builtin;

/**
 * Base for pedals that treat left and right the same way, sample by sample.
 * update() reads the knobs once per block (filter coefficients etc.), then sample()
 * runs for every sample of each channel with that channel's own state.
 */
abstract class ChannelPedal extends BuiltInPlugin {

    ChannelPedal(String id, String name) {
        super(id, name);
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        reset(sr);
    }

    /** Clears all filter/delay state. sr is the new sample rate. */
    protected abstract void reset(double sr);

    /** Reads the knobs; called at the start of every block. */
    protected abstract void update(double sr);

    protected abstract double sample(int ch, double x);

    @Override
    public void process(float[] l, float[] r, int n) {
        update(sampleRate());
        for (int i = 0; i < n; i++) l[i] = (float) sample(0, l[i]);
        for (int i = 0; i < n; i++) r[i] = (float) sample(1, r[i]);
    }
}

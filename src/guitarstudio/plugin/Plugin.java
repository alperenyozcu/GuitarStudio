package guitarstudio.plugin;

/**
 * One effect in a track's plugin chain (max 5 per track, like the FL Studio mixer slots).
 *
 * Two kinds exist:
 *  - built-in effects written in Java (Delay, Reverb...), see {@link guitarstudio.plugin.builtin}
 *  - VST2 plugins installed on the computer (Guitar Rig, BIAS FX...), see {@link guitarstudio.plugin.vst}
 *
 * Threads: prepare() is called while the audio thread is not using the plugin;
 * process() is only called by the audio thread (or by the export, never both at once).
 */
public abstract class Plugin {

    /** Bypassed plugins are skipped: the sound passes through unchanged. */
    public volatile boolean bypassed;

    private volatile double sampleRate = 48000;
    private volatile int maxBlock = 2048;

    /** Name shown in the slot, e.g. "Delay" or "Guitar Rig 5". */
    public abstract String name();

    /** True for plugins that run native code (VST). The engine treats them more carefully. */
    public boolean isNative() { return false; }

    /** Sets sample rate and the largest block process() will be called with. */
    public final void prepare(double sampleRate, int maxBlock) {
        this.sampleRate = sampleRate;
        this.maxBlock = Math.max(1, maxBlock);
        onPrepare(sampleRate, this.maxBlock);
    }

    protected abstract void onPrepare(double sampleRate, int maxBlock);

    /** Processes n stereo samples in place. Must not allocate or block. */
    public abstract void process(float[] left, float[] right, int n);

    /** Frees everything. The plugin cannot be used afterwards. */
    public void close() {}

    public double sampleRate() { return sampleRate; }

    public int maxBlock() { return maxBlock; }
}

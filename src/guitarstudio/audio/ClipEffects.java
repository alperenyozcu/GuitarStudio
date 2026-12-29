package guitarstudio.audio;

import java.util.List;
import java.util.function.BooleanSupplier;

import guitarstudio.model.AudioData;
import guitarstudio.model.Clip;
import guitarstudio.model.ClipEffect;
import guitarstudio.model.Param;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.builtin.BuiltInPlugin;

/** Renders the effects of a single clip into memory. The recording's files are never changed. */
public final class ClipEffects {

    /** The effects a clip can have, in the order they are applied. */
    public static final List<String> IDS = List.of("noisegate", "compressor", "eq", "lofi", "chorus", "delay", "reverb");

    private static final int TAIL_SECONDS = 10;      // the longest echo that is kept after the end
    private static final float SILENCE = 0.001f;     // -60 dB
    private static final int BLOCK = 4096;

    private ClipEffects() {}

    /** The clip with its effects rendered (e.g. after opening a project). */
    public static Clip render(Clip c) {
        return c.withEffects(c.effects, render(c, c.effects, () -> false));
    }

    /**
     * The whole recording of the clip through the effects (null for an empty list, or when stop
     * became true). All of it, not only the audible part, so the clip can still be trimmed,
     * stretched and split without rendering again.
     */
    public static AudioData render(Clip c, List<ClipEffect> effects, BooleanSupplier stop) {
        if (effects.isEmpty()) return null;
        AudioData src = c.wet != null ? c.wet : c.data;
        int n = c.sourceLength(), rate = src.sampleRate;
        float[] left = new float[n + TAIL_SECONDS * rate], right = new float[left.length];
        System.arraycopy(src.channels[0], 0, left, 0, n);
        System.arraycopy(src.channels[src.channelCount() > 1 ? 1 : 0], 0, right, 0, n);

        float[] l = new float[BLOCK], r = new float[BLOCK];
        for (ClipEffect e : effects) {
            BuiltInPlugin p = plugin(e);
            p.prepare(rate, BLOCK);
            for (int at = 0; at < left.length; at += BLOCK) {
                if (stop.getAsBoolean()) return null;
                int len = Math.min(BLOCK, left.length - at);
                System.arraycopy(left, at, l, 0, len);
                System.arraycopy(right, at, r, 0, len);
                p.process(l, r, len);
                System.arraycopy(l, 0, left, at, len);
                System.arraycopy(r, 0, right, at, len);
            }
        }
        int end = left.length;
        while (end > n && Math.abs(left[end - 1]) < SILENCE && Math.abs(right[end - 1]) < SILENCE) end--;
        AudioData out = new AudioData(new float[][]{java.util.Arrays.copyOf(left, end), java.util.Arrays.copyOf(right, end)}, rate, null);
        out.peaks(); // the waveform is ready before it is drawn
        return out;
    }

    /** A plugin with the effect's settings (its knobs are shown in the effects window). */
    public static BuiltInPlugin plugin(ClipEffect e) {
        BuiltInPlugin p = BuiltIns.create(e.id());
        e.settings().forEach((key, v) -> {
            Param k = p.param(key);
            if (k != null) k.set(v);
        });
        return p;
    }

    public static ClipEffect settingsOf(BuiltInPlugin p) {
        java.util.Map<String, Float> m = new java.util.TreeMap<>();
        for (Param k : p.params()) m.put(k.key, k.get());
        return new ClipEffect(p.id(), m);
    }
}

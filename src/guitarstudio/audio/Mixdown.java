package guitarstudio.audio;

import guitarstudio.model.Clip;
import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.builtin.BuiltInPlugin;

/** Renders the project to stereo samples without the sound card (for export). */
public final class Mixdown {

    private Mixdown() {}

    public static float[][] mix(Project project, long from, long to) {
        return mix(project, from, to, null);
    }

    /**
     * Mixes all audible tracks in [from, to) through their plugins, volume, pan, mute and solo,
     * then applies the master volume. Same math as AudioEngine, minus the smoothing.
     * engine may be null; when given, the live sound stops using the VST plugins meanwhile.
     */
    public static float[][] mix(Project project, long from, long to, AudioEngine engine) {
        return mix(project, from, to, engine, null);
    }

    /**
     * Like mix(), but with only != null exactly those tracks are mixed (mute and solo are
     * ignored then: the user picked them). Used for the sound of a video.
     * from may be negative (a video that starts during the count-in): that part is silence.
     */
    public static synchronized float[][] mix(Project project, long from, long to, AudioEngine engine, java.util.Set<Track> only) {
        int n = (int) Math.max(0, to - from);
        float[][] out = new float[2][n];
        boolean anySolo = project.anySolo();
        try {
            if (engine != null) engine.setNativePluginsBusy(true);
            for (Track t : project.tracks()) {
                if (only != null ? !only.contains(t) : (t.muted || (anySolo && !t.solo))) continue;
                float[][] st = processed(t, from, to, project.sampleRate);
                float vol = t.volume.get() <= t.volume.min ? 0f : AudioEngine.dbToGain(t.volume.get());
                float p = t.pan.get() / 100f;
                float gl = vol * Math.min(1f, 1f - p), gr = vol * Math.min(1f, 1f + p);
                for (int i = 0; i < n; i++) {
                    out[0][i] += st[0][i] * gl;
                    out[1][i] += st[1][i] * gr;
                }
            }
        } finally {
            if (engine != null) engine.setNativePluginsBusy(false);
        }
        float mv = project.masterVolume.get() <= project.masterVolume.min ? 0f : AudioEngine.dbToGain(project.masterVolume.get());
        for (float[] ch : out) for (int i = 0; i < n; i++) ch[i] *= mv;
        return out;
    }

    public static float[][] track(Track t, long from, long to, boolean raw) {
        return track(t, from, to, raw, 48000, null);
    }

    /**
     * One track on its own. raw = true is the recording as it is: no plugins, no volume/pan,
     * mono tracks stay mono. Otherwise it goes through the plugins and the mixer settings.
     */
    public static synchronized float[][] track(Track t, long from, long to, boolean raw, int sampleRate, AudioEngine engine) {
        int n = (int) Math.max(0, to - from);
        if (raw) {
            boolean stereo = false;
            for (Clip c : t.clips()) if (c.data.channelCount() > 1) stereo = true;
            float[][] out = new float[stereo ? 2 : 1][n];
            addClips(t, from, to, out);
            return out;
        }
        float[][] st;
        try {
            if (engine != null) engine.setNativePluginsBusy(true);
            st = processed(t, from, to, sampleRate);
        } finally {
            if (engine != null) engine.setNativePluginsBusy(false);
        }
        float vol = t.volume.get() <= t.volume.min ? 0f : AudioEngine.dbToGain(t.volume.get());
        float p = t.pan.get() / 100f;
        float gl = vol * Math.min(1f, 1f - p), gr = vol * Math.min(1f, 1f + p);
        for (int i = 0; i < n; i++) {
            st[0][i] *= gl;
            st[1][i] *= gr;
        }
        return st;
    }

    /**
     * The track's clips as stereo, through its plugin slots. Clips recorded with their effects
     * (Clip.wet) are added after the plugins, exactly as they were heard.
     */
    private static float[][] processed(Track t, long from, long to, int sampleRate) {
        int n = (int) Math.max(0, to - from);
        float[][] st = new float[2][n];
        addClips(t, from, to, st, false);
        runPlugins(t, st, n, sampleRate);
        addClips(t, from, to, st, true);
        return st;
    }

    private static void runPlugins(Track t, float[][] st, int n, int sampleRate) {
        for (Plugin p : t.plugins()) {
            if (p == null || p.bypassed) continue;
            if (p instanceof BuiltInPlugin) {
                // a fresh copy, so the live sound keeps its own delay/reverb tails
                BuiltInPlugin copy = ((BuiltInPlugin) p).copy();
                copy.prepare(sampleRate, 4096);
                processInBlocks(copy, st, n, 4096);
            } else {
                processInBlocks(p, st, n, p.maxBlock());
            }
        }
    }

    private static void processInBlocks(Plugin p, float[][] st, int n, int block) {
        float[] l = new float[block], r = new float[block];
        for (int off = 0; off < n; off += block) {
            int len = Math.min(block, n - off);
            System.arraycopy(st[0], off, l, 0, len);
            System.arraycopy(st[1], off, r, 0, len);
            p.process(l, r, len);
            System.arraycopy(l, 0, st[0], off, len);
            System.arraycopy(r, 0, st[1], off, len);
        }
    }

    /** The recordings as they are (clean guitar, without the clips' own effects, volume and fades); with one output channel stereo clips are folded to mono. */
    private static void addClips(Track t, long from, long to, float[][] out) {
        for (Clip c : t.clips()) addClip(c, c.data, false, from, to, out);
    }

    /** wet = false: the clips that go through the plugins; true: the ones recorded with their effects. */
    private static void addClips(Track t, long from, long to, float[][] out, boolean wet) {
        for (Clip c : t.clips()) {
            if (wet == (c.wet != null)) addClip(c, c.sound(), c.shaped(), from, to, out);
        }
    }

    private static void addClip(Clip c, guitarstudio.model.AudioData data, boolean shaped, long from, long to, float[][] out) {
        // the clean recording ends before the tail of the clip's effects
        long a = Math.max(from, c.start), b = Math.min(Math.min(to, c.end()), c.start + data.length() - c.offset);
        if (b <= a) return;
        int dst = (int) (a - from), src = c.offset + (int) (a - c.start), len = (int) (b - a);
        float[][] ch = data.channels;
        float[] l = ch[0], r = ch.length > 1 ? ch[1] : ch[0];
        if (out.length == 1) {
            for (int i = 0; i < len; i++) out[0][dst + i] += (l[src + i] + r[src + i]) * 0.5f;
        } else {
            for (int i = 0; i < len; i++) {
                float g = shaped ? c.gainAt((int) (a - c.start) + i) : 1f;
                out[0][dst + i] += l[src + i] * g;
                out[1][dst + i] += r[src + i] * g;
            }
        }
    }

    public static float peakDb(float[][] ch) {
        float p = 0;
        for (float[] c : ch) for (float v : c) p = Math.max(p, Math.abs(v));
        return p <= 1e-9f ? -120f : (float) (20 * Math.log10(p));
    }
}

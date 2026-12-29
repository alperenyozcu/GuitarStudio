package guitarstudio.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import guitarstudio.plugin.Plugin;

/**
 * One channel of the project (e.g. "Elektro gitar").
 *
 * Threading: the UI changes these fields, the audio thread reads them every buffer.
 * The clip list is copy-on-write: we always assign a new array, never modify the old one.
 */
public final class Track {
    public final String id;
    public volatile String name;
    public volatile int input = 0;          // ASIO input channel index, -1 = no input
    public volatile boolean armed;          // "K": ready to record
    public volatile boolean muted;          // "M": silenced
    public volatile boolean solo;
    public volatile boolean monitor = true; // hear the live input while armed
    public volatile boolean inVideo = true; // its sound goes into camera videos (playback and MP4 export)

    public final Param volume = new Param("volume", "Seviye", -60, 6, 0, "dB");
    public final Param pan = new Param("pan", "Pan", -100, 100, 0, "");

    private volatile Clip[] clips = new Clip[0];

    /** Effect slots, played top to bottom. Empty slots are null. Copy-on-write like the clips. */
    public static final int MAX_PLUGINS = 5;
    private volatile Plugin[] plugins = new Plugin[MAX_PLUGINS];

    // Written by the audio thread for the meters (peak, 0..1+).
    public volatile float meterL, meterR, meterInput;

    // Audio-thread-only state: smoothed gains so fader moves do not crackle.
    public float smoothL, smoothR;

    public Track(String name) {
        this(UUID.randomUUID().toString().substring(0, 8), name);
    }

    public Track(String id, String name) {
        this.id = id;
        this.name = name;
    }

    public Plugin[] plugins() { return plugins; }

    public void setPlugin(int slot, Plugin p) {
        Plugin[] a = plugins.clone();
        a[slot] = p;
        plugins = a;
    }

    /** Index of the first empty slot, or -1 when all 5 are used. */
    public int firstFreeSlot() {
        Plugin[] a = plugins;
        for (int i = 0; i < a.length; i++) if (a[i] == null) return i;
        return -1;
    }

    public int pluginCount() {
        int n = 0;
        for (Plugin p : plugins) if (p != null) n++;
        return n;
    }

    public Clip[] clips() { return clips; }

    public void setClips(List<Clip> list) { clips = list.toArray(new Clip[0]); }

    public void addClip(Clip c) {
        List<Clip> list = new ArrayList<>(List.of(clips));
        list.add(c);
        setClips(list);
    }

    /** Removes audio in [from, to): clips are trimmed or split. Used when recording over old takes. */
    public void clearRange(long from, long to) {
        List<Clip> list = new ArrayList<>();
        for (Clip c : clips) {
            if (c.end() <= from || c.start >= to) { list.add(c); continue; }
            Clip before = c.slice(c.start, from);
            Clip after = c.slice(to, c.end());
            if (before != null) list.add(before);
            if (after != null) list.add(after);
        }
        setClips(list);
    }

    /** Puts clips in the place of others in one step. Returns false (and does nothing) when one of old is not on the track. */
    public boolean swapClips(List<Clip> old, List<Clip> with) {
        List<Clip> list = new ArrayList<>(List.of(clips));
        if (!list.containsAll(old)) return false;
        int at = old.isEmpty() ? list.size() : list.indexOf(old.get(0));
        list.addAll(at, with);
        list.removeAll(old);
        setClips(list);
        return true;
    }

    public long end() {
        long e = 0;
        for (Clip c : clips) e = Math.max(e, c.end());
        return e;
    }
}

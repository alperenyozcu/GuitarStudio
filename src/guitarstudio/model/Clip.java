package guitarstudio.model;

import java.util.List;

/**
 * A piece of audio placed on a track's timeline. Immutable: editing creates a new Clip,
 * so the audio thread never sees a half-changed clip.
 *
 * A recorded clip can also carry wet: the sound that came out of the track's plugins
 * (the tone and its pedals) while it was recorded, sample for sample in step with data.
 * Such a clip plays wet and skips the plugins, so playback, mix and export sound exactly
 * as it was heard while playing, even after the tone is changed. data stays the clean
 * guitar (for the "raw" stem export).
 *
 * The user's own changes to a clip never touch the files: volume and fades are applied while
 * it plays, and its effects are rendered into processed (see audio.ClipEffects), which starts
 * at the same sample as data but can be longer (the tail of a reverb).
 *
 * All positions are in samples.
 */
public final class Clip {
    public final AudioData data;
    /** The sound after the plugins at recording time, or null (play data through the plugins). */
    public final AudioData wet;
    public final long start;    // timeline position of the clip's first audible sample
    public final int offset;    // where playback starts inside data (and wet)
    public final int length;    // number of samples played
    public final String name;

    public final float gainDb;
    public final int fadeIn, fadeOut;
    public final List<ClipEffect> effects;
    /** The clip's sound through its effects, or null when it has none. */
    public final AudioData processed;
    private final float gain;

    public Clip(AudioData data, long start, int offset, int length, String name) {
        this(data, start, offset, length, name, null);
    }

    public Clip(AudioData data, long start, int offset, int length, String name, AudioData wet) {
        this(data, wet, start, offset, length, name, 0, 0, 0, List.of(), null);
    }

    private Clip(AudioData data, AudioData wet, long start, int offset, int length, String name,
                 float gainDb, int fadeIn, int fadeOut, List<ClipEffect> effects, AudioData processed) {
        this.data = data;
        this.wet = wet;
        this.processed = processed;
        this.effects = List.copyOf(effects);
        this.start = Math.max(0, start);
        this.offset = Math.max(0, offset);
        this.length = Math.max(0, Math.min(length, soundLength() - this.offset));
        this.name = name;
        this.gainDb = gainDb;
        this.gain = (float) Math.pow(10, gainDb / 20);
        this.fadeIn = Math.max(0, Math.min(fadeIn, this.length));
        this.fadeOut = Math.max(0, Math.min(fadeOut, this.length - this.fadeIn));
    }

    public long end() { return start + length; }

    /** What is played (before volume and fades). */
    public AudioData sound() { return processed != null ? processed : wet != null ? wet : data; }

    /** Samples of the recording itself, without the tail of the effects. */
    public int sourceLength() { return wet != null ? Math.min(data.length(), wet.length()) : data.length(); }

    /** The most a clip can be stretched to: offset + length never goes past it. */
    public int soundLength() { return processed != null ? processed.length() : sourceLength(); }

    /** False when the samples are played as they are. */
    public boolean shaped() { return gainDb != 0 || fadeIn > 0 || fadeOut > 0; }

    /** Volume and fades at the clip's i-th sample. */
    public float gainAt(int i) {
        float g = gain;
        if (i < fadeIn) g *= curve(i / (float) fadeIn);
        if (length - i <= fadeOut) g *= curve((length - 1 - i) / (float) fadeOut);
        return g;
    }

    /** A soft start and a soft landing; the two directions add up to 1 (for crossfades). */
    private static float curve(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** Highest sample of the played part, before volume and fades. */
    public float peak() {
        float p = 0;
        for (float[] ch : sound().channels) for (int i = offset; i < offset + length; i++) p = Math.max(p, Math.abs(ch[i]));
        return p;
    }

    public Clip moveTo(long newStart) { return new Clip(data, wet, newStart, offset, length, name, gainDb, fadeIn, fadeOut, effects, processed); }

    public Clip rename(String newName) { return new Clip(data, wet, start, offset, length, newName, gainDb, fadeIn, fadeOut, effects, processed); }

    public Clip withLevels(float newGainDb, int newFadeIn, int newFadeOut) {
        return new Clip(data, wet, start, offset, length, name, newGainDb, newFadeIn, newFadeOut, effects, processed);
    }

    /**
     * The clip with other effects; sound is what ClipEffects.render() made of them (null for none).
     * A clip that ran to the end of its recording also gets the new tail (or loses the old one).
     */
    public Clip withEffects(List<ClipEffect> list, AudioData sound) {
        boolean toEnd = offset + length >= sourceLength();
        return new Clip(data, wet, start, offset, toEnd ? Integer.MAX_VALUE : length, name, gainDb, fadeIn, fadeOut, list, sound);
    }

    /**
     * The same take without its recorded effects: it plays through the track's plugins again.
     * The clip's own effects have to be rendered again afterwards.
     */
    public Clip withoutWet() { return new Clip(data, null, start, offset, length, name, gainDb, fadeIn, fadeOut, effects, null); }

    /** Moves the clip's edges without moving its sound: as far as the recording goes, never shorter than min. */
    public Clip trimStart(long to, int min) {
        long d = Math.max(-Math.min(offset, start), Math.min(to - start, length - min));
        return new Clip(data, wet, start + d, (int) (offset + d), (int) (length - d), name, gainDb, fadeIn, fadeOut, effects, processed);
    }

    public Clip trimEnd(long to, int min) {
        int len = (int) Math.max(min, Math.min(to - start, soundLength() - offset));
        return new Clip(data, wet, start, offset, len, name, gainDb, fadeIn, fadeOut, effects, processed);
    }

    /** The part of this clip that lies inside [from, to) on the timeline, or null. Fades stay at the outer ends. */
    public Clip slice(long from, long to) {
        long a = Math.max(start, from), b = Math.min(end(), to);
        if (b <= a) return null;
        return new Clip(data, wet, a, offset + (int) (a - start), (int) (b - a), name, gainDb,
                a == start ? fadeIn : 0, b == end() ? fadeOut : 0, effects, processed);
    }
}

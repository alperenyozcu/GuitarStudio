package guitarstudio.tone;

import static guitarstudio.tone.Tone.of;
import static guitarstudio.tone.Tone.off;
import static guitarstudio.tone.Tone.p;

import java.util.List;

/**
 * Ready-made tones. The settings follow common starting points from amp and pedal guides,
 * for example: clean amp around Bass 6 / Mid 5 / Treble 6 / Presence 4; rock crunch
 * 5 / 6 / 5 / 5; blues drive Gain 5 / Bass 6 / Mid 7 / Treble 6; high-gain metal with
 * scooped mids (bass and treble up, middle down); a screamer for blues at Drive 2-3,
 * Tone 4-5, Level 7, and as a metal "tightener" at Drive 0, Level 10; slapback echo at
 * 80-140 ms with no repeats; dotted-eighth delay at 3/4 of a beat (375 ms at 120 BPM).
 * They are only starting points: every guitar and pickup sounds different.
 */
final class FactoryTones {

    /** How many tones the first version had; the ones after it were added later. */
    static final int FIRST_VERSION_COUNT = 15;

    /**
     * The factory banks (folders) in their order, and which bank each ready-made tone is in.
     * The names are Turkish like every key; the screens show them through tr().
     */
    static final List<String> BANKS = List.of("Temiz", "Blues", "Rock", "Metal", "Solo", "Funk", "Caz", "Country",
            "Pop / Indie", "Ambient", "Deneysel");

    /** Banks of the first tones (first()); the later ones carry their bank in MORE. */
    private static final java.util.Map<String, String> FIRST_BANKS = java.util.Map.ofEntries(
            java.util.Map.entry("Temiz", "Temiz"), java.util.Map.entry("Parlak temiz + chorus", "Temiz"),
            java.util.Map.entry("Akustik", "Temiz"), java.util.Map.entry("Rotary / org", "Temiz"),
            java.util.Map.entry("Looper pratik", "Temiz"),
            java.util.Map.entry("Blues crunch", "Blues"), java.util.Map.entry("Rockabilly slapback", "Blues"),
            java.util.Map.entry("Surf tremolo", "Blues"), java.util.Map.entry("60'lar fuzz", "Blues"),
            java.util.Map.entry("Rock crunch", "Rock"), java.util.Map.entry("Hard rock solo", "Rock"),
            java.util.Map.entry("Grunge", "Rock"),
            java.util.Map.entry("Metal", "Metal"), java.util.Map.entry("Modern / djent", "Metal"),
            java.util.Map.entry("Metal (Metal pedalı)", "Metal"),
            java.util.Map.entry("Funk wah", "Funk"), java.util.Map.entry("Oktav funk", "Funk"),
            java.util.Map.entry("Ambient", "Ambient"), java.util.Map.entry("Shoegaze", "Ambient"),
            java.util.Map.entry("Noktalı sekizlik delay", "Ambient"), java.util.Map.entry("Keman swell", "Ambient"),
            java.util.Map.entry("Lo-fi bant", "Ambient"));

    /** The factory bank of a ready-made tone, or "" for any other name. */
    static String bank(String toneName) {
        String b = FIRST_BANKS.get(toneName);
        if (b != null) return b;
        for (Bank k : MoreTones.BANKS) for (Tone t : k.tones()) if (t.name.equals(toneName)) return k.name();
        return "";
    }

    /** A factory bank and the tones that came into it with the larger collection (MoreTones). */
    record Bank(String name, List<Tone> tones) {
        static Bank of(String name, Tone... tones) { return new Bank(name, List.of(tones)); }
    }

    /**
     * Raised when the settings of ready-made tones are improved. A library saved with a
     * lower number gets the new settings for the tones refreshable() names, if the user
     * never edited them.
     */
    static final int REVISION = 2;

    /**
     * The current settings of a ready-made tone that may replace an unedited stored copy,
     * or null. Only the MoreTones collection: those tones always had dates, so "never
     * edited" is known for sure.
     */
    static Tone refreshable(String toneName) {
        for (Bank k : MoreTones.BANKS) for (Tone t : k.tones()) if (t.name.equals(toneName)) return t;
        return null;
    }

    private FactoryTones() {}

    /**
     * Every ready-made tone in a fixed order: the first ones, then the collection in
     * MoreTones. New tones are only ever appended: ToneLibrary offers the ones after the
     * count it saved last time.
     */
    static List<Tone> all() {
        List<Tone> out = new java.util.ArrayList<>(first());
        for (Bank k : MoreTones.BANKS) out.addAll(k.tones());
        return out;
    }

    private static List<Tone> first() {
        return List.of(
                of("Temiz",
                        p("noisegate", "threshold", -62, "release", 120),
                        p("compressor", "threshold", -26, "ratio", 3, "attack", 12, "release", 160, "makeup", 4),
                        p("amp", "gain", 1.5, "bass", 6, "mid", 5, "treble", 6, "presence", 4, "master", 6),
                        p("cab", "size", 5, "bright", 6),
                        off("chorus", "rate", 0.8, "depth", 35, "mix", 30),
                        p("reverb", "size", 45, "damping", 45, "predelay", 10, "mix", 16)),
                of("Parlak temiz + chorus",
                        p("compressor", "threshold", -28, "ratio", 4, "attack", 8, "release", 150, "makeup", 6),
                        p("amp", "gain", 1.5, "bass", 5, "mid", 4, "treble", 7, "presence", 6, "master", 6),
                        p("cab", "size", 5, "bright", 7),
                        p("chorus", "rate", 0.7, "depth", 50, "mix", 50),
                        p("delay", "time", 380, "feedback", 25, "tone", 4000, "mix", 18),
                        p("reverb", "size", 55, "damping", 40, "predelay", 15, "mix", 22)),
                of("Blues crunch",
                        p("noisegate", "threshold", -60, "release", 100),
                        p("overdrive", "drive", 2.5, "tone", 4.5, "level", 7),
                        p("amp", "gain", 4.5, "bass", 6, "mid", 7, "treble", 6, "presence", 6, "master", 5),
                        p("cab", "size", 6, "bright", 5),
                        p("reverb", "size", 40, "damping", 50, "predelay", 10, "mix", 15)),
                of("Rock crunch",
                        p("noisegate", "threshold", -58, "release", 90),
                        p("amp", "gain", 6, "bass", 5, "mid", 6, "treble", 5, "presence", 5, "master", 6),
                        p("cab", "size", 6, "bright", 5),
                        off("boost", "level", 6, "tone", 1),
                        p("reverb", "size", 35, "damping", 50, "predelay", 8, "mix", 12)),
                of("Hard rock solo",
                        p("noisegate", "threshold", -55, "release", 80),
                        p("overdrive", "drive", 1, "tone", 6, "level", 8),
                        p("amp", "gain", 8, "bass", 5, "mid", 7, "treble", 6, "presence", 6, "master", 6),
                        p("cab", "size", 6, "bright", 5),
                        p("delay", "time", 380, "feedback", 30, "tone", 3500, "mix", 25),
                        p("reverb", "size", 45, "damping", 50, "predelay", 20, "mix", 15)),
                of("Metal",
                        p("noisegate", "threshold", -50, "release", 60),
                        p("overdrive", "drive", 0, "tone", 6, "level", 10),
                        p("amp", "gain", 9.5, "bass", 6, "mid", 3.5, "treble", 6.5, "presence", 6, "master", 6.5),
                        p("cab", "size", 7, "bright", 5),
                        p("eq", "lowcut", 90, "bass", 0, "mid", 0, "midfreq", 800, "treble", 0)),
                of("Modern / djent",
                        p("noisegate", "threshold", -45, "release", 40),
                        p("overdrive", "drive", 0, "tone", 7, "level", 10),
                        p("amp", "gain", 8, "bass", 4, "mid", 6, "treble", 6, "presence", 7, "master", 5.75),
                        p("cab", "size", 6, "bright", 6),
                        p("eq", "lowcut", 110, "bass", -1, "mid", 2, "midfreq", 1200, "treble", 0)),
                of("Grunge",
                        p("noisegate", "threshold", -55, "release", 80),
                        p("distortion", "drive", 7, "tone", 4, "level", 5),
                        p("amp", "gain", 4, "bass", 6, "mid", 5, "treble", 5, "presence", 5, "master", 5),
                        p("cab", "size", 7, "bright", 4),
                        off("chorus", "rate", 0.5, "depth", 40, "mix", 40)),
                of("60'lar fuzz",
                        p("noisegate", "threshold", -54, "release", 120),
                        p("fuzz", "sustain", 7, "tone", 6, "level", 5),
                        p("amp", "gain", 3, "bass", 5, "mid", 6, "treble", 6, "presence", 5, "master", 5),
                        p("cab", "size", 5, "bright", 5),
                        p("reverb", "size", 35, "damping", 50, "predelay", 10, "mix", 15)),
                of("Rockabilly slapback",
                        p("compressor", "threshold", -24, "ratio", 4, "attack", 10, "release", 120, "makeup", 5),
                        p("amp", "gain", 3, "bass", 5, "mid", 6, "treble", 7, "presence", 6, "master", 5.5),
                        p("cab", "size", 4, "bright", 6),
                        p("delay", "time", 120, "feedback", 0, "tone", 5000, "mix", 35),
                        p("reverb", "size", 30, "damping", 40, "predelay", 0, "mix", 10)),
                of("Noktalı sekizlik delay",
                        p("noisegate", "threshold", -60, "release", 150),
                        p("compressor", "threshold", -26, "ratio", 3, "attack", 10, "release", 150, "makeup", 4),
                        p("amp", "gain", 3.5, "bass", 4, "mid", 5, "treble", 7, "presence", 6, "master", 5.5),
                        p("cab", "size", 5, "bright", 6),
                        p("delay", "time", 375, "feedback", 40, "tone", 5000, "mix", 45),
                        p("reverb", "size", 50, "damping", 40, "predelay", 15, "mix", 20)),
                of("Funk wah",
                        p("compressor", "threshold", -30, "ratio", 5, "attack", 5, "release", 100, "makeup", 7),
                        p("wah", "pedal", 1.5, "auto", 7, "q", 7),
                        p("amp", "gain", 1.5, "bass", 5, "mid", 5, "treble", 6, "presence", 5, "master", 6),
                        p("cab", "size", 5, "bright", 6)),
                of("Surf tremolo",
                        p("amp", "gain", 2, "bass", 5, "mid", 5, "treble", 7, "presence", 6, "master", 5.5),
                        p("cab", "size", 5, "bright", 6),
                        p("tremolo", "rate", 6, "depth", 60, "shape", 20),
                        p("reverb", "size", 70, "damping", 20, "predelay", 5, "mix", 40)),
                of("Ambient",
                        p("noisegate", "threshold", -60, "release", 250),
                        p("compressor", "threshold", -26, "ratio", 3, "attack", 15, "release", 200, "makeup", 4),
                        p("amp", "gain", 2, "bass", 5, "mid", 5, "treble", 6, "presence", 5, "master", 5),
                        p("cab", "size", 5, "bright", 5),
                        p("chorus", "rate", 0.4, "depth", 40, "mix", 30),
                        p("delay", "time", 520, "feedback", 55, "tone", 3000, "mix", 40),
                        p("reverb", "size", 90, "damping", 50, "predelay", 30, "mix", 45)),
                of("Shoegaze",
                        p("noisegate", "threshold", -54, "release", 200),
                        p("fuzz", "sustain", 8, "tone", 5, "level", 3),
                        p("cab", "size", 6, "bright", 4),
                        p("flanger", "rate", 0.15, "depth", 80, "feedback", 40, "mix", 40),
                        p("delay", "time", 450, "feedback", 50, "tone", 3000, "mix", 35),
                        p("reverb", "size", 95, "damping", 40, "predelay", 20, "mix", 45)),
                of("Akustik",
                        p("compressor", "threshold", -28, "ratio", 4, "attack", 8, "release", 150, "makeup", 5),
                        p("acoustic", "body", 6, "top", 6, "level", 6),
                        p("reverb", "size", 40, "damping", 40, "predelay", 10, "mix", 15)),
                of("Rotary / org",
                        p("amp", "gain", 3, "bass", 5, "mid", 6, "treble", 6, "presence", 5, "master", 5),
                        p("cab", "size", 5, "bright", 5),
                        p("rotary", "speed", 1, "depth", 70, "drive", 3, "mix", 100),
                        p("reverb", "size", 45, "damping", 45, "predelay", 10, "mix", 15)),
                of("Oktav funk",
                        p("compressor", "threshold", -28, "ratio", 5, "attack", 5, "release", 100, "makeup", 6),
                        p("octave", "sub", 70, "up", 0, "dry", 80),
                        p("amp", "gain", 2, "bass", 5, "mid", 6, "treble", 6, "presence", 5, "master", 5.5),
                        p("cab", "size", 5, "bright", 5)),
                of("Metal (Metal pedalı)",
                        p("noisegate", "threshold", -48, "release", 50),
                        p("metal", "gain", 7, "low", 3, "mid", 1, "midfreq", 800, "high", 2, "level", 5),
                        p("cab", "size", 7, "bright", 5),
                        p("doubler", "time", 25, "drift", 40, "width", 80)),
                of("Keman swell",
                        p("swell", "threshold", -48, "rise", 500),
                        p("amp", "gain", 4, "bass", 5, "mid", 6, "treble", 5, "presence", 5, "master", 5),
                        p("cab", "size", 6, "bright", 4),
                        p("delay", "time", 480, "feedback", 45, "tone", 3000, "mix", 35),
                        p("reverb", "size", 85, "damping", 50, "predelay", 25, "mix", 40)),
                of("Lo-fi bant",
                        p("amp", "gain", 2.5, "bass", 5, "mid", 5, "treble", 5, "presence", 4, "master", 5),
                        p("cab", "size", 5, "bright", 4),
                        p("vibrato", "rate", 1.2, "depth", 20),
                        p("lofi", "bits", 10, "rate", 16000, "mix", 60),
                        p("tape", "time", 340, "feedback", 35, "wear", 50, "mix", 30)),
                of("Looper pratik",
                        p("noisegate", "threshold", -60, "release", 100),
                        p("amp", "gain", 2, "bass", 6, "mid", 5, "treble", 6, "presence", 4, "master", 6),
                        p("cab", "size", 5, "bright", 6),
                        p("reverb", "size", 40, "damping", 45, "predelay", 10, "mix", 14),
                        p("looper", "level", 100, "keep", 100)));
    }
}

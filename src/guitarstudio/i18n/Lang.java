package guitarstudio.i18n;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * The program's language: Turkish (default) or English.
 *
 * Every text on screen is written in Turkish in the code and passed through tr():
 *     tr("Kaydet")                          -> "Save" in English
 *     tr("{0} kanalı silindi.", track.name)  -> "Track {0} deleted." with {0} filled in
 * The English texts are in en.txt next to this class: pairs of lines "tr: ..." / "en: ...".
 * A text without an English line is shown in Turkish (nothing breaks).
 *
 * The language is read once at start-up; changing it in Ayarlar restarts the program,
 * so every screen is built in the new language from the start.
 */
public final class Lang {

    public enum Language {
        TR("tr", "Türkçe"), EN("en", "English");

        public final String code, label;

        Language(String code, String label) {
            this.code = code;
            this.label = label;
        }

        static Language of(String code) {
            for (Language l : values()) if (l.code.equalsIgnoreCase(code)) return l;
            return TR;
        }
    }

    private static final String PREF = "language";
    private static final Language CURRENT = startLanguage();
    private static final Map<String, String> ENGLISH = CURRENT == Language.EN ? read("en.txt") : Map.of();

    private Lang() {}

    /** -Dguitarstudio.lang=en (tests) or the saved choice. */
    private static Language startLanguage() {
        String forced = System.getProperty("guitarstudio.lang");
        if (forced != null) return Language.of(forced);
        return Language.of(prefs().get(PREF, Language.TR.code));
    }

    private static Preferences prefs() { return Preferences.userRoot().node("guitarstudio"); }

    /** The language the program is running in. */
    public static Language current() { return CURRENT; }

    public static boolean english() { return CURRENT == Language.EN; }

    /** The language chosen in Ayarlar (used from the next start). */
    public static Language saved() { return Language.of(prefs().get(PREF, Language.TR.code)); }

    public static void save(Language l) { prefs().put(PREF, l.code); }

    /** The text in the current language. */
    public static String tr(String turkish) {
        if (turkish == null || CURRENT == Language.TR) return turkish;
        String en = ENGLISH.get(turkish);
        return en != null ? en : turkish;
    }

    /** Like tr(text), then {0}, {1}... are replaced by the arguments. */
    public static String tr(String turkish, Object... args) {
        String s = tr(turkish);
        for (int i = 0; i < args.length; i++) s = s.replace("{" + i + "}", String.valueOf(args[i]));
        return s;
    }

    /** Has this text an English line? (for the test that finds missing ones) */
    public static boolean translated(String turkish) {
        return read("en.txt").containsKey(turkish);
    }

    /** The decimal mark: comma in Turkish (1,5), point in English (1.5). */
    public static char decimalMark() { return CURRENT == Language.TR ? ',' : '.'; }

    /** A number written with '.' gets the decimal comma in Turkish. */
    public static String decimal(String number) {
        return CURRENT == Language.TR ? number.replace('.', ',') : number;
    }

    /** Reads the pairs "tr: ..." / "en: ..."; \n in a line is a line break. */
    static Map<String, String> read(String resource) {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = Lang.class.getResourceAsStream(resource)) {
            if (in == null) return map;
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line, tr = null;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("tr: ")) {
                    tr = unescape(line.substring(4));
                } else if (line.startsWith("en: ") && tr != null) {
                    map.put(tr, unescape(line.substring(4)));
                    tr = null;
                }
            }
        } catch (IOException e) {
            System.err.println("Language file " + resource + ": " + e);
        }
        return map;
    }

    private static String unescape(String s) {
        return s.replace("\\n", "\n").replace("\\t", "\t");
    }
}

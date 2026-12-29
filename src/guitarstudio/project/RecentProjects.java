package guitarstudio.project;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.prefs.Preferences;

/**
 * The list of recently opened projects shown on the start screen, newest first.
 * Stored in the Windows registry through java.util.prefs, one project.gstudio path per line.
 */
public final class RecentProjects {

    private static final int MAX = 12;
    private static final String KEY = "recentProjects";
    private static final String OLD_KEY = "lastProject"; // older versions only remembered one project
    private static final String SHOW_START = "showStartScreen";

    /** What the start screen shows for one project. */
    public static final class Entry {
        public final File file;       // ...\project.gstudio
        public final String name;
        public final int tracks, clips, videos;
        public final long modified;   // last save, ms since 1970

        Entry(File file, String name, int tracks, int clips, int videos, long modified) {
            this.file = file;
            this.name = name;
            this.tracks = tracks;
            this.clips = clips;
            this.videos = videos;
            this.modified = modified;
        }
    }

    private RecentProjects() {}

    private static Preferences prefs() { return Preferences.userRoot().node("guitarstudio"); }

    /** Project files, newest first. Files that no longer exist are left out. */
    public static List<File> files() {
        Preferences p = prefs();
        String raw = p.get(KEY, null);
        if (raw == null) raw = p.get(OLD_KEY, "");
        List<File> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (line.isBlank()) continue;
            File f = new File(line.trim());
            if (f.isFile() && !out.contains(f)) out.add(f);
        }
        return out;
    }

    /** The last project used, or null. */
    public static File last() {
        List<File> f = files();
        return f.isEmpty() ? null : f.get(0);
    }

    /** Moves a project to the top of the list. */
    public static void add(File projectFile) {
        File f = projectFile.getAbsoluteFile();
        List<File> list = files();
        list.remove(f);
        list.add(0, f);
        store(list);
    }

    public static void remove(File projectFile) {
        List<File> list = files();
        list.remove(projectFile.getAbsoluteFile());
        store(list);
    }

    private static void store(List<File> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(MAX, list.size()); i++) sb.append(list.get(i).getPath()).append('\n');
        prefs().put(KEY, sb.toString());
        prefs().put(OLD_KEY, list.isEmpty() ? "" : list.get(0).getPath());
    }

    /** Reads name, track and clip counts from a project file without loading any audio. */
    public static Entry describe(File projectFile) {
        Properties s = new Properties();
        try (Reader r = Files.newBufferedReader(projectFile.toPath(), StandardCharsets.UTF_8)) {
            s.load(r);
        } catch (Exception e) {
            // unreadable: show it with the folder name only
        }
        String folder = projectFile.getParentFile() == null ? projectFile.getName() : projectFile.getParentFile().getName();
        int tracks = number(s, "tracks");
        int clips = 0;
        for (int i = 0; i < tracks; i++) clips += number(s, "track." + i + ".clips");
        return new Entry(projectFile, s.getProperty("name", folder), tracks, clips, number(s, "videos"), projectFile.lastModified());
    }

    private static int number(Properties s, String key) {
        try {
            return Integer.parseInt(s.getProperty(key, "0").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "Açılışta göster" check box on the start screen. */
    public static boolean showStartScreen() { return prefs().getBoolean(SHOW_START, true); }

    public static void setShowStartScreen(boolean on) { prefs().putBoolean(SHOW_START, on); }
}

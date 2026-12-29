package guitarstudio.project;

import static guitarstudio.i18n.Lang.tr;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import guitarstudio.audio.WavFile;
import guitarstudio.model.AudioData;
import guitarstudio.audio.ClipEffects;
import guitarstudio.model.Clip;
import guitarstudio.model.ClipEffect;
import guitarstudio.model.Project;
import guitarstudio.model.Param;
import guitarstudio.model.Track;
import guitarstudio.model.VideoTake;
import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.vst.VstPlugin;

/**
 * Saves and loads a project folder:
 *
 *   project-01/
 *     project.gstudio   plain text settings (open it in Notepad if you like)
 *     audio/            raw recordings, one WAV per take (written while recording)
 *     export/           mixes created on the "Dışa aktar" screen
 *     plugins/          settings of VST plugins (Guitar Rig, BIAS FX...), one file per slot
 *     video/            camera recordings (MP4 without sound, the sound is in audio/) and
 *                       live stream recordings (canli-*.mp4, with sound)
 */
public final class ProjectStore {

    public static final String FILE_NAME = "project.gstudio";

    private ProjectStore() {}

    /** Default parent folder: Documents\GuitarStudio. */
    public static File defaultRoot() {
        return new File(new File(System.getProperty("user.home"), "Documents"), "GuitarStudio");
    }

    /** The answers of the "Yeni proje" window. */
    public record NewProject(String name, File folder, double bpm, int beatsPerBar, boolean metronome, boolean countIn, String firstTrack) {}

    /** A new, empty project as the user described it. */
    public static void createNew(Project p, NewProject n) {
        p.bpm = n.bpm();
        p.beatsPerBar = n.beatsPerBar();
        reset(p, n.folder(), n.name(), false);
        p.metronome = n.metronome();
        p.countIn = n.countIn();
        p.tracks()[0].name = n.firstTrack();
        p.changed();
    }

    /** A project name as a Windows folder name: without \\ / : * ? " < > |, dots at the end or reserved names. */
    public static String folderName(String name) {
        String s = name.trim().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "-").replaceAll("[. ]+$", "");
        if (s.length() > 80) s = s.substring(0, 80).trim();
        return s.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?") ? s + "-" : s;
    }

    /** A new, empty project in a fresh folder (project-01, project-02, ...). */
    public static void createNew(Project p) {
        File folder = freshFolder();
        reset(p, folder, folder.getName(), false);
    }

    /** First unused folder name in Documents\GuitarStudio: project-01, project-02, ... */
    public static File freshFolder() {
        File root = defaultRoot();
        int i = 1;
        File folder;
        do {
            folder = new File(root, String.format("project-%02d", i++));
        } while (folder.exists());
        return folder;
    }

    /**
     * "Projesiz çal": an empty project in a temporary folder (%TEMP%\GuitarStudio\serbest-...).
     * Recordings still work, but the folder is not remembered and is removed the next time
     * (unless another GuitarStudio that is still open is using it).
     */
    public static void createScratch(Project p) {
        File root = new File(System.getProperty("java.io.tmpdir"), "GuitarStudio");
        File[] old = root.listFiles(f -> f.isDirectory() && f.getName().startsWith("serbest-"));
        if (old != null) for (File f : old) if (!scratchInUse(f)) { // left over from earlier sessions
            deleteTree(f);
            scratchLockFile(f).delete();
        }
        File folder;
        int i = 0;
        do folder = new File(root, "serbest-" + (System.currentTimeMillis() + i++)); while (folder.exists() || scratchLockFile(folder).exists());
        lockScratch(folder);
        reset(p, folder, tr("Serbest çalış"), true);
    }

    /** Held while this program uses its "Projesiz çal" folder; Windows frees it when the program ends. */
    private static java.nio.channels.FileChannel scratchLock;

    private static File scratchLockFile(File folder) { return new File(folder.getPath() + ".lock"); }

    private static void lockScratch(File folder) {
        try {
            if (scratchLock != null) scratchLock.close();
            Files.createDirectories(folder.getParentFile().toPath());
            scratchLock = java.nio.channels.FileChannel.open(scratchLockFile(folder).toPath(),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
            scratchLock.tryLock();
        } catch (IOException e) {
            // no lock: the folder counts as in use for a day, see below
        }
    }

    /** Is another running GuitarStudio using this folder? Without a lock file: when it is less than a day old. */
    private static boolean scratchInUse(File folder) {
        File lock = scratchLockFile(folder);
        if (!lock.isFile()) return System.currentTimeMillis() - folder.lastModified() < 24 * 3600_000L;
        try (var c = java.nio.channels.FileChannel.open(lock.toPath(), java.nio.file.StandardOpenOption.WRITE)) {
            return c.tryLock() == null;
        } catch (java.nio.channels.OverlappingFileLockException e) {
            return false; // this program's own earlier session: it has been left
        } catch (IOException e) {
            return true;
        }
    }

    private static void reset(Project p, File folder, String name, boolean scratch) {
        p.name = name;
        p.folder = folder;
        p.scratch = scratch;
        p.regionStart = p.regionEnd = -1;
        p.masterVolume.reset();
        p.masterMuted = false;
        p.metronome = false; // a new project starts with metronome and count-in off
        p.countIn = false;
        List<Track> tracks = new ArrayList<>();
        Track guitar = new Track(tr("Gitar"));
        guitar.armed = true;
        guitar.input = 0;
        tracks.add(guitar);
        p.setTracks(tracks);
        p.setVideos(List.of());
        p.setLiveTakes(List.of());
    }

    /** Copies a whole folder (used to keep a "Projesiz çal" session as a real project). */
    public static void copyTree(File from, File to) throws IOException {
        java.nio.file.Path src = from.toPath(), dst = to.toPath();
        try (java.util.stream.Stream<java.nio.file.Path> all = Files.walk(src)) {
            for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) all::iterator) {
                java.nio.file.Path target = dst.resolve(src.relativize(path).toString());
                if (Files.isDirectory(path)) Files.createDirectories(target);
                else Files.copy(path, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** Best-effort recursive delete; files still in use simply stay. */
    public static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        if (!f.delete()) f.deleteOnExit();
    }

    /**
     * Why a project's folder must not be deleted as a whole, or null if it may.
     * A project can be saved anywhere, so the folder could be the Desktop or a
     * music folder full of other files: only a folder of its own is deleted.
     */
    public static String whyNotDeletable(File projectFile) {
        File folder;
        try {
            folder = projectFile.getCanonicalFile().getParentFile();
        } catch (IOException e) {
            return tr("Klasör okunamadı.");
        }
        if (folder == null || folder.getParentFile() == null) return tr("Proje bir sürücünün kökünde duruyor.");
        if (!new File(folder, FILE_NAME).isFile()) return tr("Klasörde proje dosyası yok.");
        if (new File(folder, "tonlar.properties").exists()) return tr("Klasörde kayıtlı tonların dosyası da var.");
        File home = new File(System.getProperty("user.home"));
        java.util.List<File> protectedDirs = new java.util.ArrayList<>(java.util.List.of(
                home, defaultRoot(), new File(System.getProperty("user.dir")),
                new File(System.getProperty("java.io.tmpdir")), new File(System.getProperty("java.io.tmpdir"), "GuitarStudio")));
        for (String d : new String[]{"Desktop", "Documents", "Downloads", "Music", "Videos", "Pictures", "OneDrive"})
            protectedDirs.add(new File(home, d));
        for (File d : protectedDirs) {
            try {
                File c = d.getCanonicalFile();
                // the folder must not be one of these, nor hold one of them inside it
                if (c.equals(folder) || c.toPath().startsWith(folder.toPath()))
                    return tr("Proje kendi klasöründe değil ({0}).", folder.getPath());
            } catch (IOException ignored) {
                // a path that cannot be resolved cannot be inside the folder either
            }
        }
        return null;
    }

    /** Number of files and total bytes under a folder (shown before deleting). */
    public static long[] folderSize(File folder) {
        long[] r = new long[2];
        File[] kids = folder.listFiles();
        if (kids != null) for (File k : kids) {
            if (k.isDirectory()) {
                long[] s = folderSize(k);
                r[0] += s[0];
                r[1] += s[1];
            } else {
                r[0]++;
                r[1] += k.length();
            }
        }
        return r;
    }

    /**
     * Deletes a project's whole folder (recordings, videos, plugin states).
     * It goes to the Recycle Bin when Windows allows that, so a mistake can be undone.
     * Returns null when the folder is gone, otherwise what went wrong.
     */
    public static String deleteProject(File projectFile) {
        String why = whyNotDeletable(projectFile);
        if (why != null) return why;
        File folder = projectFile.getAbsoluteFile().getParentFile();
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)) {
                java.awt.Desktop.getDesktop().moveToTrash(folder);
            }
        } catch (Exception e) {
            // no Recycle Bin (e.g. a network drive): delete it directly below
        }
        if (folder.exists()) deleteTree(folder);
        if (folder.exists()) return tr("Bazı dosyalar kullanımda olduğu için silinemedi: {0}", folder.getPath());
        return null;
    }

    public static void save(Project p) throws IOException {
        Files.createDirectories(p.folder.toPath());
        Properties s = new Properties();
        s.setProperty("name", p.name);
        s.setProperty("sampleRate", String.valueOf(p.sampleRate));
        s.setProperty("bpm", String.valueOf(p.bpm));
        s.setProperty("beatsPerBar", String.valueOf(p.beatsPerBar));
        s.setProperty("metronome", String.valueOf(p.metronome));
        s.setProperty("countIn", String.valueOf(p.countIn));
        s.setProperty("latencyOffsetMs", String.valueOf(p.latencyOffsetMs));
        s.setProperty("master", String.valueOf(p.masterVolume.get()));

        Track[] tracks = p.tracks();
        s.setProperty("tracks", String.valueOf(tracks.length));
        for (int i = 0; i < tracks.length; i++) {
            Track t = tracks[i];
            String k = "track." + i + ".";
            s.setProperty(k + "id", t.id);
            s.setProperty(k + "name", t.name);
            s.setProperty(k + "input", String.valueOf(t.input));
            s.setProperty(k + "armed", String.valueOf(t.armed));
            s.setProperty(k + "muted", String.valueOf(t.muted));
            s.setProperty(k + "solo", String.valueOf(t.solo));
            s.setProperty(k + "monitor", String.valueOf(t.monitor));
            s.setProperty(k + "inVideo", String.valueOf(t.inVideo));
            s.setProperty(k + "volume", String.valueOf(t.volume.get()));
            s.setProperty(k + "pan", String.valueOf(t.pan.get()));
            savePlugins(p, t, k, s);
            Clip[] clips = t.clips();
            s.setProperty(k + "clips", String.valueOf(clips.length));
            for (int j = 0; j < clips.length; j++) {
                Clip c = clips[j];
                String ck = k + "clip." + j + ".";
                s.setProperty(ck + "file", relative(p.folder, c.data.file));
                s.setProperty(ck + "start", String.valueOf(c.start));
                s.setProperty(ck + "offset", String.valueOf(c.offset));
                s.setProperty(ck + "length", String.valueOf(c.length));
                s.setProperty(ck + "name", c.name);
                if (c.wet != null && c.wet.file != null) s.setProperty(ck + "wet", relative(p.folder, c.wet.file));
                if (c.shaped()) {
                    s.setProperty(ck + "gain", String.valueOf(c.gainDb));
                    s.setProperty(ck + "fadeIn", String.valueOf(c.fadeIn));
                    s.setProperty(ck + "fadeOut", String.valueOf(c.fadeOut));
                }
                for (int e = 0; e < c.effects.size(); e++) {
                    String ek = ck + "effect." + e + ".";
                    s.setProperty(ek + "id", c.effects.get(e).id());
                    c.effects.get(e).settings().forEach((key, v) -> s.setProperty(ek + key, String.valueOf(v)));
                }
            }
        }
        saveVideos(p, s, "video", p.videos());
        saveVideos(p, s, "live", p.liveTakes());
        File target = new File(p.folder, FILE_NAME);
        File tmp = new File(p.folder, FILE_NAME + ".tmp");
        try (Writer w = Files.newBufferedWriter(tmp.toPath(), StandardCharsets.UTF_8)) {
            s.store(w, "GuitarStudio project");
        }
        Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Loads a project. Missing audio files are reported in the returned list instead of failing. */
    public static List<String> load(Project p, File projectFile) throws IOException {
        return load(p, projectFile, 0, 0);
    }

    /**
     * Loads a project. Plugins are started with the given sample rate and block size
     * (0 = the project's rate and 2048). Missing files and plugins go into the returned list.
     */
    public static List<String> load(Project p, File projectFile, double pluginRate, int pluginBlock) throws IOException {
        Properties s = new Properties();
        try (Reader r = Files.newBufferedReader(projectFile.toPath(), StandardCharsets.UTF_8)) {
            s.load(r);
        }
        File folder = projectFile.getParentFile();
        List<String> problems = new ArrayList<>();

        p.folder = folder;
        p.scratch = false;
        p.name = s.getProperty("name", folder.getName());
        p.sampleRate = integer(s, "sampleRate", 48000);
        p.bpm = number(s, "bpm", 112);
        p.beatsPerBar = integer(s, "beatsPerBar", 4);
        p.metronome = Boolean.parseBoolean(s.getProperty("metronome", "false"));
        p.countIn = Boolean.parseBoolean(s.getProperty("countIn", "false"));
        p.latencyOffsetMs = number(s, "latencyOffsetMs", 0);
        p.masterVolume.set((float) number(s, "master", 0));
        p.masterMuted = false; // a project never opens silent
        p.regionStart = p.regionEnd = -1;

        Map<String, AudioData> cache = new HashMap<>();
        List<Track> tracks = new ArrayList<>();
        int count = integer(s, "tracks", 0);
        for (int i = 0; i < count; i++) {
            String k = "track." + i + ".";
            Track t = new Track(s.getProperty(k + "id", "t" + i), s.getProperty(k + "name", "Kanal " + (i + 1)));
            t.input = integer(s, k + "input", 0);
            t.armed = Boolean.parseBoolean(s.getProperty(k + "armed", "false"));
            t.muted = Boolean.parseBoolean(s.getProperty(k + "muted", "false"));
            t.solo = Boolean.parseBoolean(s.getProperty(k + "solo", "false"));
            t.monitor = Boolean.parseBoolean(s.getProperty(k + "monitor", "true"));
            t.inVideo = Boolean.parseBoolean(s.getProperty(k + "inVideo", "true"));
            t.volume.set((float) number(s, k + "volume", 0));
            t.pan.set((float) number(s, k + "pan", 0));
            List<Clip> clips = new ArrayList<>();
            int nClips = integer(s, k + "clips", 0);
            for (int j = 0; j < nClips; j++) {
                String ck = k + "clip." + j + ".";
                String rel = s.getProperty(ck + "file", "");
                AudioData data = cache.get(rel);
                if (data == null) {
                    File f = new File(rel);
                    if (!f.isAbsolute()) f = new File(folder, rel);
                    try {
                        data = WavFile.read(f, p.sampleRate);
                        cache.put(rel, data);
                    } catch (IOException e) {
                        problems.add(rel + ": " + e.getMessage());
                        continue;
                    }
                }
                // the take with its effects, if it was recorded with a tone (missing: play it through the tone)
                AudioData wet = null;
                String wetRel = s.getProperty(ck + "wet");
                if (wetRel != null) {
                    wet = cache.get(wetRel);
                    if (wet == null) {
                        File f = new File(wetRel);
                        if (!f.isAbsolute()) f = new File(folder, wetRel);
                        try {
                            wet = WavFile.read(f, p.sampleRate);
                            cache.put(wetRel, wet);
                        } catch (IOException e) {
                            problems.add(wetRel + ": " + e.getMessage());
                        }
                    }
                }
                int length = integer(s, ck + "length", data.length());
                Clip clip = new Clip(data, longValue(s, ck + "start"), integer(s, ck + "offset", 0),
                        length, s.getProperty(ck + "name", "Kayıt"), wet);
                List<ClipEffect> effects = loadEffects(s, ck);
                if (!effects.isEmpty()) {
                    // the parts of a split take share one rendered sound
                    String key = rel + "|" + (wet != null) + "|" + effects;
                    Clip plain = clip;
                    AudioData sound = cache.computeIfAbsent(key, x -> ClipEffects.render(plain, effects, () -> false));
                    clip = clip.withEffects(effects, sound).trimEnd(clip.start + length, 1);
                }
                clips.add(clip.withLevels((float) number(s, ck + "gain", 0), integer(s, ck + "fadeIn", 0), integer(s, ck + "fadeOut", 0)));
            }
            t.setClips(clips);
            loadPlugins(t, k, s, folder, pluginRate > 0 ? pluginRate : p.sampleRate, pluginBlock > 0 ? pluginBlock : 2048, problems);
            tracks.add(t);
        }
        p.setTracks(tracks);

        p.setVideos(loadVideos(s, "video", folder, problems));
        p.setLiveTakes(loadVideos(s, "live", folder, problems));
        return problems;
    }

    /** The clip's own effects (clip.0.effect.0.id...); ones this version doesn't know are skipped. */
    private static List<ClipEffect> loadEffects(Properties s, String ck) {
        List<ClipEffect> list = new ArrayList<>();
        for (int e = 0; s.getProperty(ck + "effect." + e + ".id") != null; e++) {
            String ek = ck + "effect." + e + ".", id = s.getProperty(ek + "id");
            if (!ClipEffects.IDS.contains(id)) continue;
            Map<String, Float> values = new HashMap<>();
            for (guitarstudio.model.Param k : ClipEffects.plugin(new ClipEffect(id, Map.of())).params()) {
                values.put(k.key, (float) number(s, ek + k.key, k.defaultValue));
            }
            list.add(new ClipEffect(id, values));
        }
        return list;
    }

    // ---- camera recordings (video.0.file...) and live stream recordings (live.0.file...) ----

    private static void saveVideos(Project p, Properties s, String key, VideoTake[] takes) {
        s.setProperty(key + "s", String.valueOf(takes.length));
        for (int i = 0; i < takes.length; i++) {
            VideoTake v = takes[i];
            String k = key + "." + i + ".";
            s.setProperty(k + "file", relative(p.folder, v.file()));
            s.setProperty(k + "start", String.valueOf(v.start()));
            s.setProperty(k + "length", String.valueOf(v.length()));
            s.setProperty(k + "name", v.name());
        }
    }

    private static List<VideoTake> loadVideos(Properties s, String key, File folder, List<String> problems) {
        List<VideoTake> takes = new ArrayList<>();
        int n = integer(s, key + "s", 0);
        for (int i = 0; i < n; i++) {
            String k = key + "." + i + ".";
            String rel = s.getProperty(k + "file", "");
            File f = new File(rel);
            if (!f.isAbsolute()) f = new File(folder, rel);
            if (!f.isFile()) {
                problems.add(tr("{0}: video dosyası bulunamadı", rel));
                continue;
            }
            takes.add(new VideoTake(f, longValue(s, k + "start"), longValue(s, k + "length"), s.getProperty(k + "name", "Video " + (i + 1))));
        }
        return takes;
    }

    // ---- plugins ----
    // track.0.plugin.2.type = builtin | vst
    // track.0.plugin.2.id = delay            (builtin)   track.0.plugin.2.param.time = 380
    // track.0.plugin.2.file = C:\...\Guitar Rig 5.dll (vst)  track.0.plugin.2.state = plugins/ab12cd34-2.bin

    private static void savePlugins(Project p, Track t, String k, Properties s) throws IOException {
        Plugin[] slots = t.plugins();
        for (int i = 0; i < slots.length; i++) {
            Plugin pl = slots[i];
            if (pl == null) continue;
            String pk = k + "plugin." + i + ".";
            s.setProperty(pk + "bypassed", String.valueOf(pl.bypassed));
            if (pl instanceof BuiltInPlugin) {
                BuiltInPlugin b = (BuiltInPlugin) pl;
                s.setProperty(pk + "type", "builtin");
                s.setProperty(pk + "id", b.id());
                for (Param prm : b.params()) s.setProperty(pk + "param." + prm.key, String.valueOf(prm.get()));
                b.saveExtra(s, pk);
            } else if (pl instanceof VstPlugin) {
                VstPlugin v = (VstPlugin) pl;
                s.setProperty(pk + "type", "vst");
                s.setProperty(pk + "file", v.file().getAbsolutePath());
                s.setProperty(pk + "name", v.name());
                try {
                    byte[] state = v.saveState();
                    String rel = "plugins/" + t.id + "-" + i + ".bin";
                    File f = new File(p.folder, rel);
                    Files.createDirectories(f.getParentFile().toPath());
                    Files.write(f.toPath(), state);
                    s.setProperty(pk + "state", rel);
                } catch (Exception e) {
                    // the plugin did not answer: keep the slot, lose only its latest settings
                }
            }
        }
    }

    private static void loadPlugins(Track t, String k, Properties s, File folder, double rate, int block, List<String> problems) {
        for (int i = 0; i < Track.MAX_PLUGINS; i++) {
            String pk = k + "plugin." + i + ".";
            String type = s.getProperty(pk + "type");
            if (type == null) continue;
            try {
                Plugin pl;
                if (type.equals("builtin")) {
                    BuiltInPlugin b = BuiltIns.create(s.getProperty(pk + "id", ""));
                    for (Param prm : b.params()) prm.set((float) number(s, pk + "param." + prm.key, prm.defaultValue));
                    b.loadExtra(s, pk);
                    b.prepare(rate, block);
                    pl = b;
                } else {
                    File dll = new File(s.getProperty(pk + "file", ""));
                    if (!dll.isFile()) throw new IOException(tr("plugin bulunamadı: {0}", dll));
                    VstPlugin v = VstPlugin.load(dll, rate, block);
                    String state = s.getProperty(pk + "state");
                    if (state != null) {
                        File f = new File(folder, state);
                        if (f.isFile()) v.loadState(Files.readAllBytes(f.toPath()));
                    }
                    pl = v;
                }
                pl.bypassed = Boolean.parseBoolean(s.getProperty(pk + "bypassed", "false"));
                t.setPlugin(i, pl);
            } catch (Exception | LinkageError e) {
                problems.add(t.name + " / " + s.getProperty(pk + "name", s.getProperty(pk + "id", "plugin")) + ": " + e.getMessage());
            }
        }
    }

    private static String relative(File folder, File f) {
        try {
            return folder.toPath().relativize(f.toPath()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return f.getAbsolutePath(); // file on another drive
        }
    }

    private static int integer(Properties s, String k, int def) {
        try { return Integer.parseInt(s.getProperty(k)); } catch (Exception e) { return def; }
    }

    private static long longValue(Properties s, String k) {
        try { return Long.parseLong(s.getProperty(k)); } catch (Exception e) { return 0; }
    }

    private static double number(Properties s, String k, double def) {
        try { return Double.parseDouble(s.getProperty(k)); } catch (Exception e) { return def; }
    }
}

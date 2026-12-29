package guitarstudio.tone;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The user's tones, in order, saved in Documents\GuitarStudio\tonlar.properties so every
 * project can use them. The order is the order of "Ton geçişleri": the next/previous tone
 * keys step through the tones that are switched on there; each tone can also have its own key.
 *
 * Tones can be put into folders ("Metal", "Temiz tonlar"...). Folders only group the list;
 * the numbers and the switching order stay the order of the whole library. A tone that is
 * in no folder has the folder "".
 *
 * On the first start the library is filled with the ready-made tones (FactoryTones).
 * Used from the UI thread only.
 */
public final class ToneLibrary {

    /** A tone in the library with its switching settings. */
    public static final class Entry {
        public Tone tone;
        /** In "Pedalım", the tones the next/previous keys step through (kept in step with that list). */
        public boolean inSwitch = true;
        /** Its own key (KeyStroke text, e.g. "pressed F1"), or null. */
        public String key;
        /** The folder (bank) it is in, "" = none. */
        public String folder = "";
        /** Starred: also listed in the "Favoriler" bank. */
        public boolean favorite;
        /** When it was first saved and last changed (ms since 1970, 0 = unknown). */
        public long created, modified;

        Entry(Tone tone) {
            this.tone = tone;
            created = modified = System.currentTimeMillis();
        }

        /** A ready-made tone that came with the program (not one the user wrote). */
        public boolean factory() { return !FactoryTones.bank(tone.name).isEmpty(); }

        public String name() { return tone.name; }
    }

    private final File file;
    private final List<Entry> entries = new ArrayList<>();
    private final List<String> folders = new ArrayList<>();
    /** "Pedalım": names of the tones on the switching pedal, in the order the keys step through them. */
    private final List<String> pedal = new ArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public ToneLibrary(File file) {
        this.file = file;
        load();
    }

    /** Documents\GuitarStudio\tonlar.properties */
    public static File defaultFile() {
        return new File(new File(new File(System.getProperty("user.home"), "Documents"), "GuitarStudio"), "tonlar.properties");
    }

    public void onChange(Runnable r) { listeners.add(r); }

    private void changed() {
        group();
        syncPedal();
        save();
        for (Runnable r : listeners) r.run();
    }

    public List<Entry> entries() { return new ArrayList<>(entries); }

    /** "Pedalım": the tones the next/previous keys step through, in their order. */
    public List<Entry> switchList() {
        List<Entry> out = new ArrayList<>();
        for (String n : pedal) {
            Entry e = find(n);
            if (e != null) out.add(e);
        }
        return out;
    }

    /** 1-based place on the pedal, 0 when not on it. */
    public int pedalNumber(String name) { return pedal.indexOf(name) + 1; }

    /** Moves a tone up (dir -1) or down (dir +1) on the pedal. */
    public void movePedal(String name, int dir) {
        int i = pedal.indexOf(name), j = i + dir;
        if (i < 0 || j < 0 || j >= pedal.size()) return;
        pedal.add(j, pedal.remove(i));
        changed();
    }

    /** Drops names of deleted tones from the pedal and marks every entry on / off it. */
    private void syncPedal() {
        pedal.removeIf(n -> find(n) == null);
        for (Entry e : entries) e.inSwitch = pedal.contains(e.name());
    }

    /** Older files had only an on / off flag per tone: the pedal is those tones in library order. */
    private void pedalFromFlags() {
        pedal.clear();
        for (Entry e : entries) if (e.inSwitch) pedal.add(e.name());
    }

    public Entry find(String name) {
        for (Entry e : entries) if (e.name().equals(name)) return e;
        return null;
    }

    /** 1-based place in the library, 0 when not there. */
    public int number(String name) {
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).name().equals(name)) return i + 1;
        return 0;
    }

    /** Saves a tone: replaces the one with the same name (keeping its folder) or adds it at the end. */
    public void put(Tone t) {
        put(t, null);
    }

    /** Saves a tone into a folder ("" = none, null = keep the folder it already has). */
    public void put(Tone t, String folder) {
        Entry e = find(t.name);
        if (e != null) e.tone = t;
        if (e != null) e.modified = System.currentTimeMillis();
        else entries.add(e = new Entry(t));
        if (folder != null) {
            e.folder = folder.trim();
            if (!e.folder.isEmpty() && !folders.contains(e.folder)) folders.add(e.folder);
        }
        changed();
    }

    // ---- banks, favourites ----

    /** The banks that come with the program, in order (Temiz, Blues, Rock...). */
    public static List<String> factoryBanks() { return FactoryTones.BANKS; }

    public static boolean isFactoryBank(String folder) { return FactoryTones.BANKS.contains(folder); }

    public List<Entry> favorites() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (e.favorite) out.add(e);
        return out;
    }

    public void setFavorite(String name, boolean on) {
        Entry e = find(name);
        if (e == null || e.favorite == on) return;
        e.favorite = on;
        changed();
    }

    /**
     * Keeps the list grouped like the screens show it: folder by folder in the folder order,
     * then the tones in no folder. The order inside a folder stays as it was. The numbers
     * and the next / previous switching follow this order.
     */
    private void group() {
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(java.util.Comparator.comparingInt(e -> e.folder.isEmpty() ? folders.size() : folders.indexOf(e.folder)));
        entries.clear();
        entries.addAll(sorted);
    }

    /** Puts the factory banks first in the folder list, in their order. */
    private void addFactoryBanks() {
        List<String> banks = FactoryTones.BANKS;
        for (int i = banks.size() - 1; i >= 0; i--) {
            folders.remove(banks.get(i));
            folders.add(0, banks.get(i));
        }
    }

    /** A ready-made tone, in its factory bank. */
    private Entry factoryEntry(Tone t) {
        Entry e = new Entry(t);
        e.folder = FactoryTones.bank(t.name);
        if (!e.folder.isEmpty() && !folders.contains(e.folder)) addFactoryBanks();
        return e;
    }

    // ---- folders ----

    /** Folder names in their order (also empty ones). */
    public List<String> folders() { return new ArrayList<>(folders); }

    /** The tones of a folder ("" = the ones in no folder), in library order. */
    public List<Entry> inFolder(String folder) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (e.folder.equals(folder)) out.add(e);
        return out;
    }

    /** Adds an empty folder; returns false when the name is empty or taken. */
    public boolean addFolder(String name) {
        name = name == null ? "" : name.trim();
        if (name.isEmpty() || folders.contains(name)) return false;
        folders.add(name);
        changed();
        return true;
    }

    public boolean renameFolder(String oldName, String newName) {
        newName = newName == null ? "" : newName.trim();
        int i = folders.indexOf(oldName);
        if (i < 0 || newName.isEmpty() || folders.contains(newName)) return false;
        folders.set(i, newName);
        for (Entry e : entries) if (e.folder.equals(oldName)) e.folder = newName;
        changed();
        return true;
    }

    /** Removes a folder; its tones stay, outside any folder. */
    public void deleteFolder(String name) {
        if (!folders.remove(name)) return;
        for (Entry e : entries) if (e.folder.equals(name)) e.folder = "";
        changed();
    }

    /** Puts a tone into a folder ("" = take it out of its folder). A new folder name is created. */
    public void setFolder(String toneName, String folder) {
        Entry e = find(toneName);
        if (e == null) return;
        e.folder = folder == null ? "" : folder.trim();
        if (!e.folder.isEmpty() && !folders.contains(e.folder)) folders.add(e.folder);
        changed();
    }

    public void rename(String oldName, String newName) {
        Entry e = find(oldName);
        if (e == null || find(newName) != null) return;
        e.tone = e.tone.renamed(newName);
        int p = pedal.indexOf(oldName);
        if (p >= 0) pedal.set(p, newName);
        changed();
    }

    public void delete(String name) {
        Entry e = find(name);
        if (e != null && entries.remove(e)) changed();
    }

    /** Moves a tone up (dir -1) or down (dir +1) inside its folder. */
    public void move(String name, int dir) {
        Entry e = find(name);
        int i = entries.indexOf(e), j = i + dir;
        if (e == null || j < 0 || j >= entries.size() || !entries.get(j).folder.equals(e.folder)) return;
        entries.remove(i);
        entries.add(j, e);
        changed();
    }

    public void setInSwitch(String name, boolean on) {
        Entry e = find(name);
        if (e == null) return;
        pedal.remove(name);
        if (on) pedal.add(name); // a tone put on the pedal goes to its end
        changed();
    }

    /** Gives a tone its own key (null removes it). A key belongs to one tone only. */
    public void setKey(String name, String key) {
        for (Entry e : entries) if (key != null && key.equals(e.key)) e.key = null;
        Entry e = find(name);
        if (e != null) e.key = key;
        changed();
    }

    /** Adds the ready-made tones that are missing (deleted or renamed ones come back). Returns how many. */
    public int restoreFactory() {
        int n = 0;
        for (Tone t : FactoryTones.all()) {
            if (find(t.name) == null) {
                entries.add(factoryEntry(t));
                n++;
            }
        }
        if (n > 0) changed();
        return n;
    }

    /** A name not used yet: "Yeni ton", "Yeni ton 2", ... */
    public String freeName(String base) {
        if (find(base) == null) return base;
        for (int i = 2; ; i++) if (find(base + " " + i) == null) return base + " " + i;
    }

    // ---- file ----
    // count = 15; tone.0.name = Temiz; tone.0.switch = true; tone.0.key = pressed F1; tone.0.pedals = ...

    private void load() {
        if (!file.isFile()) {
            addFactoryBanks();
            for (Tone t : FactoryTones.all()) entries.add(factoryEntry(t));
            group();
            pedalFromFlags();
            save();
            return;
        }
        Properties s = new Properties();
        try (InputStream in = Files.newInputStream(file.toPath())) {
            s.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException e) {
            addFactoryBanks();
            for (Tone t : FactoryTones.all()) entries.add(factoryEntry(t));
            group();
            pedalFromFlags();
            return;
        }
        int n;
        try {
            n = Integer.parseInt(s.getProperty("count", "0"));
        } catch (NumberFormatException e) {
            n = 0;
        }
        for (int i = 0; i < n; i++) {
            String k = "tone." + i + ".";
            Tone t = Tone.read(s, k);
            if (t == null || find(t.name) != null) continue;
            Entry e = new Entry(t);
            e.inSwitch = Boolean.parseBoolean(s.getProperty(k + "switch", "true"));
            e.key = s.getProperty(k + "key");
            e.folder = s.getProperty(k + "folder", "").trim();
            e.favorite = Boolean.parseBoolean(s.getProperty(k + "favorite", "false"));
            e.created = number(s, k + "created");
            e.modified = Math.max(e.created, number(s, k + "modified"));
            if (e.created == 0) e.created = e.modified = file.lastModified(); // saved before dates were kept
            entries.add(e);
        }
        int nf;
        try {
            nf = Integer.parseInt(s.getProperty("folders", "0"));
        } catch (NumberFormatException e) {
            nf = 0;
        }
        for (int i = 0; i < nf; i++) {
            String f = s.getProperty("folder." + i, "").trim();
            if (!f.isEmpty() && !folders.contains(f)) folders.add(f);
        }
        for (Entry e : entries) if (!e.folder.isEmpty() && !folders.contains(e.folder)) folders.add(e.folder);

        // older libraries had no banks: the ready-made tones that are in no folder go into theirs
        boolean save = false;
        if (s.getProperty("banks") == null) {
            addFactoryBanks();
            for (Entry e : entries) if (e.folder.isEmpty()) e.folder = FactoryTones.bank(e.name());
            save = true;
        }

        // ready-made tones added in a later version show up once, outside the "Ton geçişleri" list
        java.util.List<Tone> factory = FactoryTones.all();
        int offered;
        try {
            offered = Integer.parseInt(s.getProperty("factory", String.valueOf(FactoryTones.FIRST_VERSION_COUNT)));
        } catch (NumberFormatException e) {
            offered = factory.size();
        }
        if (offered < factory.size()) {
            for (Tone t : factory.subList(Math.max(0, offered), factory.size())) {
                if (find(t.name) != null) continue;
                Entry e = factoryEntry(t);
                e.inSwitch = false;
                entries.add(e);
            }
            save = true;
        }
        // ready-made tones whose settings were improved in a later version: the ones the user
        // never edited (created == modified) get the new settings; edited ones are left alone
        if (number(s, "factoryRevision") < FactoryTones.REVISION) {
            for (Entry e : entries) {
                Tone improved = FactoryTones.refreshable(e.name());
                if (improved != null && e.created == e.modified) e.tone = improved;
            }
            save = true;
        }
        group();
        // the pedal: its own list in newer files, else the tones that had the switch flag
        int np = (int) number(s, "pedal");
        if (s.getProperty("pedal") == null) {
            pedalFromFlags();
        } else {
            for (int i = 0; i < np; i++) {
                String pn = s.getProperty("pedal." + i);
                if (pn != null && find(pn) != null && !pedal.contains(pn)) pedal.add(pn);
            }
        }
        syncPedal();
        if (save) save();
    }

    private static long number(Properties s, String key) {
        try {
            return Long.parseLong(s.getProperty(key, "0").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void save() {
        Properties s = new Properties();
        s.setProperty("count", String.valueOf(entries.size()));
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            String k = "tone." + i + ".";
            e.tone.write(s, k);
            s.setProperty(k + "switch", String.valueOf(e.inSwitch));
            if (e.key != null) s.setProperty(k + "key", e.key);
            if (!e.folder.isEmpty()) s.setProperty(k + "folder", e.folder);
            if (e.favorite) s.setProperty(k + "favorite", "true");
            s.setProperty(k + "created", String.valueOf(e.created));
            s.setProperty(k + "modified", String.valueOf(e.modified));
        }
        s.setProperty("factory", String.valueOf(FactoryTones.all().size()));
        s.setProperty("factoryRevision", String.valueOf(FactoryTones.REVISION));
        s.setProperty("banks", "1");
        s.setProperty("pedal", String.valueOf(pedal.size()));
        for (int i = 0; i < pedal.size(); i++) s.setProperty("pedal." + i, pedal.get(i));
        s.setProperty("folders", String.valueOf(folders.size()));
        for (int i = 0; i < folders.size(); i++) s.setProperty("folder." + i, folders.get(i));
        try {
            Files.createDirectories(file.getParentFile().toPath());
            try (OutputStream out = Files.newOutputStream(file.toPath())) {
                java.io.Writer w = new java.io.OutputStreamWriter(out, java.nio.charset.StandardCharsets.UTF_8);
                s.store(w, "GuitarStudio tonlari");
                w.flush();
            }
        } catch (IOException ignored) {
            // read-only Documents folder: the tones stay for this session
        }
    }
}

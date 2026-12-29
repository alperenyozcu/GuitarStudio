package guitarstudio.plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.prefs.Preferences;

import guitarstudio.plugin.vst.PluginScanner;

/**
 * The list of VST plugins found on this computer. Scanned in the background at start-up;
 * extra folders chosen by the user are remembered between runs.
 */
public final class PluginLibrary {

    private static final String PREF_FOLDERS = "pluginFolders";

    private final Preferences prefs = Preferences.userRoot().node("guitarstudio");
    private volatile List<PluginScanner.Found> found = List.of();
    private volatile boolean scanning;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public List<PluginScanner.Found> found() { return found; }

    public boolean isScanning() { return scanning; }

    public void onChange(Runnable r) { listeners.add(r); }

    /** Every folder that is searched: the standard ones first, then the user's. */
    public List<File> folders() {
        List<File> list = new ArrayList<>(PluginScanner.defaultFolders());
        for (File f : userFolders()) if (!list.contains(f)) list.add(f);
        return list;
    }

    public List<File> userFolders() {
        List<File> list = new ArrayList<>();
        for (String s : prefs.get(PREF_FOLDERS, "").split(";")) if (!s.isBlank()) list.add(new File(s));
        return list;
    }

    public void addFolder(File folder) {
        List<File> list = userFolders();
        if (!list.contains(folder)) list.add(folder);
        StringBuilder sb = new StringBuilder();
        for (File f : list) sb.append(f.getAbsolutePath()).append(';');
        prefs.put(PREF_FOLDERS, sb.toString());
        scanAsync();
    }

    public void scanAsync() {
        if (scanning) return;
        scanning = true;
        Thread t = new Thread(() -> {
            try {
                found = List.copyOf(PluginScanner.scan(folders()));
            } finally {
                scanning = false;
                for (Runnable r : listeners) r.run();
            }
        }, "plugin-scan");
        t.setDaemon(true);
        t.start();
    }
}

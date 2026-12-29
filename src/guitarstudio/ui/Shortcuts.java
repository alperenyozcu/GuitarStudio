package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

import javax.swing.KeyStroke;

/**
 * The keyboard shortcuts and their keys. Every action has a default key; the user can give
 * it another one on the "Ayarlar" screen, which is remembered in the Windows user settings
 * (java.util.prefs). Tones can have keys too (see ToneLibrary.Entry.key).
 *
 * MainWindow asks {@link #actionFor} on every key press; while the Ayarlar screen waits for
 * a new key, {@link #capture} receives the press instead.
 */
public final class Shortcuts {

    /** One assignable action. */
    public record Action(String id, String label, KeyStroke defaultKey) {}

    public static final List<Action> ACTIONS = List.of(
            new Action("play", tr("Çal / durdur"), key(KeyEvent.VK_SPACE, 0)),
            new Action("record", tr("Kayıt başlat"), key(KeyEvent.VK_R, 0)),
            new Action("start", tr("Başa dön"), key(KeyEvent.VK_HOME, 0)),
            new Action("split", tr("Oynatma çizgisinden böl"), key(KeyEvent.VK_B, 0)),
            new Action("delete", tr("Seçili kaydı sil"), key(KeyEvent.VK_DELETE, 0)),
            new Action("undo", tr("Düzenlemeyi geri al"), key(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK)),
            new Action("save", tr("Projeyi kaydet"), key(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK)),
            new Action("metronome", tr("Metronom aç / kapat"), key(KeyEvent.VK_M, 0)),
            new Action("nextTone", tr("Sonraki ton"), key(KeyEvent.VK_RIGHT, 0)),
            new Action("prevTone", tr("Önceki ton"), key(KeyEvent.VK_LEFT, 0)),
            new Action("looper", tr("Looper: kayıt / çal / üstüne kayıt"), key(KeyEvent.VK_L, 0)),
            new Action("looperStop", tr("Looper: durdur"), key(KeyEvent.VK_L, InputEvent.SHIFT_DOWN_MASK)));

    private static final Preferences PREFS = Preferences.userRoot().node("guitarstudio/shortcuts");
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    /** While set, the next key press goes here instead of running an action (Ayarlar screen). */
    public static volatile Consumer<KeyStroke> capture;

    private Shortcuts() {}

    private static KeyStroke key(int code, int mods) { return KeyStroke.getKeyStroke(code, mods); }

    public static void onChange(Runnable r) { LISTENERS.add(r); }

    static void changed() { for (Runnable r : LISTENERS) r.run(); }

    public static Action action(String id) {
        for (Action a : ACTIONS) if (a.id().equals(id)) return a;
        throw new IllegalArgumentException(id);
    }

    /** The key of an action now, or null when the user removed it. */
    public static KeyStroke get(String id) {
        Action a = action(id);
        String s = PREFS.get(id, null);
        if (s == null) return a.defaultKey();
        if (s.isEmpty()) return null;
        KeyStroke k = KeyStroke.getKeyStroke(s);
        return k != null ? k : a.defaultKey();
    }

    /**
     * Gives an action a key (null = none). An action that had the same key loses it, so one
     * key never does two things. Returns the label of that action, or null.
     */
    public static String set(String id, KeyStroke k) {
        String taken = null;
        if (k != null) {
            for (Action a : ACTIONS) {
                if (!a.id().equals(id) && k.equals(get(a.id()))) {
                    PREFS.put(a.id(), "");
                    taken = a.label();
                }
            }
        }
        PREFS.put(id, k == null ? "" : k.toString());
        changed();
        return taken;
    }

    public static void reset(String id) {
        PREFS.remove(id);
        changed();
    }

    public static void resetAll() {
        for (Action a : ACTIONS) PREFS.remove(a.id());
        changed();
    }

    /** The action whose key this is, or null. */
    public static String actionFor(KeyStroke k) {
        for (Action a : ACTIONS) if (k.equals(get(a.id()))) return a.id();
        return null;
    }

    /** The stroke of a key press, with only Ctrl/Shift/Alt kept (no "pressed"/"released" noise). */
    public static KeyStroke of(KeyEvent e) {
        int mods = e.getModifiersEx() & (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK | InputEvent.ALT_DOWN_MASK);
        return KeyStroke.getKeyStroke(e.getKeyCode(), mods);
    }

    public static boolean isModifierKey(int code) {
        return code == KeyEvent.VK_CONTROL || code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_ALT
                || code == KeyEvent.VK_ALT_GRAPH || code == KeyEvent.VK_META || code == KeyEvent.VK_WINDOWS;
    }

    /** "Ctrl+S", "Boşluk", "→", "F5", or "-" for none. */
    public static String text(KeyStroke k) {
        if (k == null) return "-";
        StringBuilder sb = new StringBuilder();
        int m = k.getModifiers();
        if ((m & InputEvent.CTRL_DOWN_MASK) != 0) sb.append("Ctrl+");
        if ((m & InputEvent.ALT_DOWN_MASK) != 0) sb.append("Alt+");
        if ((m & InputEvent.SHIFT_DOWN_MASK) != 0) sb.append("Shift+");
        sb.append(keyName(k.getKeyCode()));
        return sb.toString();
    }

    private static String keyName(int code) {
        switch (code) {
            case KeyEvent.VK_SPACE: return tr("Boşluk");
            case KeyEvent.VK_DELETE: return "Del";
            case KeyEvent.VK_BACK_SPACE: return tr("Geri sil");
            case KeyEvent.VK_ENTER: return "Enter";
            case KeyEvent.VK_LEFT: return "←";
            case KeyEvent.VK_RIGHT: return "→";
            case KeyEvent.VK_UP: return "↑";
            case KeyEvent.VK_DOWN: return "↓";
            case KeyEvent.VK_PAGE_UP: return "PgUp";
            case KeyEvent.VK_PAGE_DOWN: return "PgDn";
            case KeyEvent.VK_HOME: return "Home";
            case KeyEvent.VK_END: return "End";
            case KeyEvent.VK_INSERT: return "Ins";
            case KeyEvent.VK_TAB: return "Tab";
            default: return KeyEvent.getKeyText(code);
        }
    }

    /** Text of a stored tone key (ToneLibrary keeps KeyStroke.toString()). */
    public static String text(String stored) {
        return stored == null ? "-" : text(KeyStroke.getKeyStroke(stored));
    }
}

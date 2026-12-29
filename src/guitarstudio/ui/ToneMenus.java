package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;

import guitarstudio.tone.ToneLibrary;

/** Fills a menu with the saved tones: one sub-menu per folder, then the tones in no folder. */
final class ToneMenus {

    private ToneMenus() {}

    /** label gets the tone and its number (1-based place in the library). */
    static void fill(JComponent menu, ToneLibrary lib, Function<ToneLibrary.Entry, String> label, Consumer<ToneLibrary.Entry> action) {
        for (String f : lib.folders()) {
            List<ToneLibrary.Entry> list = lib.inFolder(f);
            JMenu sub = new JMenu(f + "  (" + list.size() + ")");
            for (ToneLibrary.Entry e : list) sub.add(item(lib, e, label, action));
            if (list.isEmpty()) {
                JMenuItem none = new JMenuItem(tr("Boş klasör"));
                none.setEnabled(false);
                sub.add(none);
            }
            menu.add(sub);
        }
        for (ToneLibrary.Entry e : lib.inFolder("")) menu.add(item(lib, e, label, action));
    }

    private static JMenuItem item(ToneLibrary lib, ToneLibrary.Entry e, Function<ToneLibrary.Entry, String> label, Consumer<ToneLibrary.Entry> action) {
        JMenuItem it = new JMenuItem(String.format("%02d  ", lib.number(e.name())) + label.apply(e));
        it.addActionListener(a -> action.accept(e));
        return it;
    }
}

package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.Color;
import java.awt.Component;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.awt.Window;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;

import guitarstudio.media.Com;

/**
 * Windows' own Open / folder windows (the same one Explorer and other programs use: quick
 * access, OneDrive, search, previews), dressed in the program's colours: the dark theme and
 * our title-bar colour.
 *
 * It is the "Common Item Dialog" COM object (IFileOpenDialog, shobjidl.h). It runs on its
 * own thread, because COM dialogs want a single-threaded apartment; meanwhile the Swing thread
 * keeps painting through a SecondaryLoop, and the owner window is disabled by Windows like
 * with any modal dialog. If anything goes wrong the Swing chooser is used instead.
 */
public final class FileDialogs {

    /** A file type for the "Dosya türü" list, e.g. ("Ses dosyaları", "wav", "mp3"). */
    public record Filter(String name, String... extensions) {}

    private FileDialogs() {}

    /** Picks one or more files; empty when cancelled. folder: where it opens (may be null). */
    public static List<File> openFiles(Component owner, String title, File folder, boolean multiple, Filter... filters) {
        try {
            return show(owner, title, folder, multiple ? FOS_ALLOWMULTISELECT : 0, null, filters);
        } catch (Throwable t) {
            return swingOpen(owner, title, folder, multiple, false, filters);
        }
    }

    /** Picks one file, or null. */
    public static File openFile(Component owner, String title, File folder, Filter... filters) {
        List<File> f = openFiles(owner, title, folder, false, filters);
        return f.isEmpty() ? null : f.get(0);
    }

    /** Picks a folder, or null. okLabel: the text of the OK button ("Klasörü seç"). */
    public static File pickFolder(Component owner, String title, File folder, String okLabel) {
        List<File> f;
        try {
            f = show(owner, title, folder, FOS_PICKFOLDERS, okLabel);
        } catch (Throwable t) {
            f = swingOpen(owner, title, folder, false, true);
        }
        return f.isEmpty() ? null : f.get(0);
    }

    // =====================================================================
    // the native dialog
    // =====================================================================

    private static final GUID CLSID_FILE_OPEN_DIALOG = new GUID("{DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7}");
    private static final GUID IID_FILE_OPEN_DIALOG = new GUID("{d57c7288-d4ad-4768-be02-9d969532d960}");
    private static final GUID IID_SHELL_ITEM = new GUID("{43826d1e-e718-42ee-bc55-a1e261c37bfe}");

    // IFileDialog vtable positions (0-2 IUnknown, 3 IModalWindow::Show)
    private static final int SHOW = 3, SET_FILE_TYPES = 4, SET_OPTIONS = 9, GET_OPTIONS = 10, SET_FOLDER = 12;
    private static final int SET_TITLE = 17, SET_OK_BUTTON_LABEL = 18, GET_RESULT = 20, SET_CLIENT_GUID = 24;
    private static final int GET_RESULTS = 27; // IFileOpenDialog
    // IShellItem / IShellItemArray
    private static final int ITEM_GET_DISPLAY_NAME = 5, ARRAY_GET_COUNT = 7, ARRAY_GET_ITEM_AT = 8;
    private static final int SIGDN_FILESYSPATH = 0x80058000;

    private static final int FOS_PICKFOLDERS = 0x20, FOS_FORCEFILESYSTEM = 0x40, FOS_ALLOWMULTISELECT = 0x200;
    private static final int FOS_PATHMUSTEXIST = 0x800, FOS_FILEMUSTEXIST = 0x1000;
    private static final int ERROR_CANCELLED = 0x800704C7;

    /** Remembers the last folder per kind of dialog (Windows does it per client GUID). */
    private static final GUID CLIENT_FILES = new GUID("{7d2b6f3e-41a8-4c1b-9f43-6a1f0c3b9e01}");
    private static final GUID CLIENT_FOLDERS = new GUID("{7d2b6f3e-41a8-4c1b-9f43-6a1f0c3b9e02}");

    interface Shell extends StdCallLibrary {
        Shell INSTANCE = Native.load("shell32", Shell.class);
        int SHCreateItemFromParsingName(WString path, Pointer bindContext, GUID riid, PointerByReference item);
    }

    interface Dwm extends StdCallLibrary {
        Dwm INSTANCE = Native.load("dwmapi", Dwm.class);
        int DwmSetWindowAttribute(WinDef.HWND hwnd, int attribute, IntByReference value, int size);
    }

    /** Thrown by the dialog thread when the native dialog could not be made. */
    private static final class Failed extends RuntimeException {
        Failed(String s) { super(s); }
    }

    private static List<File> show(Component owner, String title, File folder, int options, String okLabel, Filter... filters) {
        if (!System.getProperty("os.name", "").startsWith("Windows")) throw new Failed("not Windows");
        Window w = owner == null ? null : (owner instanceof Window ow ? ow : SwingUtilities.getWindowAncestor(owner));
        Pointer ownerHwnd = w != null && w.isDisplayable() ? Native.getComponentPointer(w) : null;

        List<File> result = new ArrayList<>();
        Throwable[] error = new Throwable[1];
        Runnable job = () -> {
            try {
                result.addAll(run(ownerHwnd, title, folder, options, okLabel, filters));
            } catch (Throwable t) {
                error[0] = t;
            }
        };
        if (EventQueue.isDispatchThread()) {
            // keep Swing painting (and the progress of a running export) while Windows shows the dialog
            SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            Thread t = new Thread(() -> {
                job.run();
                loop.exit();
            }, "file-dialog");
            t.setDaemon(true);
            t.start();
            loop.enter(); // returns at once if the dialog was already closed
            joinQuietly(t);
        } else {
            job.run();
        }
        if (error[0] != null) throw error[0] instanceof RuntimeException re ? re : new Failed(error[0].toString());
        return result;
    }

    private static void joinQuietly(Thread t) {
        try { t.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** Runs on the dialog thread. */
    private static List<File> run(Pointer owner, String title, File folder, int options, String okLabel, Filter[] filters) {
        int init = Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED).intValue();
        if (init < 0) throw new Failed("CoInitializeEx " + Integer.toHexString(init));
        Pointer dialog = null;
        Watcher watcher = null;
        try {
            preferDarkMode();
            PointerByReference ref = new PointerByReference();
            int hr = Ole32.INSTANCE.CoCreateInstance(CLSID_FILE_OPEN_DIALOG, null, 1 /* in-process */, IID_FILE_OPEN_DIALOG, ref).intValue();
            if (hr < 0) throw new Failed("CoCreateInstance " + Integer.toHexString(hr));
            dialog = ref.getValue();

            IntByReference current = new IntByReference();
            Com.call(dialog, GET_OPTIONS, current);
            Com.call(dialog, SET_OPTIONS, current.getValue() | options | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST
                    | ((options & FOS_PICKFOLDERS) == 0 ? FOS_FILEMUSTEXIST : 0));
            Com.call(dialog, SET_CLIENT_GUID, (options & FOS_PICKFOLDERS) != 0 ? CLIENT_FOLDERS : CLIENT_FILES);
            if (title != null) Com.call(dialog, SET_TITLE, new WString(title));
            if (okLabel != null) Com.call(dialog, SET_OK_BUTTON_LABEL, new WString(okLabel));

            Memory specs = null;
            List<Memory> keep = new ArrayList<>(); // the strings must live until Show returns
            if (filters != null && filters.length > 0) {
                List<String[]> rows = new ArrayList<>();
                for (Filter f : filters) rows.add(new String[]{f.name(), spec(f.extensions())});
                if (filters.length > 1 || filters[0].extensions().length > 0) rows.add(new String[]{tr("Tüm dosyalar"), tr("*.*")});
                specs = new Memory((long) rows.size() * 2 * Native.POINTER_SIZE);
                for (int i = 0; i < rows.size(); i++) {
                    for (int j = 0; j < 2; j++) {
                        Memory s = wide(rows.get(i)[j]);
                        keep.add(s);
                        specs.setPointer((long) (i * 2 + j) * Native.POINTER_SIZE, s);
                    }
                }
                Com.call(dialog, SET_FILE_TYPES, rows.size(), specs);
            }

            File start = folder;
            while (start != null && !start.isDirectory()) start = start.getParentFile();
            if (start != null) {
                PointerByReference item = new PointerByReference();
                if (Shell.INSTANCE.SHCreateItemFromParsingName(new WString(start.getAbsolutePath()), null, IID_SHELL_ITEM, item) >= 0) {
                    Com.call(dialog, SET_FOLDER, item.getValue());
                    Com.release(item.getValue());
                }
            }

            watcher = new Watcher(Kernel32.INSTANCE.GetCurrentThreadId());
            watcher.start();
            hr = Com.call(dialog, SHOW, owner);
            if (hr == ERROR_CANCELLED) return List.of();
            if (hr < 0) throw new Failed("Show " + Integer.toHexString(hr));

            List<File> out = new ArrayList<>();
            if ((options & FOS_ALLOWMULTISELECT) != 0) {
                PointerByReference arr = new PointerByReference();
                if (Com.call(dialog, GET_RESULTS, arr) >= 0) {
                    IntByReference count = new IntByReference();
                    Com.call(arr.getValue(), ARRAY_GET_COUNT, count);
                    for (int i = 0; i < count.getValue(); i++) {
                        PointerByReference item = new PointerByReference();
                        if (Com.call(arr.getValue(), ARRAY_GET_ITEM_AT, i, item) < 0) continue;
                        File f = path(item.getValue());
                        if (f != null) out.add(f);
                        Com.release(item.getValue());
                    }
                    Com.release(arr.getValue());
                }
            } else {
                PointerByReference item = new PointerByReference();
                if (Com.call(dialog, GET_RESULT, item) >= 0) {
                    File f = path(item.getValue());
                    if (f != null) out.add(f);
                    Com.release(item.getValue());
                }
            }
            keep.clear();
            return out;
        } finally {
            if (watcher != null) watcher.done = true;
            Com.release(dialog);
            Ole32.INSTANCE.CoUninitialize();
        }
    }

    /** "*.wav;*.mp3" */
    private static String spec(String[] extensions) {
        if (extensions.length == 0) return "*.*";
        StringBuilder b = new StringBuilder();
        for (String e : extensions) {
            if (b.length() > 0) b.append(';');
            b.append("*.").append(e);
        }
        return b.toString();
    }

    private static Memory wide(String s) {
        Memory m = new Memory((s.length() + 1L) * 2);
        m.setWideString(0, s);
        return m;
    }

    private static File path(Pointer shellItem) {
        PointerByReference name = new PointerByReference();
        if (Com.call(shellItem, ITEM_GET_DISPLAY_NAME, SIGDN_FILESYSPATH, name) < 0) return null;
        String s = name.getValue().getWideString(0);
        Ole32.INSTANCE.CoTaskMemFree(name.getValue());
        return new File(s);
    }

    // ---- colours ----

    private static boolean darkModeAsked;

    /**
     * Asks Windows to draw this program's native windows dark, whatever the system setting is.
     * It is SetPreferredAppMode(ForceDark), number 135 of uxtheme.dll: not in the SDK headers, but
     * the way Explorer-style programs turn on the dark theme for their dialogs (Windows 10 1809+).
     */
    private static synchronized void preferDarkMode() {
        if (darkModeAsked) return;
        darkModeAsked = true;
        try {
            WinDef.HMODULE ux = Kernel32.INSTANCE.LoadLibraryEx("uxtheme.dll", null, 0x800 /* system folder only */);
            if (ux == null) return;
            Pointer setPreferredAppMode = Kernel32.INSTANCE.GetProcAddress(ux, 135);
            Pointer flushMenuThemes = Kernel32.INSTANCE.GetProcAddress(ux, 136);
            if (setPreferredAppMode != null) Function.getFunction(setPreferredAppMode).invokeInt(new Object[]{2});
            if (flushMenuThemes != null) Function.getFunction(flushMenuThemes).invokeVoid(new Object[0]);
        } catch (Throwable ignored) {
            // older Windows: the dialog simply follows the system theme
        }
    }

    /**
     * Finds the dialog window once Windows has made it and gives its title bar our colours
     * (Windows 11 DWM attributes; on Windows 10 only the dark title bar applies).
     */
    private static final class Watcher extends Thread {
        private final int threadId;
        volatile boolean done;
        private final Set<Pointer> styled = new HashSet<>();

        Watcher(int threadId) {
            super("file-dialog-colours");
            this.threadId = threadId;
            setDaemon(true);
        }

        @Override
        public void run() {
            long until = System.currentTimeMillis() + 10_000; // only needed while it opens
            while (!done && System.currentTimeMillis() < until) {
                User32.INSTANCE.EnumThreadWindows(threadId, (WinUser.WNDENUMPROC) (hwnd, data) -> {
                    if (styled.add(hwnd.getPointer()) && User32.INSTANCE.IsWindowVisible(hwnd)) style(hwnd);
                    else if (!User32.INSTANCE.IsWindowVisible(hwnd)) styled.remove(hwnd.getPointer());
                    return true;
                }, null);
                try { Thread.sleep(15); } catch (InterruptedException e) { return; }
            }
        }

        private static void style(WinDef.HWND hwnd) {
            try {
                set(hwnd, 20, 1);                                // DWMWA_USE_IMMERSIVE_DARK_MODE
                set(hwnd, 35, colorRef(Theme.SURFACE_LOW));      // DWMWA_CAPTION_COLOR
                set(hwnd, 34, colorRef(Theme.LINE));             // DWMWA_BORDER_COLOR
                set(hwnd, 36, colorRef(Theme.TEXT));             // DWMWA_TEXT_COLOR
            } catch (Throwable ignored) {
                // no DWM: plain title bar
            }
        }

        private static void set(WinDef.HWND hwnd, int attribute, int value) {
            Dwm.INSTANCE.DwmSetWindowAttribute(hwnd, attribute, new IntByReference(value), 4);
        }

        private static int colorRef(Color c) {
            return c.getRed() | (c.getGreen() << 8) | (c.getBlue() << 16); // 0x00BBGGRR
        }
    }

    // =====================================================================
    // fallback: the Swing chooser (not Windows, or the native dialog failed)
    // =====================================================================

    private static List<File> swingOpen(Component owner, String title, File folder, boolean multiple, boolean folders, Filter... filters) {
        JFileChooser fc = new JFileChooser(folder);
        fc.setDialogTitle(title);
        fc.setMultiSelectionEnabled(multiple);
        if (folders) fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (filters != null) {
            for (Filter f : filters) {
                if (f.extensions().length > 0) fc.addChoosableFileFilter(new FileNameExtensionFilter(f.name(), f.extensions()));
            }
            if (filters.length > 0 && fc.getChoosableFileFilters().length > 1) fc.setFileFilter(fc.getChoosableFileFilters()[1]);
        }
        if (fc.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) return List.of();
        if (multiple) return List.of(fc.getSelectedFiles());
        return fc.getSelectedFile() == null ? List.of() : List.of(fc.getSelectedFile());
    }
}

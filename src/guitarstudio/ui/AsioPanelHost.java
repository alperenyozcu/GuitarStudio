package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Canvas;
import java.awt.Dimension;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.RECT;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;

import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;

/**
 * Shows the ASIO driver's own settings window (ASIO4ALL: buffer size, devices) inside the
 * Aygıtlar screen instead of as a separate window.
 *
 * The driver opens its window itself, so there is nothing to draw it with: after asking
 * the driver for it we look for the new window of our process, take away its title bar
 * and make it a child of a native canvas in this panel (Win32 SetParent). If no new
 * window turns up, or Windows refuses, the driver's window simply stays where it opened,
 * as before.
 */
final class AsioPanelHost extends JPanel {

    private static final int GWL_STYLE = -16, GWL_EXSTYLE = -20;
    private static final int WS_CHILD = 0x40000000, WS_POPUP = 0x80000000, WS_CAPTION = 0x00C00000,
            WS_THICKFRAME = 0x00040000, WS_SYSMENU = 0x00080000, WS_MINIMIZEBOX = 0x00020000,
            WS_MAXIMIZEBOX = 0x00010000, WS_CLIPCHILDREN = 0x02000000;
    private static final int WS_EX_DLGMODALFRAME = 0x1, WS_EX_TOPMOST = 0x8, WS_EX_TOOLWINDOW = 0x80,
            WS_EX_WINDOWEDGE = 0x100, WS_EX_CLIENTEDGE = 0x200, WS_EX_APPWINDOW = 0x40000;
    private static final int FRAME_STYLES = WS_POPUP | WS_CAPTION | WS_THICKFRAME | WS_SYSMENU | WS_MINIMIZEBOX | WS_MAXIMIZEBOX;
    private static final int FRAME_EX_STYLES = WS_EX_DLGMODALFRAME | WS_EX_WINDOWEDGE | WS_EX_CLIENTEDGE
            | WS_EX_APPWINDOW | WS_EX_TOOLWINDOW | WS_EX_TOPMOST;
    private static final int SWP_NOSIZE = 0x1, SWP_NOMOVE = 0x2, SWP_NOZORDER = 0x4, SWP_FRAMECHANGED = 0x20, SWP_SHOWWINDOW = 0x40;
    private static final int WM_CLOSE = 0x10;

    /** DPI functions of Windows 10 (not in JNA's User32). */
    interface Dpi extends com.sun.jna.win32.StdCallLibrary {
        Dpi I = Native.load("user32", Dpi.class);
        Pointer SetThreadDpiAwarenessContext(Pointer context);
    }

    private final Canvas canvas = new Canvas();
    private final Runnable layoutChanged;
    private HWND panel;          // the driver's window while it is inside
    private Timer watch;         // notices when the driver closes its window
    private boolean popupsWereLight;

    /** layoutChanged: called when the panel appears or goes (the card makes room for it). */
    AsioPanelHost(Runnable layoutChanged) {
        super(new BorderLayout(0, 6));
        this.layoutChanged = layoutChanged;
        setOpaque(false);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.text(tr("Sürücü ayarları (ASIO paneli)"), Theme.LABEL_LG, Theme.TEXT), BorderLayout.WEST);
        FlatButton close = FlatButton.secondary(tr("Kapat")).icon(Glyph.CLOSE, 14, Theme.TEXT_MUTED).height(26);
        close.setFont(Theme.LABEL_SM);
        close.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 10));
        close.setToolTipText(tr("ASIO panelini kapat (ayarlar kalır)"));
        close.addActionListener(e -> close());
        head.add(close, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);
        canvas.setBackground(Theme.SURFACE_LOWEST);
        // exactly as big as the driver's window, at the top left
        JPanel holder = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        holder.setOpaque(false);
        holder.add(canvas);
        add(holder, BorderLayout.CENTER);
        setVisible(false);
    }

    boolean isOpen() { return panel != null; }

    /**
     * Asks the driver for its window and moves it in here when it shows up. openDriverPanel
     * gets a step to run on the driver's thread just before: Windows only lets a window into
     * another one when both use the same DPI mode, so that thread takes the program's mode.
     * notFound runs when no window could be moved in (it then stays where it opened).
     */
    void open(Consumer<Runnable> openDriverPanel, Runnable notFound) {
        if (isOpen()) return;
        Set<Pointer> before = windows();
        openDriverPanel.accept(() -> {
            try {
                // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE, the mode of Java's windows. (Copying the
                // context of our own frame, or the V2 mode, leaves dialogs "system aware" and
                // SetParent then fails with error 5023; tested on Windows 11.)
                Dpi.I.SetThreadDpiAwarenessContext(Pointer.createConstant(-3L)); // long: the int overload would not sign-extend
            } catch (Throwable ignored) {
                // older Windows: no DPI modes, nothing to match
            }
        });
        long until = System.currentTimeMillis() + 4000;
        Timer t = new Timer(100, null);
        t.addActionListener(e -> {
            HWND found = newWindow(before);
            if (found != null) {
                t.stop();
                embed(found, notFound);
            } else if (System.currentTimeMillis() > until) {
                t.stop();
                if (notFound != null) notFound.run();
            }
        });
        t.start();
    }

    /** Closes the driver's window (the driver keeps the settings made in it). */
    void close() {
        if (panel != null && User32.INSTANCE.IsWindow(panel)) User32.INSTANCE.PostMessage(panel, WM_CLOSE, null, null);
        gone();
    }

    private void embed(HWND w, Runnable notFound) {
        // size of its inside (without the title bar we take away), in pixels
        RECT client = new RECT();
        User32.INSTANCE.GetClientRect(w, client);
        int pw = Math.max(160, client.right - client.left), ph = Math.max(100, client.bottom - client.top);
        double scale = getGraphicsConfiguration() == null ? 1 : getGraphicsConfiguration().getDefaultTransform().getScaleX();
        canvas.setPreferredSize(new Dimension((int) Math.ceil(pw / scale), (int) Math.ceil(ph / scale)));
        panel = w;
        // Swing menus must be windows of their own, or the native panel would cover them
        popupsWereLight = JPopupMenu.getDefaultLightWeightPopupEnabled();
        JPopupMenu.setDefaultLightWeightPopupEnabled(false);
        setVisible(true);
        layoutChanged.run();
        SwingUtilities.invokeLater(() -> {
            if (panel != w || !canvas.isDisplayable()) return;
            HWND host = new HWND(Native.getComponentPointer(canvas));
            // the canvas must not paint over its new child
            User32.INSTANCE.SetWindowLong(host, GWL_STYLE, User32.INSTANCE.GetWindowLong(host, GWL_STYLE) | WS_CLIPCHILDREN);
            // a child window: no title bar or frame of its own
            int oldStyle = User32.INSTANCE.GetWindowLong(w, GWL_STYLE);
            int oldEx = User32.INSTANCE.GetWindowLong(w, GWL_EXSTYLE);
            User32.INSTANCE.SetWindowLong(w, GWL_STYLE, (oldStyle & ~FRAME_STYLES) | WS_CHILD);
            User32.INSTANCE.SetWindowLong(w, GWL_EXSTYLE, oldEx & ~FRAME_EX_STYLES);
            User32.INSTANCE.SetParent(w, host);
            HWND parent = User32.INSTANCE.GetParent(w);
            boolean inside = parent != null && parent.getPointer().equals(host.getPointer());
            if (!inside) {
                // Windows refused: give the window its frame back where it is
                User32.INSTANCE.SetWindowLong(w, GWL_STYLE, oldStyle);
                User32.INSTANCE.SetWindowLong(w, GWL_EXSTYLE, oldEx);
                User32.INSTANCE.SetWindowPos(w, null, 0, 0, 0, 0, SWP_NOZORDER | SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_SHOWWINDOW);
                gone();
                if (notFound != null) notFound.run();
                return;
            }
            User32.INSTANCE.SetWindowPos(w, null, 0, 0, pw, ph, SWP_NOZORDER | SWP_FRAMECHANGED | SWP_SHOWWINDOW);
        });
        watch = new Timer(400, e -> {
            if (panel == null || !User32.INSTANCE.IsWindow(panel)) gone();
        });
        watch.start();
    }

    /** The driver's window is closed (or stayed outside): hide this part again. */
    private void gone() {
        if (watch != null) watch.stop();
        watch = null;
        if (panel == null) return;
        panel = null;
        JPopupMenu.setDefaultLightWeightPopupEnabled(popupsWereLight);
        setVisible(false);
        layoutChanged.run();
    }

    // ---- finding the driver's window ----

    /** The visible top-level windows of this process. */
    private static Set<Pointer> windows() {
        Set<Pointer> out = new HashSet<>();
        int me = Kernel32.INSTANCE.GetCurrentProcessId();
        User32.INSTANCE.EnumWindows((WinUser.WNDENUMPROC) (h, data) -> {
            IntByReference pid = new IntByReference();
            User32.INSTANCE.GetWindowThreadProcessId(h, pid);
            if (pid.getValue() == me && User32.INSTANCE.IsWindowVisible(h)) out.add(h.getPointer());
            return true;
        }, null);
        return out;
    }

    /** The biggest new visible window of this process that is not one of Java's own. */
    private static HWND newWindow(Set<Pointer> before) {
        HWND[] best = {null};
        int[] bestArea = {0};
        int me = Kernel32.INSTANCE.GetCurrentProcessId();
        User32.INSTANCE.EnumWindows((WinUser.WNDENUMPROC) (h, data) -> {
            IntByReference pid = new IntByReference();
            User32.INSTANCE.GetWindowThreadProcessId(h, pid);
            if (pid.getValue() != me || !User32.INSTANCE.IsWindowVisible(h) || before.contains(h.getPointer())) return true;
            char[] cls = new char[128];
            User32.INSTANCE.GetClassName(h, cls, cls.length);
            String c = Native.toString(cls);
            if (c.startsWith("SunAwt") || c.equals("tooltips_class32") || c.startsWith("IME") || c.startsWith("MSCTF")) return true;
            RECT r = new RECT();
            User32.INSTANCE.GetWindowRect(h, r);
            int area = (r.right - r.left) * (r.bottom - r.top);
            if (area > bestArea[0] && r.right - r.left > 100 && r.bottom - r.top > 60) {
                bestArea[0] = area;
                best[0] = h;
            }
            return true;
        }, null);
        return best[0];
    }
}

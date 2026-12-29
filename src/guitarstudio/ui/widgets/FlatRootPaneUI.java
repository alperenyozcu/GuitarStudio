package guitarstudio.ui.widgets;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager2;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import javax.swing.event.MouseInputAdapter;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicRootPaneUI;

import guitarstudio.ui.Theme;

/**
 * Draws every window's frame and title bar in the program's colours instead of the Windows
 * ones (Theme.install turns it on for all frames and dialogs, message boxes and file
 * dialogs included).
 *
 * A decorated root pane gets: a thin edge you can drag to resize, and a title bar with the
 * logo, the title and the window buttons. A window that draws its own title bar (the main
 * window's top bar) sets the client property {@link #OWN_TITLE_BAR} and only gets the edge.
 */
public final class FlatRootPaneUI extends BasicRootPaneUI {

    /** Client property: true = the window's content has its own title bar. */
    public static final String OWN_TITLE_BAR = "guitarstudio.ownTitleBar";

    private static final int EDGE = 5;   // grab width for resizing, in pixels
    public static final int TITLE_H = 36;

    private JRootPane root;
    private Window window;
    private JComponent titleBar;
    private Resizer resizer;
    private final WindowAdapter activation = new WindowAdapter() {
        @Override public void windowActivated(WindowEvent e) { repaintFrame(); }
        @Override public void windowDeactivated(WindowEvent e) { repaintFrame(); }
    };
    private final PropertyChangeListener titleListener = e -> { if (titleBar != null) titleBar.repaint(); };
    private final java.awt.event.WindowStateListener stateListener = e -> {
        if (root != null) {
            root.revalidate();
            repaintFrame();
        }
    };

    public static ComponentUI createUI(JComponent c) { return new FlatRootPaneUI(); }

    @Override
    public void installUI(JComponent c) {
        super.installUI(c);
        root = (JRootPane) c;
        if (root.getWindowDecorationStyle() != JRootPane.NONE) installDecorations();
    }

    @Override
    public void uninstallUI(JComponent c) {
        uninstallDecorations();
        super.uninstallUI(c);
        root = null;
    }

    @Override
    public void propertyChange(PropertyChangeEvent e) {
        super.propertyChange(e);
        String name = e.getPropertyName();
        if ("windowDecorationStyle".equals(name) || OWN_TITLE_BAR.equals(name)) {
            uninstallDecorations();
            if (root.getWindowDecorationStyle() != JRootPane.NONE) installDecorations();
        } else if ("ancestor".equals(name) && root.getWindowDecorationStyle() != JRootPane.NONE) {
            unhookWindow();
            hookWindow();
        }
    }

    private boolean installed;

    private void installDecorations() {
        installed = true;
        root.setBorder(new Edge());
        root.setLayout(new Layout());
        if (!Boolean.TRUE.equals(root.getClientProperty(OWN_TITLE_BAR))) {
            titleBar = new TitleBar();
            root.getLayeredPane().add(titleBar, JLayeredPane.FRAME_CONTENT_LAYER);
        }
        hookWindow();
        root.revalidate();
        root.repaint();
    }

    private void uninstallDecorations() {
        if (!installed) return;
        installed = false;
        unhookWindow();
        if (titleBar != null) root.getLayeredPane().remove(titleBar);
        titleBar = null;
        root.setBorder(null);
        root.setLayout(createDefaultLayout());
        root.revalidate();
    }

    private static LayoutManager2 createDefaultLayout() {
        return (LayoutManager2) new JRootPane().getLayout();
    }

    private void hookWindow() {
        Component parent = root.getParent();
        window = parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(root);
        if (window == null) return;
        resizer = new Resizer();
        window.addMouseListener(resizer);
        window.addMouseMotionListener(resizer);
        window.addWindowListener(activation);
        window.addWindowStateListener(stateListener);
        window.addPropertyChangeListener("title", titleListener);
    }

    private void unhookWindow() {
        if (window == null) return;
        window.removeMouseListener(resizer);
        window.removeMouseMotionListener(resizer);
        window.removeWindowListener(activation);
        window.removeWindowStateListener(stateListener);
        window.removePropertyChangeListener("title", titleListener);
        window = null;
    }

    private void repaintFrame() {
        if (root != null) root.repaint();
    }

    private boolean resizable() {
        Window w = window;
        if (w instanceof Frame) return ((Frame) w).isResizable() && !WindowButtons.isMaximized(w);
        if (w instanceof Dialog) return ((Dialog) w).isResizable();
        return false;
    }

    // ---------------------------------------------------------------

    /** The window's edge: a 1 px line, wider (and grabbable) when the window can be resized. */
    private final class Edge extends AbstractBorder {
        @Override public Insets getBorderInsets(Component c, Insets i) {
            int n = WindowButtons.isMaximized(window) ? 0 : resizable() ? EDGE : 1;
            i.set(n, n, n, n);
            return i;
        }

        @Override public void paintBorder(Component c, Graphics g0, int x, int y, int w, int h) {
            Insets in = getBorderInsets(c, new Insets(0, 0, 0, 0));
            if (in.top == 0) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setColor(Theme.SURFACE_LOW);
            g.fillRect(x, y, w, in.top);
            g.fillRect(x, y + h - in.bottom, w, in.bottom);
            g.fillRect(x, y, in.left, h);
            g.fillRect(x + w - in.right, y, in.right, h);
            boolean active = window != null && window.isActive();
            g.setColor(active ? Theme.OUTLINE : Theme.LINE);
            g.drawRect(x, y, w - 1, h - 1);
            g.dispose();
        }
    }

    /** Title bar for dialogs and other windows: logo, title, buttons. */
    private final class TitleBar extends JPanel {
        TitleBar() {
            super(new BorderLayout());
            setBackground(Theme.SURFACE_LOW);
            setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE));
            JLabel text = new JLabel() {
                @Override public String getText() {
                    String t = window == null ? "" : WindowButtons.title(window);
                    return t == null || t.isEmpty() ? "GuitarStudio" : t;
                }
            };
            text.setFont(Theme.LABEL_LG);
            text.setForeground(Theme.TEXT);
            text.setIcon(Theme.logoIcon(18));
            text.setIconTextGap(10);
            text.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
            add(text, BorderLayout.CENTER);
            WindowButtons.makeDraggable(this);
        }

        @Override public void addNotify() {
            super.addNotify();
            // the buttons depend on the window type, known once the bar is in a window
            if (getComponentCount() == 1) {
                Window w = SwingUtilities.getWindowAncestor(this);
                if (w != null) add(new WindowButtons(w, TITLE_H - 1), BorderLayout.EAST);
            }
        }

        @Override public Dimension getPreferredSize() { return new Dimension(200, TITLE_H); }
    }

    /** Lays out the title bar on top and the content under it, inside the edge. */
    private final class Layout implements LayoutManager2 {
        private Dimension size(Container parent, boolean min) {
            Insets i = parent.getInsets();
            Dimension c = root.getContentPane() == null ? new Dimension()
                    : min ? root.getContentPane().getMinimumSize() : root.getContentPane().getPreferredSize();
            int w = c.width, h = c.height;
            if (root.getJMenuBar() != null) {
                Dimension m = root.getJMenuBar().getPreferredSize();
                w = Math.max(w, m.width);
                h += m.height;
            }
            if (titleBar != null) h += TITLE_H;
            return new Dimension(w + i.left + i.right, h + i.top + i.bottom);
        }

        @Override public Dimension preferredLayoutSize(Container parent) { return size(parent, false); }
        @Override public Dimension minimumLayoutSize(Container parent) { return size(parent, true); }
        @Override public Dimension maximumLayoutSize(Container target) { return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE); }

        @Override public void layoutContainer(Container parent) {
            Insets i = parent.getInsets();
            int w = parent.getWidth() - i.left - i.right, h = parent.getHeight() - i.top - i.bottom;
            if (root.getLayeredPane() != null) root.getLayeredPane().setBounds(i.left, i.top, w, h);
            if (root.getGlassPane() != null) root.getGlassPane().setBounds(i.left, i.top, w, h);
            int y = 0;
            if (titleBar != null) {
                titleBar.setBounds(0, 0, w, TITLE_H);
                y = TITLE_H;
            }
            if (root.getJMenuBar() != null) {
                int mh = root.getJMenuBar().getPreferredSize().height;
                root.getJMenuBar().setBounds(0, y, w, mh);
                y += mh;
            }
            if (root.getContentPane() != null) root.getContentPane().setBounds(0, y, w, Math.max(0, h - y));
        }

        @Override public void addLayoutComponent(String name, Component comp) {}
        @Override public void removeLayoutComponent(Component comp) {}
        @Override public void addLayoutComponent(Component comp, Object constraints) {}
        @Override public float getLayoutAlignmentX(Container target) { return 0f; }
        @Override public float getLayoutAlignmentY(Container target) { return 0f; }
        @Override public void invalidateLayout(Container target) {}
    }

    /** Resizes the window by its edge. The edge is only part of the root pane, so the window gets the mouse there. */
    private final class Resizer extends MouseInputAdapter {
        private int edge = -1;      // Cursor.*_RESIZE_CURSOR while dragging, -1 = not resizing
        private Point start;
        private Rectangle startBounds;

        private int edgeAt(Point p) {
            Window w = window;
            if (w == null || !resizable()) return -1;
            int x = p.x, y = p.y, ww = w.getWidth(), hh = w.getHeight(), c = EDGE * 3;
            boolean l = x < EDGE, r = x >= ww - EDGE, t = y < EDGE, b = y >= hh - EDGE;
            boolean lc = x < c, rc = x >= ww - c, tc = y < c, bc = y >= hh - c;
            if ((t && lc) || (l && tc)) return Cursor.NW_RESIZE_CURSOR;
            if ((t && rc) || (r && tc)) return Cursor.NE_RESIZE_CURSOR;
            if ((b && lc) || (l && bc)) return Cursor.SW_RESIZE_CURSOR;
            if ((b && rc) || (r && bc)) return Cursor.SE_RESIZE_CURSOR;
            if (t) return Cursor.N_RESIZE_CURSOR;
            if (b) return Cursor.S_RESIZE_CURSOR;
            if (l) return Cursor.W_RESIZE_CURSOR;
            if (r) return Cursor.E_RESIZE_CURSOR;
            return -1;
        }

        @Override public void mouseMoved(MouseEvent e) {
            if (window == null) return;
            int k = edgeAt(e.getPoint());
            window.setCursor(k < 0 ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(k));
        }

        @Override public void mouseExited(MouseEvent e) {
            if (edge < 0 && window != null) window.setCursor(Cursor.getDefaultCursor());
        }

        @Override public void mousePressed(MouseEvent e) {
            edge = edgeAt(e.getPoint());
            if (edge < 0) return;
            start = e.getLocationOnScreen();
            startBounds = window.getBounds();
        }

        @Override public void mouseReleased(MouseEvent e) { edge = -1; }

        @Override public void mouseDragged(MouseEvent e) {
            if (edge < 0 || window == null) return;
            int dx = e.getXOnScreen() - start.x, dy = e.getYOnScreen() - start.y;
            Rectangle r = new Rectangle(startBounds);
            Dimension min = window.getMinimumSize();
            int minW = Math.max(min.width, 200), minH = Math.max(min.height, TITLE_H + 40);
            boolean west = edge == Cursor.W_RESIZE_CURSOR || edge == Cursor.NW_RESIZE_CURSOR || edge == Cursor.SW_RESIZE_CURSOR;
            boolean east = edge == Cursor.E_RESIZE_CURSOR || edge == Cursor.NE_RESIZE_CURSOR || edge == Cursor.SE_RESIZE_CURSOR;
            boolean north = edge == Cursor.N_RESIZE_CURSOR || edge == Cursor.NW_RESIZE_CURSOR || edge == Cursor.NE_RESIZE_CURSOR;
            boolean south = edge == Cursor.S_RESIZE_CURSOR || edge == Cursor.SW_RESIZE_CURSOR || edge == Cursor.SE_RESIZE_CURSOR;
            if (east) r.width = Math.max(minW, startBounds.width + dx);
            if (south) r.height = Math.max(minH, startBounds.height + dy);
            if (west) {
                r.width = Math.max(minW, startBounds.width - dx);
                r.x = startBounds.x + startBounds.width - r.width;
            }
            if (north) {
                r.height = Math.max(minH, startBounds.height - dy);
                r.y = startBounds.y + startBounds.height - r.height;
            }
            window.setBounds(r);
            window.validate();
        }
    }
}

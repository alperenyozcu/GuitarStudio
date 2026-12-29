package guitarstudio.ui.widgets;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import guitarstudio.ui.Theme;

/**
 * Minimize, maximize / restore and close, drawn in the program's colours instead of the
 * Windows title bar. Dialogs only get the close button.
 *
 * Also the helpers every custom title bar needs: drag the window by it, double-click to
 * maximize, and maximize without covering the taskbar.
 */
public final class WindowButtons extends JPanel {

    public static final int BUTTON_W = 46;

    private enum Kind { MINIMIZE, MAXIMIZE, CLOSE }

    private final int height;

    public WindowButtons(Window w, int height) {
        super(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        this.height = height;
        setOpaque(false);
        if (w instanceof Frame) {
            add(new Button(w, Kind.MINIMIZE));
            if (((Frame) w).isResizable()) add(new Button(w, Kind.MAXIMIZE));
        }
        add(new Button(w, Kind.CLOSE));
    }

    private final class Button extends JComponent {
        private final Window window;
        private final Kind kind;
        private boolean hover, pressed;

        Button(Window window, Kind kind) {
            this.window = window;
            this.kind = kind;
            setPreferredSize(new Dimension(BUTTON_W, height));
            setToolTipText(kind == Kind.MINIMIZE ? tr("Simge durumuna küçült") : kind == Kind.CLOSE ? tr("Kapat") : tr("Ekranı kapla / geri al"));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; pressed = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) { pressed = true; repaint(); } }
                @Override public void mouseReleased(MouseEvent e) {
                    boolean click = pressed && hover;
                    pressed = false;
                    repaint();
                    if (click) act();
                }
            });
        }

        private void act() {
            switch (kind) {
                case MINIMIZE: ((Frame) window).setExtendedState(((Frame) window).getExtendedState() | Frame.ICONIFIED); break;
                case MAXIMIZE: toggleMaximized((Frame) window); break;
                default: window.dispatchEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSING)); break;
            }
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            boolean close = kind == Kind.CLOSE;
            if (hover) {
                g.setColor(close ? (pressed ? new Color(0xB91C1C) : new Color(0xDC2626))
                        : pressed ? Theme.CONTAINER_HIGHEST : Theme.CONTAINER_HIGH);
                g.fillRect(0, 0, w, h);
            }
            g.setColor(hover && close ? Color.WHITE : window.isActive() ? Theme.TEXT : Theme.TEXT_MUTED);
            g.setStroke(new BasicStroke(1.1f));
            int cx = w / 2, cy = h / 2;
            switch (kind) {
                case MINIMIZE:
                    g.drawLine(cx - 5, cy, cx + 5, cy);
                    break;
                case MAXIMIZE:
                    if (isMaximized(window)) { // two overlapping squares: restore
                        g.drawRoundRect(cx - 5, cy - 3, 8, 8, 2, 2);
                        g.drawLine(cx - 3, cy - 5, cx + 5, cy - 5);
                        g.drawLine(cx + 5, cy - 5, cx + 5, cy + 3);
                    } else {
                        g.drawRoundRect(cx - 5, cy - 5, 10, 10, 2, 2);
                    }
                    break;
                default:
                    g.drawLine(cx - 5, cy - 5, cx + 5, cy + 5);
                    g.drawLine(cx - 5, cy + 5, cx + 5, cy - 5);
                    break;
            }
            g.dispose();
        }
    }

    // ---------------------------------------------------------------
    // helpers for title bars
    // ---------------------------------------------------------------

    public static boolean isMaximized(Window w) {
        return w instanceof Frame && (((Frame) w).getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
    }

    /** Maximizes to the screen minus the taskbar (a window without a Windows frame would cover it). */
    public static void toggleMaximized(Frame f) {
        if (isMaximized(f)) {
            f.setExtendedState(Frame.NORMAL);
            return;
        }
        GraphicsConfiguration gc = f.getGraphicsConfiguration();
        Rectangle screen = gc.getBounds();
        Insets bar = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        // the bounds are taken relative to the screen the window is on
        f.setMaximizedBounds(new Rectangle(bar.left, bar.top, screen.width - bar.left - bar.right, screen.height - bar.top - bar.bottom));
        f.setExtendedState(f.getExtendedState() | Frame.MAXIMIZED_BOTH);
    }

    /**
     * Makes a component work like a title bar: drag it to move the window, double-click to
     * maximize / restore. Clicks on buttons inside it still go to the buttons.
     */
    public static void makeDraggable(JComponent bar) {
        MouseAdapter m = new MouseAdapter() {
            private int offsetX, offsetY;
            private boolean dragging;

            @Override public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                Window w = SwingUtilities.getWindowAncestor(bar);
                if (w == null) return;
                dragging = true;
                offsetX = e.getXOnScreen() - w.getX();
                offsetY = e.getYOnScreen() - w.getY();
                if (e.getClickCount() == 2 && w instanceof Frame && ((Frame) w).isResizable()) {
                    dragging = false;
                    toggleMaximized((Frame) w);
                }
            }

            @Override public void mouseReleased(MouseEvent e) { dragging = false; }

            @Override public void mouseDragged(MouseEvent e) {
                if (!dragging) return;
                Window w = SwingUtilities.getWindowAncestor(bar);
                if (w == null) return;
                if (isMaximized(w)) {
                    // un-maximize under the mouse, keeping the same spot of the bar under it
                    Frame f = (Frame) w;
                    double rel = offsetX / (double) Math.max(1, w.getWidth());
                    f.setExtendedState(Frame.NORMAL);
                    offsetX = (int) Math.round(rel * w.getWidth());
                }
                w.setLocation(e.getXOnScreen() - offsetX, e.getYOnScreen() - offsetY);
            }
        };
        bar.addMouseListener(m);
        bar.addMouseMotionListener(m);
    }

    /** Title of a frame or dialog. */
    static String title(Window w) {
        if (w instanceof Frame) return ((Frame) w).getTitle();
        if (w instanceof Dialog) return ((Dialog) w).getTitle();
        return "";
    }
}

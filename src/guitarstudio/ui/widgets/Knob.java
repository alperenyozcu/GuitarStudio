package guitarstudio.ui.widgets;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;

import javax.swing.JComponent;

import guitarstudio.model.Param;
import guitarstudio.ui.Theme;

/** Round knob bound to a parameter (pan, effect settings). Drag up/down, wheel, double-click resets. */
public class Knob extends JComponent {
    private final Param param;
    private final Runnable onChange;
    private Color pointer = Theme.AMBER_LIGHT;
    private int lastY;

    public Knob(Param param, int size, Runnable onChange) {
        this.param = param;
        this.onChange = onChange;
        setPreferredSize(new Dimension(size, size));
        setMinimumSize(getPreferredSize());
        setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
        setToolTipText(tr("Sürükle: değiştir  ·  Çift tık: ortala"));

        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { lastY = e.getY(); }

            @Override public void mouseDragged(MouseEvent e) {
                float step = e.isShiftDown() ? 0.001f : 0.005f;
                param.setNormalized(param.normalized() + (lastY - e.getY()) * step);
                lastY = e.getY();
                changed();
            }

            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    param.reset();
                    changed();
                }
            }

            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                param.setNormalized(param.normalized() - (float) e.getPreciseWheelRotation() * 0.02f);
                changed();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
    }

    /** Colour of the pointer line (the track's colour in the mixer). */
    public Knob pointer(Color c) {
        pointer = c;
        repaint();
        return this;
    }

    /** The parameter's position 0..1 (for knobs that paint themselves differently). */
    protected float normalized() { return param.normalized(); }

    private void changed() {
        repaint();
        if (onChange != null) onChange.run();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Theme.smooth(g);
        int s = Math.min(getWidth(), getHeight()) - 2;
        int x = (getWidth() - s) / 2, y = (getHeight() - s) / 2;
        g2.setColor(Theme.SURFACE_LOWEST);
        g2.fillOval(x, y, s, s);
        g2.setColor(Theme.OUTLINE);
        g2.drawOval(x, y, s, s);
        double angle = Math.toRadians(-135 + 270 * param.normalized());
        double cx = x + s / 2.0, cy = y + s / 2.0, r = s / 2.0;
        double sin = Math.sin(angle), cos = Math.cos(angle);
        g2.setColor(pointer);
        g2.setStroke(new BasicStroke(Math.max(2f, s / 20f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.drawLine((int) Math.round(cx + sin * r * 0.2), (int) Math.round(cy - cos * r * 0.2),
                (int) Math.round(cx + sin * r * 0.72), (int) Math.round(cy - cos * r * 0.72));
        g2.dispose();
    }
}

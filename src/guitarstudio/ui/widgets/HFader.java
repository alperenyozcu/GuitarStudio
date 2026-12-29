package guitarstudio.ui.widgets;

import static guitarstudio.i18n.Lang.tr;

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

/**
 * Horizontal volume slider of the small mixer on the record screen: a coloured fill and a
 * square thumb. Drag, mouse wheel, double-click resets to 0 dB.
 */
public class HFader extends JComponent {
    private final Param param;
    private final Runnable onChange;
    private Color fill;

    private static final int THUMB = 14;

    public HFader(Param param, Color fill, int width, Runnable onChange) {
        this.param = param;
        this.fill = fill;
        this.onChange = onChange;
        setPreferredSize(new Dimension(width, THUMB + 4));
        setMinimumSize(new Dimension(60, THUMB + 4));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(tr("Sürükle: seviye  ·  Teker: ince ayar  ·  Çift tık: 0 dB"));
        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { moveTo(e.getX()); }
            @Override public void mouseDragged(MouseEvent e) { moveTo(e.getX()); }
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    param.set(0);
                    changed();
                }
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                param.set(param.get() - (float) e.getPreciseWheelRotation() * (decibels() ? 0.5f : (param.max - param.min) / 200));
                changed();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
    }

    public void setFill(Color c) {
        fill = c;
        repaint();
    }

    private boolean decibels() { return param.unit.equals("dB"); }

    private int travel() { return Math.max(1, getWidth() - THUMB); }

    private void moveTo(int x) {
        param.setNormalized((x - THUMB / 2f) / travel());
        if (decibels() && Math.abs(param.get()) < 0.4f) param.set(0);
        changed();
    }

    private void changed() {
        repaint();
        if (onChange != null) onChange.run();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Theme.smooth(g);
        int cy = getHeight() / 2;
        int x = Math.round(param.normalized() * travel());
        g2.setColor(Theme.SURFACE_LOWEST);
        g2.fillRoundRect(0, cy - 4, getWidth(), 8, 8, 8);
        g2.setColor(fill);
        g2.fillRoundRect(0, cy - 4, x + THUMB / 2, 8, 8, 8);
        g2.setColor(Theme.LINE);
        g2.drawRoundRect(0, cy - 4, getWidth() - 1, 8, 8, 8);
        g2.setColor(Theme.TEXT);
        g2.fillRoundRect(x, cy - THUMB / 2, THUMB, THUMB, 4, 4);
        g2.setColor(Theme.LINE);
        g2.drawRoundRect(x, cy - THUMB / 2, THUMB - 1, THUMB - 1, 4, 4);
        g2.dispose();
    }
}

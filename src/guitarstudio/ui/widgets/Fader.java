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
 * Vertical volume fader bound to a dB parameter: a thin slot with a small cap.
 * Drag to move, mouse wheel for fine steps, double-click to reset to 0 dB.
 */
public class Fader extends JComponent {
    private final Param param;
    private final Runnable onChange;
    private int dragOffset;
    private Color capFill = Theme.CONTAINER_HIGHEST, capLine = Theme.OUTLINE, mark = Theme.TEXT;
    private int capW = 28;

    private static final int CAP_H = 16;

    public Fader(Param param, int width, int height, Runnable onChange) {
        this.param = param;
        this.onChange = onChange;
        setPreferredSize(new Dimension(width, height));
        setMinimumSize(new Dimension(width, 60));
        setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
        setToolTipText(tr("Sürükle: seviye  ·  Teker: ince ayar  ·  Çift tık: 0 dB"));

        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                int capY = capY();
                if (e.getY() >= capY && e.getY() <= capY + CAP_H) {
                    dragOffset = e.getY() - capY;
                } else {
                    dragOffset = CAP_H / 2;
                    moveTo(e.getY());
                }
            }

            @Override public void mouseDragged(MouseEvent e) { moveTo(e.getY()); }

            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    param.set(0);
                    changed();
                }
            }

            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                param.set(param.get() - (float) e.getPreciseWheelRotation() * 0.5f);
                changed();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
    }

    /** Colours of the cap: its fill, its outline and the line across it. */
    public Fader style(Color capFill, Color capLine, Color mark, int capWidth) {
        this.capFill = capFill;
        this.capLine = capLine;
        this.mark = mark;
        this.capW = capWidth;
        repaint();
        return this;
    }

    private int travel() { return Math.max(1, getHeight() - CAP_H); }

    private int capY() { return Math.round((1f - param.normalized()) * travel()); }

    private void moveTo(int y) {
        float t = 1f - (y - dragOffset) / (float) travel();
        param.setNormalized(t);
        // snap to 0 dB when close, it is the most used position
        if (Math.abs(param.get()) < 0.4f) param.set(0);
        changed();
    }

    private void changed() {
        repaint();
        if (onChange != null) onChange.run();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Theme.smooth(g);
        int w = getWidth(), cx = w / 2;
        // slot
        g2.setColor(Theme.SURFACE_LOWEST);
        g2.fillRoundRect(cx - 4, 0, 8, getHeight(), 8, 8);
        g2.setColor(Theme.LINE);
        g2.drawRoundRect(cx - 4, 0, 8, getHeight() - 1, 8, 8);

        // 0 dB tick
        float zero = (0 - param.min) / (param.max - param.min);
        int zy = Math.round((1f - zero) * travel()) + CAP_H / 2;
        g2.setColor(Theme.OUTLINE);
        g2.drawLine(cx - 10, zy, cx - 7, zy);
        g2.drawLine(cx + 7, zy, cx + 10, zy);

        // cap
        int y = capY();
        int cw = Math.min(w - 2, capW);
        g2.setColor(capFill);
        g2.fillRoundRect(cx - cw / 2, y, cw, CAP_H, 4, 4);
        g2.setColor(capLine);
        g2.drawRoundRect(cx - cw / 2, y, cw - 1, CAP_H - 1, 4, 4);
        g2.setColor(mark);
        int markW = cw * 4 / 7;
        g2.fillRect(cx - markW / 2, y + CAP_H / 2 - 1, markW, 2);
        g2.dispose();
    }
}

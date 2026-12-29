package guitarstudio.ui.widgets;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;

import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.plaf.UIResource;

import guitarstudio.ui.Theme;

/** The design's check box: a small dark square that fills with the accent colour and a tick. */
public class CheckIcon implements Icon, UIResource {
    private static final int SIZE = 16;
    private final Color accent;

    public CheckIcon(Color accent) { this.accent = accent; }

    @Override public int getIconWidth() { return SIZE; }
    @Override public int getIconHeight() { return SIZE; }

    @Override
    public void paintIcon(Component c, Graphics g0, int x, int y) {
        boolean on = c instanceof AbstractButton && ((AbstractButton) c).isSelected();
        boolean enabled = c == null || c.isEnabled();
        Graphics2D g = Theme.smooth(g0);
        if (on) {
            g.setColor(enabled ? accent : Theme.OUTLINE);
            g.fillRoundRect(x, y, SIZE, SIZE, 4, 4);
            g.setColor(Theme.SURFACE);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawPolyline(new int[]{x + 4, x + 7, x + 12}, new int[]{y + 8, y + 11, y + 5}, 3);
        } else {
            g.setColor(Theme.SURFACE_LOWEST);
            g.fillRoundRect(x, y, SIZE, SIZE, 4, 4);
            g.setColor(Theme.OUTLINE);
            g.drawRoundRect(x, y, SIZE - 1, SIZE - 1, 4, 4);
        }
        g.dispose();
    }
}

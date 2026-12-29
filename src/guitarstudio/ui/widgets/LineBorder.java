package guitarstudio.ui.widgets;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;

import javax.swing.border.AbstractBorder;
import javax.swing.plaf.UIResource;

import guitarstudio.ui.Theme;

/** 1 px rounded line, the border of inputs and cards in the design. */
public class LineBorder extends AbstractBorder implements UIResource {
    private final Color color;
    private final int radius;

    public LineBorder(Color color, int radius) {
        this.color = color;
        this.radius = radius;
    }

    @Override
    public void paintBorder(Component c, Graphics g0, int x, int y, int w, int h) {
        Graphics2D g = Theme.smooth(g0);
        g.setColor(color);
        if (radius == 0) g.drawRect(x, y, w - 1, h - 1);
        else g.drawRoundRect(x, y, w - 1, h - 1, radius * 2, radius * 2);
        g.dispose();
    }

    @Override public Insets getBorderInsets(Component c) { return new Insets(1, 1, 1, 1); }

    @Override
    public Insets getBorderInsets(Component c, Insets in) {
        in.set(1, 1, 1, 1);
        return in;
    }
}

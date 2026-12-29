package guitarstudio.ui.widgets;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;

import javax.swing.BorderFactory;
import javax.swing.JPanel;

import guitarstudio.ui.Theme;

/** A panel with a rounded, filled background and an optional 1 px outline (the cards in the design). */
public class RoundPanel extends JPanel {
    private Color fill;
    private Color line;
    private final int radius;

    public RoundPanel(LayoutManager layout, Color fill, Color line, int radius, int padding) {
        super(layout);
        this.fill = fill;
        this.line = line;
        this.radius = radius;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
    }

    public RoundPanel(LayoutManager layout, Color fill, int radius, int padding) {
        this(layout, fill, null, radius, padding);
    }

    /** The standard card: container colour, thin line, 6 px corners. */
    public static RoundPanel card(LayoutManager layout, int padding) {
        return new RoundPanel(layout, Theme.CONTAINER, Theme.LINE, 6, padding);
    }

    public void setFill(Color c) {
        fill = c;
        repaint();
    }

    public void setLine(Color c) {
        line = c;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Theme.smooth(g);
        if (fill != null && fill.getAlpha() > 0) {
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius * 2, radius * 2);
        }
        if (line != null) {
            g2.setColor(line);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius * 2, radius * 2);
        }
        g2.dispose();
        super.paintComponent(g);
    }
}

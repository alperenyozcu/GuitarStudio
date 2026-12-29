package guitarstudio.ui.widgets;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;

import guitarstudio.ui.Theme;

/**
 * Flat button of the design: a filled rounded box, optional 1 px outline and icon.
 * Not focusable on purpose: the space bar is play/stop for the whole window, and a focused
 * button would swallow it.
 */
public class FlatButton extends JButton {
    private Color fill, textColor, border;
    private int radius = 4;
    private int minHeight = 32;

    public FlatButton(String text, Color fill, Color textColor) {
        super(text);
        this.fill = fill;
        this.textColor = textColor;
        setFont(Theme.LABEL_LG);
        setFocusable(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /** Amber button for the main action of a screen ("Kanal ekle", "Dışa aktar"). */
    public static FlatButton primary(String text) {
        return new FlatButton(text, Theme.AMBER, Theme.ON_AMBER);
    }

    /** Teal button ("Bağlan", "+ Plugin ekle"). */
    public static FlatButton teal(String text) {
        return new FlatButton(text, Theme.TEAL, Theme.ON_TEAL);
    }

    /** Grey button with a thin outline, for everything else. */
    public static FlatButton secondary(String text) {
        FlatButton b = new FlatButton(text, Theme.CONTAINER_HIGH, Theme.TEXT);
        b.border = Theme.LINE;
        return b;
    }

    public FlatButton icon(char glyph, int size, Color color) {
        setIcon(new Glyph(glyph, size, color));
        return this;
    }

    public void setColors(Color fill, Color text) {
        this.fill = fill;
        this.textColor = text;
        repaint();
    }

    public FlatButton outline(Color c) {
        border = c;
        repaint();
        return this;
    }

    public FlatButton radius(int r) {
        radius = r;
        return this;
    }

    public FlatButton height(int h) {
        minHeight = h;
        return this;
    }

    @Override
    public Dimension getPreferredSize() {
        if (isPreferredSizeSet()) return super.getPreferredSize();
        FontMetrics fm = getFontMetrics(getFont());
        String text = getText();
        int textW = text == null || text.isEmpty() ? 0 : fm.stringWidth(text);
        Icon icon = getIcon();
        int iconW = icon == null ? 0 : icon.getIconWidth();
        int gap = icon != null && textW > 0 ? 6 : 0;
        Insets in = getInsets();
        int w = textW + iconW + gap + (textW > 0 ? in.left + in.right : 0);
        return new Dimension(Math.max(w, minHeight), Math.max(minHeight, fm.getHeight() + 8));
    }

    @Override public Dimension getMinimumSize() { return getPreferredSize(); }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Theme.smooth(g);
        Color f = fill;
        if (!isEnabled()) f = Theme.CONTAINER;
        else if (getModel().isPressed()) f = blend(f, Color.BLACK, 0.15f);
        else if (getModel().isRollover()) f = blend(f, Color.WHITE, 0.08f);
        if (f.getAlpha() > 0) {
            g2.setColor(f);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius * 2, radius * 2);
        }
        if (border != null) {
            g2.setColor(border);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius * 2, radius * 2);
        }

        Icon icon = getIcon();
        String text = getText();
        Font font = getFont();
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        int textW = text == null || text.isEmpty() ? 0 : fm.stringWidth(text);
        int iconW = icon == null ? 0 : icon.getIconWidth();
        int gap = icon != null && textW > 0 ? 6 : 0;
        int x = getHorizontalAlignment() == LEFT ? getInsets().left : (getWidth() - textW - iconW - gap) / 2;
        if (icon != null) {
            icon.paintIcon(this, g2, x, (getHeight() - icon.getIconHeight()) / 2);
            x += iconW + gap;
        }
        if (textW > 0) {
            g2.setColor(isEnabled() ? textColor : Theme.OUTLINE);
            g2.drawString(text, x, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        }
        g2.dispose();
    }

    static Color blend(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t), a.getAlpha());
    }
}

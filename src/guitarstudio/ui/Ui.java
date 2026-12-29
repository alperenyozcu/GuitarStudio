package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.Border;

import guitarstudio.ui.widgets.RoundPanel;

/** Small layout helpers shared by the screens, so each screen reads like the design. */
final class Ui {
    private Ui() {}

    static JLabel text(String s, Font f, Color c) {
        JLabel l = new JLabel(s);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    /** Muted small text that wraps at the given width. */
    static JLabel note(String s, int width) {
        return text(Theme.wrap(s, width), Theme.BODY_SM, Theme.TEXT_MUTED);
    }

    /** Vertical stack, children left-aligned. */
    static JPanel column() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        return p;
    }

    static JPanel flow(int gap) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, gap, 0));
        p.setOpaque(false);
        return p;
    }

    static JPanel border(int hgap, int vgap) {
        JPanel p = new JPanel(new BorderLayout(hgap, vgap));
        p.setOpaque(false);
        return p;
    }

    /** Left component on the left, right one on the right (a "label ... value" row). */
    static JPanel row(Component left, Component right) {
        JPanel p = border(8, 0);
        if (left != null) p.add(left, BorderLayout.WEST);
        if (right != null) p.add(right, BorderLayout.EAST);
        return p;
    }

    static Component gap(int h) { return Box.createVerticalStrut(h); }

    static Component hgap(int w) { return Box.createHorizontalStrut(w); }

    /**
     * Stretches a component to the column width. With a minimum height (inputs, buttons) the
     * height is fixed; otherwise the component keeps following its own preferred height, so
     * panels whose content changes later still get the room they need.
     */
    static <T extends JComponent> T full(T c, int minHeight) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (minHeight > 0) {
            int h = Math.max(minHeight, c.getPreferredSize().height);
            c.setPreferredSize(new Dimension(c.getPreferredSize().width, h));
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        } else {
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        }
        return c;
    }

    static <T extends JComponent> T full(T c) { return full(c, 0); }

    static <T extends JComponent> T left(T c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    /** A form field: small muted label above the input. */
    static JComponent field(String label, JComponent input) {
        JPanel p = column();
        p.add(left(text(label, Theme.LABEL_SM, Theme.TEXT_MUTED)));
        p.add(gap(4));
        p.add(full(input, 34));
        return full(p);
    }

    /** Thin line under the component (card headers). */
    static Border lineBelow(int padBottom) {
        return BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(0, 0, padBottom, 0));
    }

    /** Thin line above the component (sections inside a card). */
    static Border lineAbove(int padTop) {
        return BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(padTop, 0, 0, 0));
    }

    /** Small boxed text: keyboard keys, file names. */
    static JComponent chip(String s, Font f, Color fg) {
        RoundPanel p = new RoundPanel(new BorderLayout(), Theme.SURFACE_LOWEST, Theme.LINE, 2, 0);
        p.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        JLabel l = text(s, f, fg);
        p.add(l);
        return p;
    }

    /** Position of a track in the project, which decides its colour (amber, teal, sky, rose...). */
    static int index(guitarstudio.model.Project p, guitarstudio.model.Track t) {
        guitarstudio.model.Track[] ts = p.tracks();
        for (int i = 0; i < ts.length; i++) if (ts[i] == t) return i;
        return 0;
    }

    /** "Giriş 1 · BIAS FX 2": where the sound comes from and the first plugin. */
    static String trackSource(Studio studio, guitarstudio.model.Track t) {
        String src;
        if (t.input >= 0) {
            src = tr("Giriş {0}", t.input + 1);
        } else {
            guitarstudio.model.Clip[] cs = t.clips();
            src = cs.length == 0 ? tr("Giriş yok") : (cs[0].data.channelCount() > 1 ? "Stereo" : "Mono") + tr(" · Dosya");
        }
        for (guitarstudio.plugin.Plugin p : t.plugins()) {
            if (p != null) return src + " · " + p.name();
        }
        return src;
    }

    /**
     * Wraps content for a vertical-only scroll pane: the content always gets the pane's width
     * (long texts wrap or shrink instead of being cut off on the right).
     */
    static javax.swing.JScrollPane verticalScroll(JComponent content, Color background) {
        JPanel holder = new WidthTracking();
        holder.setBackground(background);
        holder.setOpaque(background != null);
        holder.add(content, BorderLayout.NORTH);
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(holder, javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(background != null);
        sp.getViewport().setOpaque(background != null);
        if (background != null) sp.getViewport().setBackground(background);
        sp.getVerticalScrollBar().setUnitIncrement(20);
        return sp;
    }

    /** Panel that stretches to the viewport width (see {@link #verticalScroll}). */
    static final class WidthTracking extends JPanel implements javax.swing.Scrollable {
        WidthTracking() { super(new BorderLayout()); }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 20; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return r.height - 20; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    /** Keeps a component at its preferred height inside a taller area (vertically centred). */
    static JComponent middle(JComponent c) {
        JPanel p = new JPanel(new java.awt.GridBagLayout());
        p.setOpaque(false);
        p.add(c);
        return p;
    }

    /** Coloured dot (track colour, connection state). */
    static final class Dot extends JComponent {
        private Color color;
        private final int size;

        Dot(Color color, int size) {
            this.color = color;
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMaximumSize(getPreferredSize());
        }

        void setColor(Color c) {
            if (!c.equals(color)) {
                color = c;
                repaint();
            }
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = Theme.smooth(g);
            g2.setColor(color);
            g2.fillOval((getWidth() - size) / 2, (getHeight() - size) / 2, size, size);
            g2.dispose();
        }
    }
}

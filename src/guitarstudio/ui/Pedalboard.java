package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.geom.CubicCurve2D;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * The board the pedals stand on (aluminium rails like a real pedalboard), with patch cables
 * between them: from each pedal's output jack to the next one's input, with right-angle
 * plugs, from the guitar input to the first pedal and from the last pedal to the output.
 *
 * Every child that has jacks implements {@link Node}; cables connect the nodes in the
 * order they were added.
 */
final class Pedalboard extends JPanel {

    /** Something with jacks: points in its own coordinates, null when it has no such jack. */
    interface Node {
        Point inJack();
        Point outJack();
    }

    /** Space between two pedals: room for two plugs and the cable's curve. */
    static final int GAP = 88;

    Pedalboard() {
        setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
        setOpaque(true);
        setBackground(new Color(0x0D1014));
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Theme.smooth(g0);
        int w = getWidth(), h = getHeight();
        g.setColor(getBackground());
        g.fillRect(0, 0, w, h);
        // rails: brushed aluminium bars with dark slots between them
        int rail = 46, slot = 14;
        for (int y = 10; y < h; y += rail + slot) {
            g.setPaint(new GradientPaint(0, y, new Color(0x2B3038), 0, y + rail, new Color(0x191C21)));
            g.fillRect(0, y, w, rail);
            g.setColor(new Color(255, 255, 255, 18));
            g.drawLine(0, y, w, y);
            g.setColor(new Color(0, 0, 0, 120));
            g.drawLine(0, y + rail - 1, w, y + rail - 1);
        }
        g.dispose();
    }

    @Override
    protected void paintChildren(Graphics g0) {
        super.paintChildren(g0);
        Graphics2D g = Theme.smooth(g0);
        Node previous = null;
        Component previousComp = null;
        for (Component c : getComponents()) {
            Node n = node(c);
            if (n == null) continue;
            Component nc = nodeComponent(c);
            if (previous != null && previous.outJack() != null && n.inJack() != null) {
                Point a = SwingUtilities.convertPoint(previousComp, previous.outJack(), this);
                Point b = SwingUtilities.convertPoint(nc, n.inJack(), this);
                paintCable(g, a, b);
            }
            if (n.outJack() != null) {
                previous = n;
                previousComp = nc;
            }
        }
        g.dispose();
    }

    /** The node inside c (pedals are wrapped in centring panels). */
    private static Node node(Component c) {
        Component n = nodeComponent(c);
        return n instanceof Node ? (Node) n : null;
    }

    private static Component nodeComponent(Component c) {
        if (c instanceof Node) return c;
        if (c instanceof JPanel && ((JPanel) c).getComponentCount() > 0) {
            for (Component k : ((JPanel) c).getComponents()) if (k instanceof Node) return k;
        }
        return c;
    }

    // ---- cable with two right-angle plugs ----

    private static final int SLEEVE = 9, PLUG_W = 18, PLUG_H = 24;

    private static void paintCable(Graphics2D g, Point out, Point in) {
        // plug bodies: out of the jack sideways, the cable leaves them downwards
        int ax = out.x + SLEEVE, bx = in.x - SLEEVE - PLUG_W;
        float ex1 = ax + PLUG_W / 2f, ey1 = out.y + PLUG_H / 2f - 2;
        float ex2 = bx + PLUG_W / 2f, ey2 = in.y + PLUG_H / 2f - 2;
        float sag = Math.min(110, 40 + Math.abs(ex2 - ex1) * 0.25f);
        CubicCurve2D cable = new CubicCurve2D.Float(ex1, ey1, ex1, ey1 + sag, ex2, ey2 + sag, ex2, ey2);
        // shadow, cable, shine
        g.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0, 0, 0, 90));
        g.translate(2, 4);
        g.draw(cable);
        g.translate(-2, -4);
        g.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0x141416));
        g.draw(cable);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 255, 255, 45));
        g.translate(-1.6, -1.2);
        g.draw(cable);
        g.translate(1.6, 1.2);
        paintPlug(g, out.x, out.y, true);
        paintPlug(g, in.x, in.y, false);
    }

    /** A right-angle 1/4" plug in a jack at (x, y): chrome sleeve, black body, gold ring. */
    private static void paintPlug(Graphics2D g, int x, int y, boolean toRight) {
        int sx = toRight ? x : x - SLEEVE;
        g.setPaint(new GradientPaint(0, y - 5, new Color(0xF4F4F5), 0, y + 5, new Color(0x71717A)));
        g.fillRect(sx, y - 5, SLEEVE, 10);
        int bx = toRight ? x + SLEEVE : x - SLEEVE - PLUG_W;
        int by = y - PLUG_H / 2;
        g.setColor(new Color(0, 0, 0, 90));
        g.fillRoundRect(bx + 1, by + 3, PLUG_W, PLUG_H, 7, 7);
        g.setPaint(new GradientPaint(bx, 0, new Color(0x3A3A3F), bx + PLUG_W, 0, new Color(0x0E0E10)));
        g.fillRoundRect(bx, by, PLUG_W, PLUG_H, 7, 7);
        g.setColor(new Color(0xC8A24A)); // gold band where the sleeve meets the body
        int ringX = toRight ? bx : bx + PLUG_W - 3;
        g.fillRect(ringX, by + 4, 3, PLUG_H - 8);
        g.setColor(new Color(255, 255, 255, 40));
        g.drawRoundRect(bx, by, PLUG_W - 1, PLUG_H - 1, 7, 7);
    }

    /** "GİRİŞ" (the guitar cable comes in) and "ÇIKIŞ" (to the amp / mixer): small boxes with one jack. */
    static final class End extends JComponent implements Node {
        private final boolean input;

        End(boolean input) {
            this.input = input;
            Dimension d = new Dimension(96, PedalView.HEIGHT);
            setPreferredSize(d);
            setMaximumSize(d);
            setMinimumSize(d);
            setToolTipText(input ? tr("Gitarın sesi buradan girer (ses kartı girişi)") : tr("Buradan kanalın sesine (miksere) gider"));
        }

        @Override public Point inJack() { return input ? null : new Point(10, PedalView.JACK_Y); }
        @Override public Point outJack() { return input ? new Point(getWidth() - 10, PedalView.JACK_Y) : null; }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), y = PedalView.JACK_Y - 46, h = 92;
            int x = input ? 0 : 10, bw = w - 10;
            g.setColor(new Color(0, 0, 0, 80));
            g.fillRoundRect(x + 2, y + 4, bw, h, 12, 12);
            g.setPaint(new GradientPaint(0, y, new Color(0x2A2E35), 0, y + h, new Color(0x16191E)));
            g.fillRoundRect(x, y, bw, h, 12, 12);
            g.setColor(Theme.OUTLINE);
            g.drawRoundRect(x, y, bw - 1, h - 1, 12, 12);
            // jack nut
            int jx = input ? w - 10 : 10;
            g.setPaint(new GradientPaint(0, PedalView.JACK_Y - 11, new Color(0xE5E7EB), 0, PedalView.JACK_Y + 11, new Color(0x6B7280)));
            g.fillRoundRect(input ? jx - 6 : jx - 3, PedalView.JACK_Y - 11, 9, 22, 3, 3);
            // texts
            g.setFont(Theme.monoBold(13));
            g.setColor(Theme.TEXT);
            String t = input ? tr("GİRİŞ") : tr("ÇIKIŞ");
            int tx = x + (bw - g.getFontMetrics().stringWidth(t)) / 2;
            g.drawString(t, tx, y + 36);
            g.setFont(Theme.LABEL_SM);
            g.setColor(Theme.TEXT_MUTED);
            String sub = input ? tr("gitar") : tr("mikser");
            g.drawString(sub, x + (bw - g.getFontMetrics().stringWidth(sub)) / 2, y + 56);
            new guitarstudio.ui.widgets.Glyph(guitarstudio.ui.widgets.Glyph.RIGHT, 16, Theme.AMBER)
                    .paintIcon(this, g, x + bw / 2 - 8, y + 64);
            g.dispose();
        }
    }
}

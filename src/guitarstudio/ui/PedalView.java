package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.TexturePaint;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

import guitarstudio.model.Param;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.builtin.Looper;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.Knob;

/**
 * One stompbox on the Efektler screen, drawn like a real pedal: a powder-coated die-cast
 * box (like the common 125B enclosure: knobs on top, the name, the LED, the metal
 * footswitch at the bottom), the 9V DC socket on the top edge and the input / output jacks
 * on the sides, where the Pedalboard plugs its cables in.
 *
 * The signal runs left to right on the screen, so the input is on the left side (on a real
 * pedal it usually is on the right).
 */
final class PedalView extends JPanel implements Pedalboard.Node {

    /** What the buttons of a pedal do (the Efektler screen does it). */
    interface Actions {
        void move(int index, int dir);
        void remove(int index);
        void changed();
        /** Looper: put its loop on a new track ("Kanala aktar"). */
        default void loopToTrack(Looper looper) {}
    }

    static final int HEIGHT = 400;
    static final int SIDE = 12;     // room left and right of the box for the jack nuts
    static final int TOOLS_H = 26;  // room above the box for the move / remove buttons
    static final int BOTTOM = 12;   // room below the box for its shadow
    static final int JACK_Y = TOOLS_H + 70;

    private final BuiltInPlugin pedal;
    private final Color paint, ink;
    private final Runnable changed;
    private final Actions actions;
    /** Repaints the looper's screen while it is on the board. */
    private final javax.swing.Timer looperTimer;

    PedalView(BuiltInPlugin pedal, int index, int count, Actions actions) {
        this(pedal, index, count, actions, true);
    }

    /** tools false: no move / remove buttons above the box (the preview in "Pedal ekle"). */
    PedalView(BuiltInPlugin pedal, int index, int count, Actions actions, boolean tools) {
        super(new BorderLayout());
        this.pedal = pedal;
        this.changed = actions::changed;
        this.actions = actions;
        BuiltIns.Pedal info = BuiltIns.pedal(pedal.id());
        paint = new Color(info == null ? 0x475569 : info.color());
        ink = luminance(paint) > 0.62 ? new Color(0x1A1A1A) : new Color(0xF8F5EE);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, SIDE, BOTTOM, SIDE));
        setToolTipText(info == null ? null : pedal.name() + ": " + info.description());

        // above the box: move left / right, remove
        JPanel toolRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 3));
        toolRow.setOpaque(false);
        toolRow.setPreferredSize(new Dimension(10, TOOLS_H));
        if (tools) {
            toolRow.add(tool(Glyph.LEFT, tr("Sola taşı (önce çalar)"), index > 0, () -> actions.move(index, -1)));
            toolRow.add(tool(Glyph.RIGHT, tr("Sağa taşı (sonra çalar)"), index < count - 1, () -> actions.move(index, 1)));
            toolRow.add(tool(Glyph.CLOSE, tr("Pedalı çıkar"), true, () -> actions.remove(index)));
        }
        add(toolRow, BorderLayout.NORTH);

        // the box: knobs, name plate with LED, footswitch
        JPanel box = new JPanel(new BorderLayout(0, 4));
        box.setOpaque(false);
        box.setBorder(BorderFactory.createEmptyBorder(16, 10, 14, 10));
        List<Param> params = pedal.params();
        int cols = params.size() <= 4 ? 2 : params.size() <= 6 ? 3 : 4;
        JPanel knobs = new JPanel(new GridLayout(0, cols, 2, 4));
        knobs.setOpaque(false);
        for (Param p : params) knobs.add(knobCell(p));
        box.add(knobs, BorderLayout.NORTH);
        if (pedal instanceof Looper looper) {
            JPanel middle = new JPanel(new BorderLayout(0, 2));
            middle.setOpaque(false);
            middle.add(new LooperScreen(looper), BorderLayout.NORTH);
            middle.add(looperButtons(looper), BorderLayout.CENTER);
            middle.add(new NamePlate(), BorderLayout.SOUTH);
            box.add(middle, BorderLayout.CENTER);
            looperTimer = new javax.swing.Timer(40, e -> repaint());
        } else {
            box.add(new NamePlate(), BorderLayout.CENTER);
            looperTimer = null;
        }
        box.add(new Footswitch(), BorderLayout.SOUTH);
        add(box, BorderLayout.CENTER);

        Dimension d = new Dimension(cols * 78 + 24 + 2 * SIDE, HEIGHT);
        setPreferredSize(d);
        setMaximumSize(d);
        setMinimumSize(d);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (looperTimer != null) looperTimer.start();
    }

    @Override
    public void removeNotify() {
        if (looperTimer != null) looperTimer.stop();
        super.removeNotify();
    }

    @Override public Point inJack() { return new Point(SIDE - 7, JACK_Y); }
    @Override public Point outJack() { return new Point(getWidth() - SIDE + 7, JACK_Y); }

    /** The box, inside the margins. */
    private Rectangle body() {
        return new Rectangle(SIDE, TOOLS_H, getWidth() - 2 * SIDE, getHeight() - TOOLS_H - BOTTOM);
    }

    private JComponent knobCell(Param p) {
        JLabel value = Ui.text(p.text(), Theme.MONO_SM, Theme.alpha(ink, 0.7f));
        value.setHorizontalAlignment(JLabel.CENTER);
        PedalKnob k = new PedalKnob(p, () -> {
            value.setText(p.text());
            changed.run();
        });
        k.setToolTipText(p.label + ": " + p.text() + tr(" · sürükle / teker · çift tık: varsayılan"));
        JLabel label = Ui.text(upper(p.label), Theme.monoBold(10), ink);
        label.setHorizontalAlignment(JLabel.CENTER);
        JPanel knobRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        knobRow.setOpaque(false);
        knobRow.add(k);
        JPanel cell = new JPanel(new BorderLayout(0, 0));
        cell.setOpaque(false);
        cell.add(label, BorderLayout.NORTH);
        cell.add(knobRow, BorderLayout.CENTER);
        cell.add(value, BorderLayout.SOUTH);
        return cell;
    }

    private static JComponent tool(char glyph, String tip, boolean enabled, Runnable action) {
        if (!enabled) return (JComponent) Box.createRigidArea(new Dimension(20, 20)); // keeps the place, shows nothing
        FlatButton b = new FlatButton("", new Color(0, 0, 0, 0), Theme.TEXT_MUTED).icon(glyph, 15, Theme.TEXT_MUTED).height(20);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setPreferredSize(new Dimension(20, 20));
        b.setFocusable(false);
        b.setToolTipText(tip);
        b.addActionListener(e -> action.run());
        return b;
    }

    // =====================================================================
    // painting the box
    // =====================================================================

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Theme.smooth(g0);
        Rectangle b = body();
        int arc = 18;

        // shadow on the board
        for (int i = 0; i < 6; i++) {
            g.setColor(new Color(0, 0, 0, 22));
            g.fillRoundRect(b.x - 2 + i, b.y + 4 + i, b.width + 4 - 2 * i, b.height + 4 - i, arc + 6, arc + 6);
        }

        // jack nuts on the sides and the DC socket on top, behind the box edge
        paintJackNut(g, b.x - 7, JACK_Y, true);
        paintJackNut(g, b.x + b.width + 7, JACK_Y, false);
        paintDcSocket(g, b.x + b.width / 2, b.y);

        // powder-coated body: the colour, lighter at the top left, darker at the bottom
        g.setPaint(new GradientPaint(b.x, b.y, mix(paint, Color.WHITE, 0.16f), b.x + b.width * 0.4f, b.y + b.height, mix(paint, Color.BLACK, 0.38f)));
        g.fillRoundRect(b.x, b.y, b.width, b.height, arc, arc);
        g.setPaint(texture());
        g.fillRoundRect(b.x, b.y, b.width, b.height, arc, arc);
        // rounded cast edges: light along the top, dark along the bottom
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(255, 255, 255, 70));
        g.drawRoundRect(b.x + 1, b.y + 1, b.width - 3, b.height - 3, arc - 2, arc - 2);
        g.setPaint(new GradientPaint(0, b.y + b.height * 0.6f, new Color(0, 0, 0, 0), 0, b.y + b.height, new Color(0, 0, 0, 110)));
        g.drawRoundRect(b.x + 1, b.y + 1, b.width - 3, b.height - 3, arc - 2, arc - 2);
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0, 0, 0, 150));
        g.drawRoundRect(b.x, b.y, b.width - 1, b.height - 1, arc, arc);
        // a soft shine across the top
        g.setPaint(new GradientPaint(0, b.y, new Color(255, 255, 255, 38), 0, b.y + 60, new Color(255, 255, 255, 0)));
        g.fillRoundRect(b.x + 3, b.y + 3, b.width - 6, 60, arc - 4, arc - 4);

        // IN / OUT printed next to the jacks
        g.setFont(Theme.monoBold(9));
        g.setColor(Theme.alpha(ink, 0.75f));
        // printed in the top corners, above the jack on that side
        g.drawString("IN", b.x + 9, b.y + 14);
        FontMetrics fm = g.getFontMetrics();
        g.drawString("OUT", b.x + b.width - 9 - fm.stringWidth("OUT"), b.y + 14);
        g.dispose();
    }

    @Override
    protected void paintChildren(Graphics g) {
        super.paintChildren(g);
        if (pedal.bypassed) { // switched off: a little darker (the LED is off too)
            Graphics2D g2 = Theme.smooth(g);
            Rectangle b = body();
            g2.setColor(new Color(8, 10, 14, 85));
            g2.fillRoundRect(b.x, b.y, b.width, b.height, 18, 18);
            g2.dispose();
        }
    }

    /** The hex nut of a 1/4" jack, sticking out of the side of the box. */
    private static void paintJackNut(Graphics2D g, int x, int y, boolean left) {
        int w = 9, h = 22;
        int x0 = left ? x : x - w;
        g.setPaint(new GradientPaint(0, y - h / 2f, new Color(0xE5E7EB), 0, y + h / 2f, new Color(0x6B7280)));
        g.fillRoundRect(x0, y - h / 2, w, h, 3, 3);
        g.setColor(new Color(0x374151));
        g.drawRoundRect(x0, y - h / 2, w, h, 3, 3);
        g.setColor(new Color(255, 255, 255, 120));
        g.drawLine(x0 + 1, y - 4, x0 + w - 1, y - 4);
        g.drawLine(x0 + 1, y + 4, x0 + w - 1, y + 4);
    }

    /** The black 9V DC socket on the top edge. */
    private void paintDcSocket(Graphics2D g, int cx, int top) {
        g.setColor(new Color(0x111111));
        g.fillRoundRect(cx - 11, top - 7, 22, 12, 4, 4);
        g.setColor(new Color(0x3F3F46));
        g.drawRoundRect(cx - 11, top - 7, 22, 12, 4, 4);
        g.setColor(new Color(0x52525B));
        g.fillOval(cx - 3, top - 4, 6, 6);
    }

    // ---- the name plate with the LED ----

    private final class NamePlate extends JComponent {
        NamePlate() {
            setPreferredSize(new Dimension(10, 66));
            setMinimumSize(getPreferredSize());
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            boolean on = !pedal.bypassed;
            Color led = new Color(0xFF3030);
            if (pedal instanceof Looper looper) { // red: recording, green: playing, amber: overdub
                Color c = looperColor(looper.state());
                on = c != null;
                if (c != null) led = c;
            }
            // LED in a chrome bezel, top middle
            int cx = w / 2, ly = 12;
            if (on) {
                g.setPaint(new RadialGradientPaint(cx, ly, 16, new float[]{0f, 1f}, new Color[]{Theme.alpha(led, 0.6f), Theme.alpha(led, 0f)}));
                g.fillOval(cx - 16, ly - 16, 32, 32);
            }
            g.setPaint(new GradientPaint(0, ly - 7, new Color(0xF4F4F5), 0, ly + 7, new Color(0x71717A)));
            g.fillOval(cx - 7, ly - 7, 14, 14);
            g.setPaint(new RadialGradientPaint(cx - 1.5f, ly - 1.5f, 5, new float[]{0f, 0.5f, 1f},
                    on ? new Color[]{mix(led, Color.WHITE, 0.85f), led, mix(led, Color.BLACK, 0.4f)}
                       : new Color[]{new Color(0x7F3A3A), new Color(0x4A1414), new Color(0x2A0A0A)}));
            g.fillOval(cx - 5, ly - 5, 10, 10);

            // the name, as big as fits, and the maker underneath
            String name = upper(pedal.name());
            int size = pedal instanceof Looper ? 19 : 24; // the looper's screen leaves less room
            Font f;
            do {
                f = Theme.headline(size--);
                g.setFont(f);
            } while (g.getFontMetrics().stringWidth(name) > w - 8 && size > 10);
            FontMetrics fm = g.getFontMetrics();
            int ty = ly + 18 + fm.getAscent();
            g.setColor(new Color(0, 0, 0, 90));              // printed ink with a slight shadow
            g.drawString(name, (w - fm.stringWidth(name)) / 2, ty + 1);
            g.setColor(ink);
            g.drawString(name, (w - fm.stringWidth(name)) / 2, ty);
            g.setFont(Theme.monoBold(9));
            String brand = "GUITARSTUDIO";
            g.setColor(Theme.alpha(ink, 0.55f));
            g.drawString(brand, (w - g.getFontMetrics().stringWidth(brand)) / 2, ty + 15);
            g.dispose();
        }
    }

    // ---- the footswitch ----

    /** The chrome 3PDT footswitch with its hex nut. Click (step) to switch the pedal on / off. */
    private final class Footswitch extends JComponent {
        private boolean down;

        Footswitch() {
            setPreferredSize(new Dimension(80, 64));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            boolean looper = pedal instanceof Looper;
            setToolTipText(looper
                    ? tr("Ayak düğmesi: kayıt › çal › üstüne kayıt · çift bas: durdur (klavye: {0})", Shortcuts.text(Shortcuts.get("looper")))
                    : tr("Ayak düğmesi: pedalı aç / kapat"));
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    down = true;
                    if (pedal instanceof Looper l) {
                        if (e.getClickCount() >= 2) l.stop(); else l.tap(); // like one-switch loopers
                    } else {
                        pedal.bypassed = !pedal.bypassed;
                        changed.run();
                    }
                    PedalView.this.repaint();
                }
                @Override public void mouseReleased(MouseEvent e) {
                    down = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int cx = getWidth() / 2, cy = getHeight() / 2 + 2;
            // hex nut
            Path2D hex = new Path2D.Double();
            double r = 24;
            for (int i = 0; i < 6; i++) {
                double a = Math.toRadians(60 * i + 30);
                if (i == 0) hex.moveTo(cx + r * Math.cos(a), cy + r * Math.sin(a));
                else hex.lineTo(cx + r * Math.cos(a), cy + r * Math.sin(a));
            }
            hex.closePath();
            g.setColor(new Color(0, 0, 0, 80));
            g.translate(0, 3);
            g.fill(hex);
            g.translate(0, -3);
            g.setPaint(new GradientPaint(cx - 20, cy - 20, new Color(0xF4F4F5), cx + 20, cy + 20, new Color(0x52525B)));
            g.fill(hex);
            g.setColor(new Color(0x27272A));
            g.draw(hex);
            // washer ring
            g.setPaint(new GradientPaint(0, cy - 17, new Color(0x6B7280), 0, cy + 17, new Color(0xE5E7EB)));
            g.fillOval(cx - 17, cy - 17, 34, 34);
            // the button you step on: domed chrome, lower while pressed
            int d = down ? 1 : 0, s = 24;
            g.setPaint(new RadialGradientPaint(cx - 4, cy - 5 + d, s * 0.8f, new float[]{0f, 0.45f, 1f},
                    new Color[]{Color.WHITE, new Color(0xC4C4C8), new Color(0x4B4B52)}));
            g.fillOval(cx - s / 2, cy - s / 2 + d, s, s);
            g.setColor(new Color(0x27272A));
            g.drawOval(cx - s / 2, cy - s / 2 + d, s, s);
            g.setColor(new Color(255, 255, 255, 140));
            g.drawArc(cx - s / 2 + 3, cy - s / 2 + 3 + d, s - 6, s - 6, 70, 80);
            g.dispose();
        }
    }

    // =====================================================================
    // the knob: black knurled cap with a white line, scale dots printed around it
    // =====================================================================

    private final class PedalKnob extends Knob {
        PedalKnob(Param p, Runnable onChange) {
            super(p, 56, onChange);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int s = Math.min(getWidth(), getHeight());
            double cx = getWidth() / 2.0, cy = getHeight() / 2.0;
            // scale: 11 dots from 7 o'clock to 5 o'clock
            g.setColor(Theme.alpha(ink, 0.8f));
            for (int i = 0; i <= 10; i++) {
                double a = Math.toRadians(-135 + 27 * i);
                double rr = s / 2.0 - 2.5;
                double dot = i == 0 || i == 10 ? 3.2 : 2.2;
                g.fill(new java.awt.geom.Ellipse2D.Double(cx + Math.sin(a) * rr - dot / 2, cy - Math.cos(a) * rr - dot / 2, dot, dot));
            }
            double skirt = s * 0.36, cap = s * 0.27;
            // shadow
            g.setColor(new Color(0, 0, 0, 90));
            g.fill(new java.awt.geom.Ellipse2D.Double(cx - skirt, cy - skirt + 3, skirt * 2, skirt * 2));
            // knurled skirt
            g.setPaint(new GradientPaint((float) cx, (float) (cy - skirt), new Color(0x3F3F46), (float) cx, (float) (cy + skirt), new Color(0x0A0A0A)));
            g.fill(new java.awt.geom.Ellipse2D.Double(cx - skirt, cy - skirt, skirt * 2, skirt * 2));
            g.setColor(new Color(255, 255, 255, 30));
            g.setStroke(new BasicStroke(1f));
            for (int i = 0; i < 36; i++) {
                double a = Math.toRadians(i * 10);
                g.draw(new java.awt.geom.Line2D.Double(cx + Math.cos(a) * cap, cy + Math.sin(a) * cap, cx + Math.cos(a) * (skirt - 1), cy + Math.sin(a) * (skirt - 1)));
            }
            // domed top with a highlight
            g.setPaint(new RadialGradientPaint((float) (cx - cap * 0.35), (float) (cy - cap * 0.4), (float) (cap * 1.3), new float[]{0f, 0.6f, 1f},
                    new Color[]{new Color(0x6B6B72), new Color(0x1C1C1F), new Color(0x050505)}));
            g.fill(new java.awt.geom.Ellipse2D.Double(cx - cap, cy - cap, cap * 2, cap * 2));
            g.setColor(new Color(0, 0, 0, 160));
            g.draw(new java.awt.geom.Ellipse2D.Double(cx - skirt, cy - skirt, skirt * 2, skirt * 2));
            // the white line
            double angle = Math.toRadians(-135 + 270 * normalized());
            double sin = Math.sin(angle), cos = Math.cos(angle);
            g.setColor(new Color(0xF5F5F4));
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new java.awt.geom.Line2D.Double(cx + sin * cap * 0.25, cy - cos * cap * 0.25, cx + sin * (skirt - 2), cy - cos * (skirt - 2)));
            g.dispose();
        }
    }

    // =====================================================================
    // the looper: a small screen and buttons between the knobs and the name
    // =====================================================================

    static Color looperColor(Looper.State s) {
        switch (s) {
            case RECORDING: return new Color(0xFF3B30);
            case PLAYING: return new Color(0x22C55E);
            case OVERDUB: return new Color(0xF59E0B);
            default: return null;
        }
    }

    /** Green-on-black display: what the looper does, the loop time and a progress bar. */
    private static final class LooperScreen extends JComponent {
        private final Looper looper;

        LooperScreen(Looper looper) {
            this.looper = looper;
            setPreferredSize(new Dimension(10, 44));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(0x0A0D0A));
            g.fillRoundRect(0, 0, w, h, 8, 8);
            g.setColor(new Color(0, 0, 0, 160));
            g.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
            g.setColor(new Color(255, 255, 255, 40));
            g.drawLine(4, h - 1, w - 5, h - 1);
            Looper.State s = looper.state();
            Color c = looperColor(s);
            if (c == null) c = new Color(0x9CA3AF);
            g.setFont(Theme.monoBold(12));
            g.setColor(c);
            g.drawString(Looper.label(s), 8, 14);
            String t = s == Looper.State.EMPTY ? "--,-" : String.format(java.util.Locale.ROOT, "%.1f", looper.seconds()).replace('.', guitarstudio.i18n.Lang.decimalMark());
            g.setFont(Theme.monoBold(20));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(0xD1FAE5));
            g.drawString(t, 8, 32);
            g.setFont(Theme.MONO_SM);
            g.setColor(new Color(0x6B7280));
            g.drawString(tr("sn"), 12 + fm.stringWidth(t), 32);
            // progress through the loop (while recording: how full the memory is)
            double p = s == Looper.State.RECORDING ? looper.seconds() / Looper.MAX_SECONDS : looper.progress();
            g.setColor(new Color(0x1F2937));
            g.fillRoundRect(8, h - 9, w - 16, 4, 4, 4);
            g.setColor(c);
            g.fillRoundRect(8, h - 9, (int) Math.round((w - 16) * Math.max(0, Math.min(1, p))), 4, 4, 4);
            g.dispose();
        }
    }

    private JComponent looperButtons(Looper looper) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        row.setOpaque(false);
        row.add(looperButton(Glyph.STOP, tr("Durdur (döngü kalır) · {0}", Shortcuts.text(Shortcuts.get("looperStop"))), looper::stop));
        row.add(looperButton(Glyph.UNDO, tr("Son katmanı geri al (tekrar basınca geri gelir)"), looper::undo));
        row.add(looperButton(Glyph.DELETE, tr("Döngüyü sil"), looper::clear));
        row.add(looperButton(Glyph.DOWNLOAD, tr("Kanala aktar: döngüyü kendi kanalına koy (ayrı düzenlemek ve dışa aktarmak için)"), () -> actions.loopToTrack(looper)));
        return row;
    }

    private JComponent looperButton(char glyph, String tip, Runnable action) {
        FlatButton b = new FlatButton("", new Color(0x18181B), Theme.TEXT).icon(glyph, 14, new Color(0xE4E4E7)).height(22);
        b.setPreferredSize(new Dimension(32, 22));
        b.setFocusable(false);
        b.setToolTipText(tip);
        b.addActionListener(e -> {
            action.run();
            repaint();
        });
        return b;
    }

    // ---- helpers ----

    private static TexturePaint texture;

    /** Fine speckles of powder coat, laid over the colour. */
    private static TexturePaint texture() {
        if (texture == null) {
            BufferedImage img = new BufferedImage(96, 96, BufferedImage.TYPE_INT_ARGB);
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < 1400; i++) {
                int a = 10 + r.nextInt(22);
                img.setRGB(r.nextInt(96), r.nextInt(96), r.nextBoolean() ? (a << 24) | 0xFFFFFF : (a << 24));
            }
            texture = new TexturePaint(img, new Rectangle(0, 0, 96, 96));
        }
        return texture;
    }

    static Color mix(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    /** English pedal words that keep a plain I in capitals (OVERDRIVE, not OVERDRİVE). */
    private static final java.util.Set<String> ENGLISH = java.util.Set.of("drive", "gain", "sustain", "overdrive", "distortion",
            "pitch", "shifter", "vibe", "vibrato", "lo-fi", "ring", "mix");

    /** Capital letters the way they are printed on a pedal: Turkish words in Turkish (AMFİ), English ones in English. */
    static String upper(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ", -1)) {
            if (b.length() > 0) b.append(' ');
            boolean english = guitarstudio.i18n.Lang.english() || ENGLISH.contains(w.toLowerCase(java.util.Locale.ROOT));
            b.append(w.toUpperCase(english ? java.util.Locale.ROOT : java.util.Locale.forLanguageTag("tr")));
        }
        return b.toString();
    }

    static double luminance(Color c) {
        return (0.2126 * c.getRed() + 0.7152 * c.getGreen() + 0.0722 * c.getBlue()) / 255.0;
    }
}

package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;

import guitarstudio.model.Track;
import guitarstudio.plugin.builtin.ToneRack;
import guitarstudio.tone.ToneLibrary;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;

/**
 * Tone switcher, like the display of a multi-effects processor:
 * [<]  01 Temiz   |  02 BLUES CRUNCH  |   03 Rock crunch  [>]
 * The middle is the tone playing on the tone track (see Studio.toneTrack), the sides are
 * the previous and next item: the tones of "Pedalım" (Ayarlar > Ton geçişleri), then the VST plugins
 * of the track (each counts as one tone; only one plays, never "tone + plugin"). The arrows (and the next/previous
 * tone keys) step through that list; a click on the display opens the Efektler screen.
 */
final class ToneSwitcher extends JPanel {

    private final Studio studio;
    private final boolean big;

    ToneSwitcher(Studio studio, boolean big) {
        this(studio, big, null);
    }

    /**
     * under: an optional component shown right below the display, exactly as wide as it
     * (the "Temizle" button on the Kayıt screen). The display shrinks with the window.
     */
    ToneSwitcher(Studio studio, boolean big, JComponent under) {
        super(new GridBagLayout());
        this.studio = studio;
        this.big = big;
        setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.fill = GridBagConstraints.NONE;
        add(arrow(Glyph.LEFT, -1), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 6, 0, 6);
        add(new Display(), c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(0, 0, 0, 0);
        add(arrow(Glyph.RIGHT, 1), c);
        if (under != null) {
            c.gridx = 1;
            c.gridy = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(4, 6, 0, 6);
            add(under, c);
        }
    }

    private JComponent arrow(char glyph, int dir) {
        int h = big ? 52 : 30;
        FlatButton b = FlatButton.secondary("").icon(glyph, big ? 26 : 18, Theme.AMBER_LIGHT).height(h);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setPreferredSize(new Dimension(h, h));
        b.setFocusable(false);
        Runnable tip = () -> b.setToolTipText((dir > 0 ? tr("Sonraki ton") : tr("Önceki ton"))
                + " (" + Shortcuts.text(Shortcuts.get(dir > 0 ? "nextTone" : "prevTone")) + ")");
        tip.run();
        Shortcuts.onChange(tip);
        b.addActionListener(e -> studio.stepTone(dir));
        return b;
    }

    private final class Display extends JComponent {
        Display() {
            setPreferredSize(new Dimension(big ? 560 : 380, big ? 52 : 30));
            setMinimumSize(new Dimension(big ? 220 : 150, big ? 52 : 30));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(tr("Çalan ton. Tıkla: Efektler ekranında düzenle"));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { studio.showScreen("effects"); }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(Theme.SURFACE_LOWEST);
            g.fillRoundRect(0, 0, w - 1, h - 1, 8, 8);
            g.setColor(Theme.alpha(Theme.AMBER, 0.45f));
            g.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);

            ToneLibrary lib = studio.tones;
            Track t = studio.toneTrack();
            ToneRack rack = Studio.toneRack(t);
            // tones on Pedalım and the track's VST plugins, one list; one of them plays
            List<Object> list = studio.switchItems(t);
            Object current = studio.currentItem(t);
            int i = list.indexOf(current);
            Object prev = null, next = null;
            if (!list.isEmpty()) {
                if (i >= 0) {
                    if (list.size() > 1) {
                        prev = list.get(Math.floorMod(i - 1, list.size()));
                        next = list.get(Math.floorMod(i + 1, list.size()));
                    }
                } else {
                    prev = list.get(list.size() - 1);
                    next = list.get(0);
                }
            }

            // narrow: only the tone playing; wide: previous and next on the sides
            boolean sides = w >= (big ? 420 : 300);
            int side = sides ? w * 27 / 100 : 0;
            if (sides) {
                g.setColor(Theme.LINE);
                g.drawLine(side, 6, side, h - 7);
                g.drawLine(w - side, 6, w - side, h - 7);
            } else {
                prev = next = null;
            }

            // sides: previous and next
            g.setFont(big ? Theme.BODY_MD : Theme.BODY_SM);
            FontMetrics fm = g.getFontMetrics();
            int baseline = (h + fm.getAscent() - fm.getDescent()) / 2;
            g.setColor(Theme.TEXT_MUTED);
            if (prev != null) g.drawString(fit(fm, "‹ " + label(lib, list, prev), side - 16), 10, baseline);
            if (next != null) {
                String s = fit(fm, label(lib, list, next) + " ›", side - 16);
                g.drawString(s, w - 10 - fm.stringWidth(s), baseline);
            }

            // middle: number and name of what plays (a tone or a VST plugin, never both)
            int cw = w - 2 * side - 16;
            boolean vst = current instanceof guitarstudio.plugin.vst.VstPlugin;
            String num = current == null ? "--" : String.format("%02d", number(lib, list, current));
            String name = current == null ? (t == null ? tr("Kanal yok") : tr("Ton yok: oklarla seç"))
                    : title(current) + (rack != null && rack.modified ? " *" : "");
            g.setFont(big ? Theme.monoBold(16) : Theme.MONO_SM);
            FontMetrics nm = g.getFontMetrics();
            g.setFont(big ? Theme.headline(20) : Theme.TITLE_SM);
            FontMetrics tm = g.getFontMetrics();
            String shown = fit(tm, name, cw - nm.stringWidth(num) - 8);
            int total = nm.stringWidth(num) + 8 + tm.stringWidth(shown);
            int x = side + 8 + Math.max(0, (cw - total) / 2);
            int yb = big ? h / 2 + 4 : baseline;
            g.setFont(big ? Theme.monoBold(16) : Theme.MONO_SM);
            g.setColor(Theme.AMBER);
            g.drawString(num, x, yb);
            g.setFont(big ? Theme.headline(20) : Theme.TITLE_SM);
            g.setColor(rack != null && rack.bypassed ? Theme.TEXT_MUTED : Theme.AMBER_LIGHT);
            g.drawString(shown, x + nm.stringWidth(num) + 8, yb);
            if (big && t != null) {
                g.setFont(Theme.LABEL_SM);
                FontMetrics lm = g.getFontMetrics();
                String sub = fit(lm, t.name + (rack != null && rack.bypassed ? tr(" · kapalı") : "") + (vst ? tr(" · harici plugin") : ""), cw);
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(sub, side + 8 + (cw - lm.stringWidth(sub)) / 2, h - 7);
            }
            g.dispose();
        }
    }

    /** Names of the VST plugins on a track ("BIAS FX 2 + Guitar Rig 5"), "" when none. */
    static String externals(Track t) {
        if (t == null) return "";
        StringBuilder sb = new StringBuilder();
        for (guitarstudio.plugin.Plugin p : t.plugins()) {
            if (p instanceof guitarstudio.plugin.vst.VstPlugin) sb.append(sb.length() == 0 ? "" : " + ").append(p.name());
        }
        return sb.toString();
    }

    /** Name of a switch item: a tone (translated when it is a ready-made one) or a plugin. */
    private static String title(Object item) {
        if (item instanceof ToneLibrary.Entry e) return tr(e.name());
        if (item instanceof ToneRack r) return tr(r.toneName());
        return ((guitarstudio.plugin.Plugin) item).name();
    }

    /**
     * Number of a switch item: a tone's place on "Pedalım" (like a preset number on a
     * processor), else its library number; a plugin's place in the whole list.
     */
    private static int number(ToneLibrary lib, List<Object> list, Object item) {
        if (item instanceof guitarstudio.plugin.Plugin && !(item instanceof ToneRack)) return list.indexOf(item) + 1;
        String name = item instanceof ToneLibrary.Entry e ? e.name() : ((ToneRack) item).toneName();
        int p = lib.pedalNumber(name);
        return p > 0 ? p : lib.number(name);
    }

    private static String label(ToneLibrary lib, List<Object> list, Object item) {
        return String.format("%02d", number(lib, list, item)) + " " + title(item);
    }

    /** Cuts text with "..." to fit width. */
    static String fit(FontMetrics fm, String s, int width) {
        if (fm.stringWidth(s) <= width) return s;
        while (s.length() > 1 && fm.stringWidth(s + "...") > width) s = s.substring(0, s.length() - 1);
        return s + "...";
    }
}

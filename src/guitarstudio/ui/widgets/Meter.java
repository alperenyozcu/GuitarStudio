package guitarstudio.ui.widgets;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.function.Supplier;

import javax.swing.JComponent;

import guitarstudio.ui.Theme;

/**
 * Peak level meter in a recessed slot. Green, amber above -12 dB, red when clipping, with a
 * peak-hold line. Reads its value from a supplier every time it is repainted.
 */
public class Meter extends JComponent {
    private final Supplier<Float> level;
    private final boolean vertical;
    private Color base = Theme.GREEN;
    private boolean stepped;   // the -48 / -24 / -12 / -6 / 0 scale of the record screen
    private boolean framed = true;
    private float hold;        // peak-hold marker
    private long holdTime;

    public Meter(Supplier<Float> level, boolean vertical, int thickness, int length) {
        this.level = level;
        this.vertical = vertical;
        setPreferredSize(vertical ? new Dimension(thickness, length) : new Dimension(length, thickness));
        setMinimumSize(vertical ? new Dimension(thickness, 20) : new Dimension(40, thickness));
        setOpaque(false);
    }

    /** Colour below -12 dB (green by default). */
    public Meter color(Color c) {
        base = c;
        return this;
    }

    /**
     * Uses a scale where -48, -24, -12, -6 and 0 dB are equally spaced, so the useful top
     * range gets more room (matches the labels under the big input meter).
     */
    public Meter stepped() {
        stepped = true;
        return this;
    }

    /** No slot border, just the fill on the dark background (small input rows). */
    public Meter plain() {
        framed = false;
        return this;
    }

    /** 0..1 position for a linear peak value on the -60..0 dB scale. */
    public static float position(float peak) {
        if (peak <= 0.001f) return 0f;
        float db = (float) (20 * Math.log10(peak));
        return Math.max(0f, Math.min(1f, (db + 60f) / 60f));
    }

    private static final float[] STEP_DB = {-48, -24, -12, -6, 0};

    private float pos(float peak) {
        if (!stepped) return position(peak);
        if (peak <= 0.001f) return 0f;
        float db = (float) (20 * Math.log10(peak));
        if (db <= STEP_DB[0]) return 0f;
        for (int i = 1; i < STEP_DB.length; i++) {
            if (db <= STEP_DB[i]) return (i - 1 + (db - STEP_DB[i - 1]) / (STEP_DB[i] - STEP_DB[i - 1])) / (STEP_DB.length - 1);
        }
        return 1f;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Theme.smooth(g);
        int w = getWidth(), h = getHeight();
        g2.setColor(framed ? Theme.SURFACE_LOWEST : Theme.CONTAINER);
        g2.fillRoundRect(0, 0, w, h, 4, 4);
        if (framed) {
            g2.setColor(Theme.LINE);
            g2.drawRoundRect(0, 0, w - 1, h - 1, 4, 4);
        }
        int pad = framed ? 2 : 0;

        float peak = level.get();
        float p = pos(peak);
        long now = System.currentTimeMillis();
        if (p >= hold || now - holdTime > 1500) {
            hold = p;
            holdTime = now;
        }
        float amberAt = pos((float) Math.pow(10, -12 / 20.0));
        boolean clip = peak >= 0.999f;

        int full = (vertical ? h : w) - pad * 2;
        int filled = Math.round(full * p);
        int amber = Math.round(full * amberAt);
        int across = (vertical ? w : h) - pad * 2;
        int low = Math.min(filled, amber);
        g2.setColor(clip ? Theme.RED : base);
        if (vertical) g2.fillRoundRect(pad, h - pad - low, across, low, 3, 3);
        else g2.fillRoundRect(pad, pad, low, across, 3, 3);
        if (filled > amber) {
            g2.setColor(clip ? Theme.RED : Theme.WARNING);
            if (vertical) g2.fillRoundRect(pad, h - pad - filled, across, filled - amber, 3, 3);
            else g2.fillRoundRect(pad + amber + 1, pad, filled - amber - 1, across, 3, 3);
        }
        if (hold > 0.01f) {
            int at = Math.round(full * hold);
            g2.setColor(hold >= 0.999f ? Theme.RED : Theme.TEXT);
            if (vertical) g2.fillRect(pad, h - pad - at, across, 1);
            else g2.fillRect(pad + at - 1, pad, 1, across);
        }
        g2.dispose();
    }
}

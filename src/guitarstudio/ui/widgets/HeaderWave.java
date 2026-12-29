package guitarstudio.ui.widgets;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.event.HierarchyEvent;

import javax.swing.JComponent;
import javax.swing.Timer;

import guitarstudio.ui.Theme;

/**
 * The decorative sound wave in the empty middle of the top bar. When the window first
 * shows, the wave is "recorded" from left to right behind a glowing playhead (like the
 * intro screen); after that it stays as a calm picture, faded at both ends, and costs
 * nothing (no timer runs any more).
 */
public final class HeaderWave extends JComponent {

    private static final int DELAY = 250, SWEEP = 1700, GROW = 70; // ms; GROW = px for a bar to reach full height
    private static final int STEP = 5;                             // px between bars

    private long startNanos = -1;
    private double progress;            // 0..1 of the sweep; 1 = finished
    private Timer timer;

    public HeaderWave() {
        setOpaque(false);
        setPreferredSize(new Dimension(80, 48));
        setMinimumSize(new Dimension(0, 0));
        // start the first time it is really on the screen (after the intro, with the window)
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing() && startNanos < 0) start();
        });
    }

    private void start() {
        startNanos = System.nanoTime();
        timer = new Timer(16, e -> {
            double ms = (System.nanoTime() - startNanos) / 1e6 - DELAY;
            double t = Math.max(0, Math.min(1, ms / SWEEP));
            progress = 1 - Math.pow(1 - t, 3);   // ease out
            repaint();
            if (t >= 1) timer.stop();
        });
        timer.start();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        if (progress <= 0) return;
        Graphics2D g = Theme.smooth(g0);
        int w = getWidth(), h = getHeight();
        int pad = 24;
        int x0 = pad, x1 = w - pad;
        if (x1 - x0 < 60) { g.dispose(); return; }
        int mid = h / 2;
        int head = (int) (x0 + (x1 - x0) * progress);
        double maxA = h * 0.40;

        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int x = x0; x <= Math.min(head, x1); x += STEP) {
            double u = (x - x0) / (double) (x1 - x0);
            // a take: phrases with louder and quieter notes (same shape at every width)
            double k = u * 60;
            double env = (0.35 + 0.65 * Math.pow(Math.abs(Math.sin(k * 0.21 + 0.6)), 1.5))
                    * (0.45 + 0.55 * Math.abs(Math.sin(k * 1.37 + 1.1)))
                    * (0.75 + 0.25 * Math.sin(k * 3.1));
            double grow = progress >= 1 ? 1 : Math.min(1, (head - x) / (double) GROW);
            int a = (int) Math.round(Math.max(1, env * maxA * grow));
            // faded at both ends, a little stronger toward the right like in the intro
            double edge = Math.min(1, Math.min(u, 1 - u) / 0.12);
            float alpha = (float) (edge * (0.14 + 0.20 * u));
            g.setColor(Theme.alpha(Theme.AMBER, alpha));
            g.drawLine(x, mid - a, x, mid + a);
        }
        if (progress > 0 && progress < 1) {
            float fade = (float) Math.min(1, (1 - progress) * 6);
            g.setColor(Theme.alpha(Theme.AMBER_LIGHT, 0.85f * fade));
            g.setStroke(new BasicStroke(1.6f));
            g.drawLine(head, mid - (int) (maxA + 6), head, mid + (int) (maxA + 6));
            g.setPaint(new RadialGradientPaint(head, mid, 18, new float[]{0f, 1f},
                    new Color[]{Theme.alpha(Theme.AMBER, 0.30f * fade), new Color(0, 0, 0, 0)}));
            g.fillOval(head - 18, mid - 18, 36, 36);
        }
        g.dispose();
    }
}

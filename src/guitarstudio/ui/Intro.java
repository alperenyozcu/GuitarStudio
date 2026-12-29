package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.RadialGradientPaint;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.Timer;

/**
 * The animated screen shown for a few seconds when the program starts: the logo springs in
 * with moving equalizer bars, "GuitarStudio" slides in, a sound wave is "recorded" from left
 * to right behind a playhead, "designed by Alperen Yozcu" fades in and a thin line along the
 * bottom fills up, with a guitar strum and harmonics (IntroSound). A click skips it.
 *
 * Everything is drawn by hand from the clock (no images), one frame every ~16 ms.
 */
public final class Intro {

    /** Total length in ms, fade-out included. */
    private static final int LENGTH = 2800;
    private static final int FADE_IN = 350, FADE_OUT = 350;
    private static final int W = 820, H = 270, ARC = 22;

    private Intro() {}

    /** Shows the intro and runs then on the event thread when it is over (or skipped). */
    public static void play(Runnable then) {
        JWindow window = new JWindow();
        GraphicsDevice screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        boolean seeThrough = screen.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        if (seeThrough) window.setBackground(new Color(0, 0, 0, 0)); // rounded corners and fading
        window.setIconImages(Theme.appIcons());

        Canvas canvas = new Canvas(seeThrough);
        window.setContentPane(canvas);
        window.setSize(W, H);
        window.setLocationRelativeTo(null);
        window.setAlwaysOnTop(true);

        // the guitar strum that goes with it (Windows sound output, stopped before the program opens)
        guitarstudio.audio.IntroSound.Player sound = "false".equals(System.getProperty("guitarstudio.introSound"))
                ? () -> { } : guitarstudio.audio.IntroSound.start(LENGTH, FADE_OUT);

        long start = System.nanoTime();
        boolean[] done = {false};
        Timer[] timer = new Timer[1];
        Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            timer[0].stop();
            sound.stop();
            window.dispose();
            then.run();
        };
        timer[0] = new Timer(16, e -> {
            int ms = (int) ((System.nanoTime() - start) / 1_000_000);
            canvas.ms = ms;
            canvas.repaint();
            if (ms >= LENGTH) finish.run();
        });
        canvas.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { finish.run(); }
        });
        window.setVisible(true);
        timer[0].start();
    }

    // ---- easing: t from 0 to 1 ----

    private static double clamp(double t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

    /** 0..1 progress of the part of the timeline from a to b (ms). */
    private static double part(int ms, int a, int b) { return clamp((ms - a) / (double) (b - a)); }

    private static double easeOut(double t) { return 1 - Math.pow(1 - t, 3); }

    /** Overshoots a little and settles, like a spring. */
    private static double easeOutBack(double t) {
        double c = 1.7;
        return 1 + (c + 1) * Math.pow(t - 1, 3) + c * Math.pow(t - 1, 2);
    }

    private static final class Canvas extends JComponent {
        final boolean seeThrough;
        volatile int ms;

        Canvas(boolean seeThrough) {
            this.seeThrough = seeThrough;
            setPreferredSize(new Dimension(W, H));
            setOpaque(!seeThrough);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            int t = ms;

            // whole window fades in and out
            float alpha = (float) Math.min(easeOut(part(t, 0, FADE_IN)), 1 - part(t, LENGTH - FADE_OUT, LENGTH));
            if (seeThrough) g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, alpha)));
            RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, w - 1, h - 1, ARC, ARC);
            if (seeThrough) g.clip(shape);

            // background: dark panel with a warm glow behind the logo
            g.setPaint(new GradientPaint(0, 0, Theme.SURFACE_LOW, w, h, new Color(0x15130F)));
            g.fillRect(0, 0, w, h);
            float glow = (float) (0.16 * easeOut(part(t, 100, 900)));
            g.setPaint(new RadialGradientPaint(110, h / 2f - 8, 260,
                    new float[]{0f, 1f}, new Color[]{Theme.alpha(Theme.AMBER, glow), new Color(0, 0, 0, 0)}));
            g.fillRect(0, 0, w, h);

            int mid = h / 2 - 10;
            paintWave(g, t, w, mid);
            paintLogo(g, t, 48, mid);
            paintTitle(g, t, 48 + 84 + 26, mid);

            // progress line along the bottom
            double p = easeOut(part(t, 0, LENGTH - FADE_OUT));
            g.setColor(Theme.alpha(Theme.TEXT, 0.06f));
            g.fillRect(0, h - 4, w, 4);
            g.setPaint(new GradientPaint(0, 0, Theme.AMBER, w, 0, Theme.AMBER_LIGHT));
            g.fillRect(0, h - 4, (int) (w * p), 4);

            if (seeThrough) {
                g.setClip(null);
                g.setColor(Theme.alpha(Theme.TEXT, 0.10f));
                g.setStroke(new BasicStroke(1f));
                g.draw(shape);
            }
            g.dispose();
        }

        /** The amber square with five equalizer bars that keep moving. */
        private void paintLogo(Graphics2D g0, int t, int x, int mid) {
            double s = easeOutBack(part(t, 80, 700));
            if (s <= 0) return;
            int size = 84;
            Graphics2D g = (Graphics2D) g0.create();
            g.translate(x + size / 2.0, mid);
            g.scale(s, s);
            g.rotate((1 - s) * -0.35);
            g.setColor(Theme.AMBER);
            g.fillRoundRect(-size / 2, -size / 2, size, size, 22, 22);
            // bars: their heights follow a few slow sines, like a live level meter
            int bars = 5, bw = 7, gap = 6;
            int total = bars * bw + (bars - 1) * gap;
            for (int i = 0; i < bars; i++) {
                double base = new double[]{0.38, 0.72, 0.95, 0.62, 0.42}[i];
                double move = 0.22 * Math.sin(t / 140.0 + i * 1.7) + 0.12 * Math.sin(t / 61.0 + i * 0.9);
                double hgt = Math.max(0.15, Math.min(1, base + move)) * size * 0.58;
                int bx = -total / 2 + i * (bw + gap);
                g.setColor(Theme.ON_AMBER);
                g.fillRoundRect(bx, (int) (-hgt / 2), bw, (int) hgt, bw, bw);
            }
            g.dispose();
        }

        /** "Guitar" + "Studio", the subtitle and the signature, each sliding/fading in. */
        private void paintTitle(Graphics2D g, int t, int x, int mid) {
            g.setFont(Theme.headline(46));
            FontMetrics fm = g.getFontMetrics();
            double a1 = easeOut(part(t, 300, 800)), a2 = easeOut(part(t, 450, 950));
            int base = mid + 8;
            Graphics2D c = (Graphics2D) g.create();
            c.setComposite(((AlphaComposite) g.getComposite()).derive((float) a1 * alphaOf(g)));
            c.setColor(Theme.TEXT);
            c.drawString("Guitar", (int) (x - 30 * (1 - a1)), base);
            c.setComposite(((AlphaComposite) g.getComposite()).derive((float) a2 * alphaOf(g)));
            c.setColor(Theme.AMBER_LIGHT);
            c.drawString("Studio", (int) (x + fm.stringWidth("Guitar") + 30 * (1 - a2)), base);

            double a3 = easeOut(part(t, 750, 1150));
            c.setComposite(((AlphaComposite) g.getComposite()).derive((float) a3 * alphaOf(g)));
            c.setFont(Theme.font(java.awt.Font.PLAIN, 15));
            c.setColor(Theme.TEXT_MUTED);
            c.drawString(tr("Gitar kayıt stüdyosu  ·  ASIO ile gecikmesiz kayıt"), x, (int) (base + 30 + 8 * (1 - a3)));

            double a4 = easeOut(part(t, 1050, 1500));
            c.setComposite(((AlphaComposite) g.getComposite()).derive((float) a4 * alphaOf(g)));
            int sy = getHeight() - 30;
            c.setFont(Theme.font(java.awt.Font.PLAIN, 12));
            FontMetrics sm = c.getFontMetrics();
            String by = "designed by ";
            c.setColor(Theme.TEXT_MUTED);
            int sx = (int) (48 + 12 * (1 - a4));
            c.drawString(by, sx, sy);
            c.setFont(Theme.font(java.awt.Font.BOLD, 12));
            c.setColor(Theme.AMBER_LIGHT);
            c.drawString("Alperen Yozcu", sx + sm.stringWidth(by), sy);
            c.dispose();
        }

        private static float alphaOf(Graphics2D g) {
            return g.getComposite() instanceof AlphaComposite ac ? ac.getAlpha() : 1f;
        }

        /**
         * A sound wave on the right half: bars appear behind a playhead that sweeps from
         * left to right (like a take being recorded), then keep breathing.
         */
        private void paintWave(Graphics2D g, int t, int w, int mid) {
            int x0 = w / 2 + 72, x1 = w - 34;   // right of the title
            double sweep = easeOut(part(t, 200, 1700));
            int head = (int) (x0 + (x1 - x0) * sweep);
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int x = x0; x < head; x += 6) {
                double u = (x - x0) / (double) (x1 - x0);
                double env = Math.sin(Math.PI * u) * (0.55 + 0.45 * Math.sin(x * 0.045))
                        * Math.abs(Math.sin(x * 0.11 + 1.3));
                double breathe = 0.85 + 0.15 * Math.sin(t / 180.0 + x * 0.05);
                double fresh = clamp((head - x) / 60.0);           // bars grow as the head passes
                int a = (int) Math.round(env * breathe * fresh * 62) + 1;
                g.setColor(Theme.alpha(Theme.AMBER, (float) (0.18 + 0.42 * u)));
                g.drawLine(x, mid - a, x, mid + a);
            }
            if (sweep > 0 && sweep < 1) {
                float fade = (float) Math.min(1, (1 - sweep) * 6);
                g.setColor(Theme.alpha(Theme.AMBER_LIGHT, 0.9f * fade));
                g.setStroke(new BasicStroke(2f));
                g.drawLine(head, mid - 74, head, mid + 74);
                g.setPaint(new RadialGradientPaint(head, mid, 26, new float[]{0f, 1f},
                        new Color[]{Theme.alpha(Theme.AMBER, 0.35f * fade), new Color(0, 0, 0, 0)}));
                g.fillOval(head - 26, mid - 26, 52, 52);
            }
        }
    }
}

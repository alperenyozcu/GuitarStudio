package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RadialGradientPaint;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Point2D;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import guitarstudio.audio.AudioEngine;
import guitarstudio.audio.PitchDetector;
import guitarstudio.model.Track;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Akort" screen: a chromatic guitar tuner.
 *
 * Like a tuner pedal, every output is muted while this screen is open (AudioEngine.setOutputMuted),
 * so tuning is silent. The chosen input is copied by the audio thread into a ring buffer; a
 * tuner thread reads it ~25 times a second and finds the pitch with YIN (audio.PitchDetector).
 * The needle shows the distance to the nearest note in cents (1/100 of a semitone);
 * within ±3 cents the string counts as in tune.
 */
public final class TunerScreen extends JPanel {

    private static final double IN_TUNE_CENTS = 3;
    private static final String[] NOTES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
    private static final String[] SOLFEGE = {"Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si"};

    /** A tuning: name and the open strings as MIDI note numbers, low (6th) to high (1st). */
    private record Tuning(String name, int[] strings) {}

    private static final Tuning[] TUNINGS = {
        new Tuning(tr("Standart (E A D G B E)"), new int[]{40, 45, 50, 55, 59, 64}),
        new Tuning(tr("Yarım ton pes (Eb)"), new int[]{39, 44, 49, 54, 58, 63}),
        new Tuning(tr("Drop D (D A D G B E)"), new int[]{38, 45, 50, 55, 59, 64}),
        new Tuning(tr("Bir ton pes (D G C F A D)"), new int[]{38, 43, 48, 53, 57, 62}),
        new Tuning(tr("Drop C (C G C F A D)"), new int[]{36, 43, 48, 53, 57, 62}),
        new Tuning(tr("DADGAD"), new int[]{38, 45, 50, 55, 57, 62}),
        new Tuning(tr("Open G (D G D G B D)"), new int[]{38, 43, 50, 55, 59, 62}),
        new Tuning(tr("Open D (D A D F# A D)"), new int[]{38, 45, 50, 54, 57, 62}),
        new Tuning(tr("Kromatik (her nota)"), new int[0]),
    };

    private final Studio studio;
    private final JComboBox<String> inputChoice = new JComboBox<>();
    private final JComboBox<String> tuningChoice = new JComboBox<>();
    private final JLabel refLabel = Ui.text("", Theme.MONO_LG, Theme.TEXT);
    private final FlatButton muteButton = FlatButton.secondary("").height(34);
    private final Gauge gauge = new Gauge();
    private final Strobe strobe = new Strobe();
    private final JPanel stringRow = new JPanel(new GridLayout(1, 6, 10, 0));
    private final StringButton[] strings = new StringButton[6];
    private final Level level = new Level();

    private volatile double reference = 440;  // A4 in Hz
    private volatile int lockedString = -1;   // -1 = pick the nearest string automatically
    private Thread worker;
    private volatile boolean running;
    private boolean updatingInputs;

    // what the display shows (EDT only)
    private double shownCents;          // smoothed needle
    private int note = -1;              // MIDI note, -1 = none
    private double hz, cents;
    private long lastHeard;             // ms
    private int activeString = -1;
    private long inTuneSince;
    private final boolean[] tuned = new boolean[6];

    public TunerScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);

        JPanel main = new JPanel(new BorderLayout(24, 0));
        main.setOpaque(false);
        main.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));

        // left: titles, the gauge, the strobe band and the strings
        JPanel left = new JPanel(new BorderLayout(0, 14));
        left.setOpaque(false);
        JPanel titles = Ui.column();
        titles.add(Ui.left(Ui.text(tr("Akort"), Theme.HEADLINE_LG, Theme.TEXT)));
        titles.add(Ui.gap(4));
        titles.add(Ui.left(Ui.text(tr("Teli tek tek çal; ibre ortadaki yeşile gelince akortludur. Akort pedalı gibi, bu ekran açıkken bütün sesler kısılır."),
                Theme.BODY_MD, Theme.TEXT_MUTED)));
        left.add(titles, BorderLayout.NORTH);

        RoundPanel display = new RoundPanel(new BorderLayout(0, 10), Theme.SURFACE_LOWEST, Theme.LINE, 10, 16);
        display.add(gauge, BorderLayout.CENTER);
        display.add(strobe, BorderLayout.SOUTH);
        left.add(display, BorderLayout.CENTER);

        stringRow.setOpaque(false);
        for (int i = 0; i < 6; i++) {
            strings[i] = new StringButton(i);
            stringRow.add(strings[i]);
        }
        JPanel bottom = Ui.column();
        bottom.add(Ui.left(Ui.text(tr("Teller  ·  tıkla: o teli kilitle, tekrar tıkla: otomatik"), Theme.LABEL_SM, Theme.TEXT_MUTED)));
        bottom.add(Ui.gap(8));
        bottom.add(Ui.full(stringRow, 78));
        left.add(bottom, BorderLayout.SOUTH);
        main.add(left, BorderLayout.CENTER);
        main.add(sidePanel(), BorderLayout.EAST);
        add(main, BorderLayout.CENTER);

        for (Tuning t : TUNINGS) tuningChoice.addItem(t.name());
        tuningChoice.addActionListener(e -> {
            lockedString = -1;
            java.util.Arrays.fill(tuned, false);
            refreshStrings();
        });
        inputChoice.addActionListener(e -> { if (!updatingInputs) applyInput(); });
        studio.project.onChange(() -> SwingUtilities.invokeLater(this::fillInputs));
        fillInputs();
        updateRef();
        refreshStrings();
    }

    private JComponent sidePanel() {
        RoundPanel p = new RoundPanel(null, Theme.CONTAINER, Theme.LINE, 6, 20) {
            @Override public Dimension getPreferredSize() { return new Dimension(300, super.getPreferredSize().height); }
        };
        p.setLayout(new javax.swing.BoxLayout(p, javax.swing.BoxLayout.Y_AXIS));
        p.add(Ui.full(Ui.row(Ui.text(tr("Ayarlar"), Theme.HEADLINE_MD, Theme.TEXT), new JLabel(new Glyph(Glyph.TUNE, 20, Theme.AMBER_LIGHT)))));
        p.add(Ui.gap(16));
        inputChoice.setPreferredSize(new Dimension(240, 34));
        p.add(Ui.full(Ui.field(tr("Giriş (gitarın bağlı olduğu)"), inputChoice)));
        p.add(Ui.gap(8));
        p.add(Ui.full(level, 8));
        p.add(Ui.gap(14));
        tuningChoice.setPreferredSize(new Dimension(240, 34));
        p.add(Ui.full(Ui.field(tr("Akort düzeni"), tuningChoice)));
        p.add(Ui.gap(14));

        FlatButton down = FlatButton.secondary("").icon(Glyph.LEFT, 18, Theme.TEXT).height(34);
        FlatButton up = FlatButton.secondary("").icon(Glyph.RIGHT, 18, Theme.TEXT).height(34);
        down.addActionListener(e -> { reference = Math.max(415, reference - 1); updateRef(); });
        up.addActionListener(e -> { reference = Math.min(466, reference + 1); updateRef(); });
        refLabel.setHorizontalAlignment(JLabel.CENTER);
        refLabel.setToolTipText(tr("Çift tık: 440 Hz"));
        refLabel.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) { reference = 440; updateRef(); } }
        });
        JPanel ref = new JPanel(new BorderLayout(8, 0));
        ref.setOpaque(false);
        ref.add(down, BorderLayout.WEST);
        ref.add(refLabel, BorderLayout.CENTER);
        ref.add(up, BorderLayout.EAST);
        p.add(Ui.full(Ui.field(tr("Referans (La / A4)"), ref)));
        p.add(Ui.gap(4));
        p.add(Ui.left(Ui.note(tr("Neredeyse her şey 440 Hz'dir. Kayda eşlik ettiğin parça başka bir referansla kaydedildiyse buradan değiştir."), 250)));
        p.add(Ui.gap(16));

        muteButton.addActionListener(e -> {
            studio.engine.setOutputMuted(!studio.engine.isOutputMuted());
            updateMute();
        });
        p.add(Ui.full(muteButton, 34));
        p.add(Ui.gap(8));
        p.add(Ui.left(Ui.note(tr("Akort pedalı gibi: ekrandan çıkınca sesler kendiliğinden geri gelir."), 250)));

        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(p, BorderLayout.NORTH);
        return holder;
    }

    private void updateRef() {
        refLabel.setText(String.format(Locale.ROOT, "%.0f Hz", reference));
        refreshStrings();
    }

    private void updateMute() {
        boolean m = studio.engine.isOutputMuted();
        muteButton.setText(m ? tr("Sesler kısık") : tr("Sesler açık"));
        muteButton.setColors(m ? Theme.TEAL : Theme.CONTAINER_HIGH, m ? Theme.ON_TEAL : Theme.TEXT);
        muteButton.icon(m ? Glyph.BELL_OFF : Glyph.BELL, 16, m ? Theme.ON_TEAL : Theme.TEXT);
    }

    private void fillInputs() {
        updatingInputs = true;
        String old = (String) inputChoice.getSelectedItem();
        inputChoice.removeAllItems();
        String[] choices = studio.inputChoices();
        for (int i = 1; i < choices.length; i++) inputChoice.addItem(choices[i]);
        // default: the input of the selected (or first armed) track
        int want = -1;
        Track sel = studio.project.selected;
        if (sel != null && sel.input >= 0) want = sel.input;
        if (want < 0) for (Track t : studio.project.tracks()) if (t.armed && t.input >= 0) { want = t.input; break; }
        if (old != null) {
            for (int i = 0; i < inputChoice.getItemCount(); i++) if (inputChoice.getItemAt(i).equals(old)) want = i;
        }
        if (want >= 0 && want < inputChoice.getItemCount()) inputChoice.setSelectedIndex(want);
        updatingInputs = false;
        applyInput();
    }

    private void applyInput() {
        if (running) studio.engine.setTunerInput(Math.max(0, inputChoice.getSelectedIndex()));
    }

    private Tuning tuning() { return TUNINGS[Math.max(0, tuningChoice.getSelectedIndex())]; }

    private void refreshStrings() {
        int[] s = tuning().strings();
        stringRow.setVisible(s.length > 0);
        for (int i = 0; i < 6; i++) strings[i].repaint();
    }

    // ---- showing and hiding ----

    /** The screen became visible: mute everything and start listening. */
    public void start() {
        if (running) return;
        running = true;
        studio.engine.setOutputMuted(true);
        fillInputs();
        updateMute();
        worker = new Thread(this::listen, "tuner");
        worker.setDaemon(true);
        worker.start();
    }

    /** The screen was left: sound back on, stop listening. */
    public void stop() {
        if (!running) return;
        running = false;
        studio.engine.setTunerInput(-1);
        studio.engine.setOutputMuted(false);
        if (worker != null) worker.interrupt();
    }

    /** Tuner thread: reads the input ring, detects the pitch, hands it to the screen. */
    private void listen() {
        AudioEngine e = studio.engine;
        PitchDetector detector = null;
        int rate = 0;
        float[] buf = new float[0];
        long lastWritten = -1;
        while (running) {
            try {
                Thread.sleep(40);
            } catch (InterruptedException ex) {
                return;
            }
            if (!e.isRunning()) continue;
            int r = (int) Math.round(e.sampleRate());
            if (r != rate || detector == null) {
                rate = r;
                detector = new PitchDetector(rate, 55, 1400); // A1 (drop tunings) .. high frets
                buf = new float[detector.bufferSize()];
            }
            long w = e.readTuner(buf);
            if (w == lastWritten) continue;
            lastWritten = w;
            PitchDetector.Pitch p = detector.detect(buf);
            SwingUtilities.invokeLater(() -> heard(p));
        }
    }

    /** A new detection result (EDT). */
    private void heard(PitchDetector.Pitch p) {
        if (!running) return;
        long now = System.currentTimeMillis();
        if (p.hz() <= 0) return; // keep showing the last note for a moment (see tick)
        double midi = 69 + 12 * Math.log(p.hz() / reference) / Math.log(2);
        int target;
        int[] s = tuning().strings();
        if (s.length > 0 && lockedString >= 0) {
            target = s[lockedString];
            activeString = lockedString;
        } else {
            target = (int) Math.round(midi);
            activeString = -1;
            if (s.length > 0) {
                // nearest string; when a string is within a few semitones, show the distance to it
                int best = -1;
                double dist = 99;
                for (int i = 0; i < s.length; i++) {
                    double d = Math.abs(midi - s[i]);
                    if (d < dist) { dist = d; best = i; }
                }
                if (dist < 2.5) {
                    activeString = best;
                    target = s[best];
                }
            }
        }
        double c = (midi - target) * 100;
        boolean newNote = target != note || now - lastHeard > 400;
        note = target;
        hz = p.hz();
        cents = c;
        if (newNote) shownCents = Math.max(-50, Math.min(50, c));
        lastHeard = now;
        if (Math.abs(c) <= IN_TUNE_CENTS) {
            if (inTuneSince == 0) inTuneSince = now;
            if (now - inTuneSince > 600 && activeString >= 0) tuned[activeString] = true;
        } else {
            inTuneSince = 0;
        }
    }

    /** ~30 times a second while shown: smooth the needle, move the strobe. */
    public void tick() {
        long now = System.currentTimeMillis();
        boolean live = now - lastHeard < 1500;
        if (live) shownCents += (Math.max(-50, Math.min(50, cents)) - shownCents) * 0.25;
        strobe.advance(live ? cents : 0, live);
        level.value = studio.engine.inputMeter(inputChoice.getSelectedIndex());
        level.repaint();
        gauge.repaint();
        for (StringButton b : strings) b.repaint();
    }

    private boolean live() { return System.currentTimeMillis() - lastHeard < 1500 && note >= 0; }

    private static Color stateColor(double c) {
        double a = Math.abs(c);
        return a <= IN_TUNE_CENTS ? Theme.GREEN : a <= 15 ? Theme.AMBER : Theme.RED;
    }

    private static String noteName(int midi) { return NOTES[Math.floorMod(midi, 12)]; }

    private static int octave(int midi) { return Math.floorDiv(midi, 12) - 1; }

    private double freq(int midi) { return reference * Math.pow(2, (midi - 69) / 12.0); }

    private static String comma(double v, String fmt) { return String.format(Locale.ROOT, fmt, v).replace('.', guitarstudio.i18n.Lang.decimalMark()); }

    // =====================================================================
    // drawing
    // =====================================================================

    /** The big half-round scale with the needle and the note in the middle. */
    private final class Gauge extends JComponent {
        Gauge() { setPreferredSize(new Dimension(600, 340)); }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            boolean live = live();
            double c = shownCents;
            Color col = live ? stateColor(cents) : Theme.OUTLINE;

            int r = (int) Math.min(w / 2.0 - 40, h * 0.78);
            int cx = w / 2, cy = (int) (h * 0.5 + r * 0.42);

            // soft glow behind the note in the state colour
            if (live) {
                float[] f = {0f, 1f};
                Color[] cs = {Theme.alpha(col, 0.18f), Theme.alpha(col, 0f)};
                g.setPaint(new RadialGradientPaint(new Point2D.Float(cx, cy - r * 0.35f), r * 0.9f, f, cs));
                g.fillRect(0, 0, w, h);
            }

            // scale: -50 .. +50 cents over 120 degrees
            double span = 120;
            g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Theme.CONTAINER_HIGH);
            g.draw(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, 90 - span / 2, span, Arc2D.OPEN));
            // coloured zones: red far, amber close, green in tune
            zone(g, cx, cy, r, -50, -15, Theme.alpha(Theme.RED, 0.55f));
            zone(g, cx, cy, r, 15, 50, Theme.alpha(Theme.RED, 0.55f));
            zone(g, cx, cy, r, -15, -IN_TUNE_CENTS, Theme.alpha(Theme.AMBER, 0.6f));
            zone(g, cx, cy, r, IN_TUNE_CENTS, 15, Theme.alpha(Theme.AMBER, 0.6f));
            zone(g, cx, cy, r, -IN_TUNE_CENTS, IN_TUNE_CENTS, Theme.GREEN);

            // ticks every 5 cents, labels every 25
            g.setFont(Theme.MONO_SM);
            FontMetrics fm = g.getFontMetrics();
            for (int k = -50; k <= 50; k += 5) {
                double a = Math.toRadians(90 - k * span / 100);
                boolean major = k % 25 == 0;
                int r1 = r - 14, r2 = r - (major ? 30 : 22);
                g.setStroke(new BasicStroke(major ? 2f : 1.2f));
                g.setColor(major ? Theme.TEXT_MUTED : Theme.OUTLINE);
                g.drawLine(cx + (int) (Math.cos(a) * r1), cy - (int) (Math.sin(a) * r1), cx + (int) (Math.cos(a) * r2), cy - (int) (Math.sin(a) * r2));
                if (major) {
                    String s = k > 0 ? "+" + k : String.valueOf(k);
                    int rl = r - 46;
                    g.drawString(s, cx + (int) (Math.cos(a) * rl) - fm.stringWidth(s) / 2, cy - (int) (Math.sin(a) * rl) + fm.getAscent() / 2);
                }
            }
            // flat / sharp at the ends
            g.setFont(Theme.LABEL_LG);
            FontMetrics em = g.getFontMetrics();
            g.setColor(Theme.TEXT_MUTED);
            double aL = Math.toRadians(90 + span / 2 + 7), aR = Math.toRadians(90 - span / 2 - 7);
            g.drawString(tr("pes"), cx + (int) (Math.cos(aL) * r) - em.stringWidth(tr("pes")) / 2, cy - (int) (Math.sin(aL) * r) + 5);
            g.drawString(tr("tiz"), cx + (int) (Math.cos(aR) * r) - em.stringWidth(tr("tiz")) / 2, cy - (int) (Math.sin(aR) * r) + 5);

            // the needle
            double a = Math.toRadians(90 - (live ? c : 0) * span / 100);
            int len = r - 8;
            int nx = cx + (int) (Math.cos(a) * len), ny = cy - (int) (Math.sin(a) * len);
            int bx = cx + (int) (Math.cos(a) * (r * 0.55)), by = cy - (int) (Math.sin(a) * (r * 0.55));
            if (live) {
                g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Theme.alpha(col, 0.25f));
                g.drawLine(bx, by, nx, ny);
            }
            g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(live ? col : Theme.OUTLINE);
            g.drawLine(bx, by, nx, ny);
            g.fillOval(nx - 5, ny - 5, 10, 10);

            // note in the middle
            int noteY = cy - (int) (r * 0.2);
            if (live) {
                String n = noteName(note);
                g.setFont(Theme.headline(Math.max(56, r * 0.42f)));
                FontMetrics nm = g.getFontMetrics();
                int nw = nm.stringWidth(n);
                g.setColor(Math.abs(cents) <= IN_TUNE_CENTS ? Theme.GREEN : Theme.TEXT);
                g.drawString(n, cx - nw / 2, noteY);
                g.setFont(Theme.headline(Math.max(20, r * 0.13f)));
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(String.valueOf(octave(note)), cx + nw / 2 + 4, noteY);
                g.setFont(Theme.BODY_MD);
                FontMetrics sm = g.getFontMetrics();
                String sol = guitarstudio.i18n.Lang.english() ? "" : SOLFEGE[Math.floorMod(note, 12)]; // Do Re Mi: Turkish only
                g.drawString(sol, cx - sm.stringWidth(sol) / 2, noteY + 22);

                // cents, Hz and what to do
                String ct = (cents >= 0 ? "+" : "") + comma(cents, "%.1f") + tr(" cent");
                String fq = comma(hz, "%.1f") + " Hz  →  " + comma(freq(note), "%.1f") + " Hz";
                String act = Math.abs(cents) <= IN_TUNE_CENTS ? tr("Akortlu") : cents < 0 ? tr("Pes: teli sıkıştır ↑") : tr("Tiz: teli gevşet ↓");
                g.setFont(Theme.monoBold(18));
                FontMetrics cm = g.getFontMetrics();
                g.setColor(col);
                g.drawString(ct, cx - cm.stringWidth(ct) / 2, cy + 10);
                g.setFont(Theme.headline(15));
                FontMetrics am = g.getFontMetrics();
                g.drawString(act, cx - am.stringWidth(act) / 2, cy + 34);
                g.setFont(Theme.MONO_SM);
                FontMetrics qm = g.getFontMetrics();
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(fq, cx - qm.stringWidth(fq) / 2, cy + 54);
            } else {
                g.setFont(Theme.headline(Math.max(30, r * 0.2f)));
                FontMetrics nm = g.getFontMetrics();
                g.setColor(Theme.OUTLINE);
                String s = studio.engine.isRunning() ? tr("Bir tel çal") : tr("Ses kartı bağlı değil");
                g.drawString(s, cx - nm.stringWidth(s) / 2, noteY);
                g.setFont(Theme.BODY_MD);
                FontMetrics sm = g.getFontMetrics();
                String sub = studio.engine.isRunning() ? tr("Teli tek başına, açık (basmadan) çal.") : tr("Aygıtlar ekranından ses kartına bağlan.");
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(sub, cx - sm.stringWidth(sub) / 2, noteY + 26);
            }
            g.dispose();
        }

        private void zone(Graphics2D g, int cx, int cy, int r, double from, double to, Color c) {
            double span = 120;
            double start = 90 - to * span / 100, extent = (to - from) * span / 100;
            g.setStroke(new BasicStroke(10f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
            g.setColor(c);
            g.draw(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, start, extent, Arc2D.OPEN));
        }
    }

    /**
     * Strobe band, like a strobe tuner: the stripes drift left when the string is flat,
     * right when sharp, faster the further off it is, and stand still when it is in tune.
     */
    private static final class Strobe extends JComponent {
        private double phase;
        private boolean live;
        private double cents;

        Strobe() { setPreferredSize(new Dimension(600, 34)); }

        void advance(double c, boolean live) {
            this.live = live;
            this.cents = c;
            if (live) phase += Math.max(-50, Math.min(50, c)) * 0.12;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(Theme.SURFACE_LOW);
            g.fillRoundRect(0, 0, w, h, 8, 8);
            Color c = live ? stateColor(cents) : Theme.CONTAINER_HIGHEST;
            int period = 28;
            int off = (int) Math.floorMod(Math.round(phase), (long) period);
            g.setClip(new java.awt.geom.RoundRectangle2D.Float(0, 0, w, h, 8, 8));
            for (int x = -period + off; x < w + period; x += period) {
                g.setPaint(new GradientPaint(x, 0, Theme.alpha(c, 0.05f), x + period / 2f, 0, Theme.alpha(c, live ? 0.85f : 0.4f)));
                g.fillRect(x, 4, period / 2, h - 8);
            }
            g.setClip(null);
            // centre mark
            g.setColor(Theme.TEXT);
            g.fillRect(w / 2 - 1, 0, 2, 5);
            g.fillRect(w / 2 - 1, h - 5, 2, 5);
            g.dispose();
        }
    }

    /** One string of the tuning: note name and a check when it has been tuned. */
    private final class StringButton extends JComponent {
        private final int index;
        private boolean hover;

        StringButton(int index) {
            this.index = index;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) {
                    lockedString = lockedString == index ? -1 : index;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            int[] s = tuning().strings();
            if (index >= s.length) return;
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            boolean active = activeString == index && live();
            boolean locked = lockedString == index;
            Color line = locked ? Theme.AMBER : active ? stateColor(cents) : hover ? Theme.OUTLINE : Theme.LINE;
            g.setColor(active ? Theme.CONTAINER_HIGH : Theme.CONTAINER);
            g.fillRoundRect(0, 0, w - 1, h - 1, 10, 10);
            g.setColor(line);
            g.setStroke(new BasicStroke(locked || active ? 2f : 1f));
            g.drawRoundRect(1, 1, w - 3, h - 3, 10, 10);

            // the string itself: thicker for the low strings
            float thick = 3.2f - index * 0.45f;
            g.setStroke(new BasicStroke(thick));
            g.setColor(active ? stateColor(cents) : new Color(0x8A8D93));
            g.drawLine(12, h - 14, w - 12, h - 14);

            int midi = s[index];
            g.setFont(Theme.MONO_SM);
            g.setColor(Theme.TEXT_MUTED);
            g.drawString(tr("{0}. tel", 6 - index), 10, 18);
            if (tuned[index]) {
                new Glyph(Glyph.CHECK, 16, Theme.GREEN).paintIcon(this, g, w - 24, 6);
            } else if (locked) {
                g.setFont(Theme.LABEL_SM);
                g.setColor(Theme.AMBER_LIGHT);
                String lockText = tr("kilitli");
                g.drawString(lockText, w - 10 - g.getFontMetrics().stringWidth(lockText), 18);
            }
            g.setFont(Theme.headline(24));
            FontMetrics fm = g.getFontMetrics();
            String n = noteName(midi);
            g.setColor(active ? Theme.TEXT : Theme.TEXT);
            g.drawString(n, 10, 48);
            g.setFont(Theme.MONO_SM);
            g.setColor(Theme.TEXT_MUTED);
            g.drawString(octave(midi) + "  " + comma(freq(midi), "%.1f") + " Hz", 14 + fm.stringWidth(n), 48);
            g.dispose();
        }
    }

    /** Small input level bar under the input choice. */
    private static final class Level extends JComponent {
        float value;

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(Theme.SURFACE_LOWEST);
            g.fillRoundRect(0, 0, w, h, h, h);
            float db = Theme.toDb(value);
            float f = Math.max(0, Math.min(1, (db + 60) / 60));
            g.setColor(db > -3 ? Theme.RED : db > -50 ? Theme.GREEN : Theme.OUTLINE);
            g.fillRoundRect(0, 0, Math.round(w * f), h, h, h);
            g.dispose();
        }
    }
}

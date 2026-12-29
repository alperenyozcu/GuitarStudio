package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;

import guitarstudio.model.Project;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * The header of the window, two rows like the design:
 * logo, screen tabs and project; then transport, clock, tempo, metronome and the driver.
 */
public final class TopBar extends JPanel {

    private final Studio studio;
    private final Map<String, FlatButton> tabs = new LinkedHashMap<>();
    private final FlatButton settingsButton;
    private final FlatButton helpButton;
    private final JPanel windowButtons = new JPanel(); // filled once the bar is in its window
    private final FlatButton playButton;
    private final FlatButton recordButton;
    /** 3 2 1 next to the record button during the count-in (the beats left before recording starts). */
    private final JLabel countdown = new JLabel("", javax.swing.SwingConstants.CENTER);
    /** The logo in the corner; the warm glow behind it is centred on it. */
    private final JLabel logo;
    private final LogoGlow glow = new LogoGlow();
    private final FlatButton metronomeButton;
    private final FlatButton countInButton;
    private final FlatButton projectButton;
    private final FlatButton meterButton;
    private final JTextField bpm = new JTextField(3);
    private final JLabel clock = Ui.text("00:00.000", Theme.MONO_LG, Theme.TEXT);
    private final JLabel barBeat = Ui.text(tr("Ölçü 1.1"), Theme.MONO_SM, Theme.TEAL_LIGHT);
    private final Ui.Dot driverDot = new Ui.Dot(Theme.OUTLINE, 8);
    private final JLabel driverName = Ui.text(tr("Bağlı değil"), Theme.LABEL_SM, Theme.TEXT);
    private final JLabel driverInfo = Ui.text(tr("Aygıtlar ekranından bağlan"), Theme.MONO_SM, Theme.TEXT_MUTED);

    public TopBar(Studio studio, Consumer<String> showScreen) {
        super(new BorderLayout(0, 8));
        this.studio = studio;
        setBackground(Theme.SURFACE_LOW);
        setOpaque(true);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(0, 16, 8, 0)));
        // this bar is also the window's title bar: drag it to move, double-click to maximize
        guitarstudio.ui.widgets.WindowButtons.makeDraggable(this);

        // ---- row 1: logo, tabs, project ----
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 0));
        top.setOpaque(false);
        JPanel brand = Ui.flow(8);
        logo = new JLabel(new Glyph(Glyph.EQUALIZER, 20, Theme.ON_AMBER)) {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = Theme.smooth(g);
                g2.setColor(Theme.AMBER);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        logo.setPreferredSize(new Dimension(32, 32));
        logo.setHorizontalAlignment(JLabel.CENTER);
        brand.add(logo);
        // program name with the designer's signature under it
        JPanel name = Ui.column();
        // "Guitar" white + "Studio" amber, like on the intro and start screens
        JPanel title = new JPanel();
        title.setLayout(new javax.swing.BoxLayout(title, javax.swing.BoxLayout.X_AXIS));
        title.setOpaque(false);
        title.setAlignmentX(0f);
        title.add(Ui.text("Guitar", Theme.HEADLINE_MD, Theme.TEXT));
        title.add(Ui.text("Studio", Theme.HEADLINE_MD, Theme.AMBER_LIGHT));
        JLabel by = Ui.text("designed by Alperen Yozcu", Theme.font(java.awt.Font.PLAIN, 10), Theme.TEXT_MUTED);
        name.add(title);
        name.add(by);
        brand.add(name);
        top.add(brand);

        RoundPanel tabBox = group();
        String[][] screens = {{"record", tr("Kayıt")}, {"mixer", tr("Mikser")}, {"devices", tr("Aygıtlar")}, {"export", tr("Dışa aktar")}, {"effects", tr("Efektler")}, {"tuner", tr("Akort")}};
        for (String[] s : screens) {
            FlatButton b = new FlatButton(s[1], Theme.alpha(Theme.CONTAINER_HIGH, 0), Theme.TEXT_MUTED).radius(2).height(28);
            b.addActionListener(e -> showScreen.accept(s[0]));
            tabs.put(s[0], b);
            tabBox.add(b);
        }
        top.add(tabBox);

        projectButton = new FlatButton(tr("Proje"), Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                .icon(Glyph.FOLDER, 15, Theme.TEXT_MUTED).outline(Theme.LINE).height(26);
        projectButton.setFont(Theme.LABEL_SM);
        projectButton.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        projectButton.setToolTipText(tr("Yeni proje, aç, kaydet, klasörü aç"));
        projectButton.addActionListener(e -> projectMenu(projectButton));
        top.add(projectButton);
        // settings (keys, tone switching) on the right, above the driver
        settingsButton = new FlatButton("", Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                .icon(Glyph.SETTINGS, 20, Theme.TEXT_MUTED).outline(Theme.LINE).height(30);
        settingsButton.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        settingsButton.setToolTipText(tr("Ayarlar: kısayollar ve ton geçişleri"));
        settingsButton.addActionListener(e -> showScreen.accept("settings"));
        helpButton = new FlatButton("", Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                .icon(Glyph.HELP, 20, Theme.TEXT_MUTED).outline(Theme.LINE).height(30);
        helpButton.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        helpButton.setToolTipText(tr("Kullanım kılavuzu ve geliştirici bilgileri"));
        helpButton.addActionListener(e -> showScreen.accept("help"));
        JPanel row1 = new JPanel(new BorderLayout());
        row1.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        row1.add(top, BorderLayout.CENTER);
        // gear, then minimize / maximize / close in the corner (the window has no Windows title bar)
        JPanel corner = new JPanel(new BorderLayout(12, 0));
        corner.setOpaque(false);
        JPanel cornerButtons = Ui.flow(6);   // ? (guide) and the gear (settings)
        cornerButtons.add(helpButton);
        cornerButtons.add(settingsButton);
        javax.swing.JComponent gear = Ui.middle(cornerButtons);
        gear.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        corner.add(gear, BorderLayout.CENTER);
        windowButtons.setLayout(new BorderLayout());
        windowButtons.setOpaque(false);
        corner.add(windowButtons, BorderLayout.EAST);
        row1.add(corner, BorderLayout.EAST);
        add(row1, BorderLayout.NORTH);

        // ---- row 2: transport, clock & tempo, toggles | driver ----
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);

        RoundPanel transport = group();
        FlatButton toStart = iconButton(Glyph.TO_START, tr("Başa dön (Home)"));
        toStart.addActionListener(e -> studio.toStart());
        playButton = iconButton(Glyph.PLAY, tr("Çal / durdur (Boşluk)"));
        playButton.addActionListener(e -> studio.togglePlay());
        FlatButton stop = iconButton(Glyph.STOP, tr("Durdur"));
        stop.addActionListener(e -> studio.stop());
        recordButton = new FlatButton(tr("Kayıt"), Theme.RED, Color.WHITE).radius(2).icon(Glyph.RECORD, 16, Color.WHITE);
        recordButton.setToolTipText(tr("Kaydı başlat / durdur (R)"));
        recordButton.setPreferredSize(new Dimension(108, 32));
        recordButton.addActionListener(e -> studio.record());
        transport.add(toStart);
        transport.add(playButton);
        transport.add(stop);
        transport.add(recordButton);
        countdown.setFont(Theme.monoBold(20));
        countdown.setForeground(Theme.AMBER);
        countdown.setPreferredSize(new Dimension(26, 32));
        countdown.setToolTipText(tr("Sayım: kayda kalan vuruş"));
        transport.add(countdown);
        left.add(transport);

        RoundPanel timeBox = group();
        timeBox.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        ((FlowLayout) timeBox.getLayout()).setHgap(12);
        JPanel clockCol = Ui.column();
        clockCol.add(clock);
        clockCol.add(barBeat);
        timeBox.add(clockCol);
        JPanel sep = new JPanel();
        sep.setBackground(Theme.LINE);
        sep.setPreferredSize(new Dimension(1, 24));
        timeBox.add(sep);
        timeBox.add(bpmChip());
        meterButton = new FlatButton("4/4", Theme.CONTAINER, Theme.TEXT).outline(Theme.LINE).radius(2).height(28);
        meterButton.setFont(Theme.MONO_MD);
        meterButton.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        meterButton.setToolTipText(tr("Ölçü (vuruş sayısı)"));
        meterButton.addActionListener(e -> meterMenu());
        timeBox.add(meterButton);
        left.add(timeBox);

        JPanel toggles = Ui.flow(4);
        metronomeButton = chip(tr("Metronom"));
        metronomeButton.setToolTipText(tr("Çalarken ve kaydederken tık sesi"));
        metronomeButton.addActionListener(e -> { studio.project.metronome = !studio.project.metronome; refreshToggles(); });
        countInButton = chip(tr("Sayım"));
        countInButton.setToolTipText(tr("Kayıttan önce bir ölçü say"));
        countInButton.addActionListener(e -> { studio.project.countIn = !studio.project.countIn; refreshToggles(); });
        toggles.add(metronomeButton);
        toggles.add(countInButton);
        left.add(toggles);

        RoundPanel driver = group();
        driver.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        ((FlowLayout) driver.getLayout()).setHgap(8);
        JPanel driverCol = Ui.column();
        driverCol.add(driverName);
        driverCol.add(driverInfo);
        driver.add(driverDot);
        driver.add(driverCol);
        driver.setToolTipText(tr("Ses kartı: Aygıtlar ekranından değiştir"));
        driver.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        driver.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { showScreen.accept("devices"); }
        });

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.add(left, BorderLayout.WEST);
        bottom.add(Ui.middle(driver), BorderLayout.EAST);
        bottom.add(new guitarstudio.ui.widgets.HeaderWave(), BorderLayout.CENTER); // decorative wave in the empty middle
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 16));
        add(bottom, BorderLayout.CENTER);

        // the glow rises with the header wave the first time the bar is on screen
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) glow.start(this::repaint);
        });

        syncFromProject();
        studio.project.onChange(() -> javax.swing.SwingUtilities.invokeLater(this::syncFromProject));

        // the glow behind the logo rises with the header wave the first time the bar is on screen
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) glow.start(this::repaint);
        });
    }

    /** The bar's background, then the warm glow behind the logo (like on the intro screen). */
    @Override
    protected void paintComponent(java.awt.Graphics g) {
        super.paintComponent(g);
        java.awt.Point c = javax.swing.SwingUtilities.convertPoint(logo, logo.getWidth() / 2, logo.getHeight() / 2, this);
        glow.paint((java.awt.Graphics2D) g, c.x, c.y);
    }

    /**
     * The "sun" behind the logo: when the window opens it swells up, briefly brighter, then
     * settles to a calm glow that stays (no timer after that). Timed with HeaderWave.
     */
    private static final class LogoGlow {
        private static final int DELAY = 250, RISE = 650, SETTLE = 1500; // ms
        private long startNanos = -1;
        private double strength, radius;       // 0..1 of the alpha, px
        private javax.swing.Timer timer;

        void start(Runnable repaint) {
            if (startNanos >= 0) return;
            startNanos = System.nanoTime();
            timer = new javax.swing.Timer(16, e -> {
                double ms = (System.nanoTime() - startNanos) / 1e6 - DELAY;
                if (ms <= RISE) {
                    double t = Math.max(0, ms / RISE);
                    double k = 1 - Math.pow(1 - t, 3);
                    strength = 0.30 * k;
                    radius = 40 + 150 * k;
                } else {
                    double t = Math.min(1, (ms - RISE) / SETTLE);
                    double k = t * t * (3 - 2 * t);    // smooth step
                    strength = 0.30 - 0.15 * k;        // settles at 0.15
                    radius = 190 - 30 * k;             // and 160 px
                }
                repaint.run();
                if (ms >= RISE + SETTLE) timer.stop();
            });
            timer.start();
        }

        void paint(java.awt.Graphics2D g0, int cx, int cy) {
            if (strength <= 0 || radius <= 1) return;
            java.awt.Graphics2D g = (java.awt.Graphics2D) g0.create();
            float r = (float) radius;
            // a flat ellipse, so it fades out inside the bar instead of being cut at its edge
            g.translate(cx, cy);
            g.scale(1, 0.55);
            g.setPaint(new java.awt.RadialGradientPaint(0, 0, r, new float[]{0f, 0.45f, 1f},
                    new java.awt.Color[]{Theme.alpha(Theme.AMBER, (float) strength),
                            Theme.alpha(Theme.AMBER, (float) (strength * 0.35)), new java.awt.Color(0, 0, 0, 0)}));
            g.fillOval((int) -r, (int) -r, (int) (2 * r), (int) (2 * r));
            g.dispose();
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(this);
        if (w != null && windowButtons.getComponentCount() == 0) {
            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.add(new guitarstudio.ui.widgets.WindowButtons(w, 34), BorderLayout.NORTH);
            windowButtons.add(top, BorderLayout.CENTER);
        }
    }

    /** The "112 BPM" box: type a tempo (Enter), or turn the mouse wheel over it. */
    private JComponentBox bpmChip() {
        JComponentBox box = new JComponentBox();
        bpm.setFont(Theme.MONO_MD);
        bpm.setForeground(Theme.AMBER_LIGHT);
        bpm.setCaretColor(Theme.AMBER_LIGHT);
        bpm.setOpaque(false);
        bpm.setBorder(BorderFactory.createEmptyBorder());
        bpm.setHorizontalAlignment(JTextField.RIGHT);
        bpm.setToolTipText(tr("Tempo: yaz ve Enter'a bas, ya da üzerinde tekeri çevir"));
        bpm.addActionListener(e -> { applyBpm(); MainWindow.focusScreens(bpm); }); // keys work again right away
        bpm.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) { applyBpm(); }
        });
        java.awt.event.MouseWheelListener wheel = e -> {
            Project p = studio.project;
            p.bpm = Math.max(30, Math.min(300, Math.round(p.bpm) - (int) Math.signum(e.getPreciseWheelRotation())));
            p.changed();
        };
        bpm.addMouseWheelListener(wheel);
        box.addMouseWheelListener(wheel);
        box.add(bpm);
        box.add(Ui.text("BPM", Theme.LABEL_SM, Theme.TEXT_MUTED));
        return box;
    }

    /** Small rounded box with a border that holds the BPM field. */
    private static final class JComponentBox extends RoundPanel {
        JComponentBox() {
            super(new FlowLayout(FlowLayout.LEFT, 4, 0), Theme.CONTAINER, Theme.LINE, 2, 0);
            setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 8));
        }
    }

    private void applyBpm() {
        Project p = studio.project;
        try {
            double v = Double.parseDouble(bpm.getText().trim().replace(',', '.'));
            v = Math.max(30, Math.min(300, v));
            if (v != p.bpm) {
                p.bpm = v;
                p.changed();
            }
        } catch (NumberFormatException ignored) {
            // keep the old tempo
        }
        bpm.setText(bpmText(p.bpm));
    }

    private static String bpmText(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', guitarstudio.i18n.Lang.decimalMark());
    }

    private void meterMenu() {
        JPopupMenu m = new JPopupMenu();
        for (String s : new String[]{"2/4", "3/4", "4/4", "5/4", "6/8"}) {
            JMenuItem it = new JMenuItem(s);
            it.setFont(Theme.MONO_MD);
            it.addActionListener(e -> {
                studio.project.beatsPerBar = Integer.parseInt(s.substring(0, s.indexOf('/')));
                studio.project.changed();
            });
            m.add(it);
        }
        m.show(meterButton, 0, meterButton.getHeight() + 2);
    }

    private void syncFromProject() {
        Project p = studio.project;
        if (!bpm.isFocusOwner()) bpm.setText(bpmText(p.bpm));
        meterButton.setText(p.beatsPerBar + (p.beatsPerBar == 6 ? "/8" : "/4"));
        projectButton.setText(tr("Proje: {0}", p.name));
        refreshToggles();
        revalidate();
    }

    private void refreshToggles() {
        Project p = studio.project;
        styleChip(metronomeButton, p.metronome, p.metronome ? tr("Metronom açık") : tr("Metronom kapalı"), Glyph.TIMER);
        styleChip(countInButton, p.countIn, p.countIn ? tr("Sayım açık") : tr("Sayım kapalı"), p.countIn ? Glyph.BELL : Glyph.BELL_OFF);
    }

    private static FlatButton chip(String text) {
        FlatButton b = new FlatButton(text, Theme.CONTAINER, Theme.TEXT_MUTED).height(26);
        b.setFont(Theme.LABEL_SM);
        b.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        return b;
    }

    /** "On" chips are teal, "off" chips grey with an outline. */
    private static void styleChip(FlatButton b, boolean on, String text, char glyph) {
        b.setText(text);
        b.setColors(on ? Theme.TEAL : Theme.CONTAINER, on ? Theme.ON_TEAL : Theme.TEXT_MUTED);
        b.outline(on ? null : Theme.LINE);
        b.icon(glyph, 15, on ? Theme.ON_TEAL : Theme.TEXT_MUTED);
        b.revalidate();
    }

    public void setActiveTab(String id) {
        tabs.forEach((k, b) -> {
            boolean on = k.equals(id);
            b.setColors(on ? Theme.CONTAINER_HIGH : Theme.alpha(Theme.CONTAINER_HIGH, 0), on ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
            b.outline(on ? Theme.LINE : null);
        });
        boolean set = id.equals("settings");
        settingsButton.setColors(set ? Theme.CONTAINER_HIGH : Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED);
        settingsButton.icon(Glyph.SETTINGS, 20, set ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
        boolean help = id.equals("help");
        helpButton.setColors(help ? Theme.CONTAINER_HIGH : Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED);
        helpButton.icon(Glyph.HELP, 20, help ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
    }

    /** Refreshes the clock, button states and driver info (~30 times a second). */
    public void tick() {
        var e = studio.engine;
        Project p = studio.project;
        long pos = e.position();
        clock.setText(Theme.time(pos, p.sampleRate));
        double beats = pos / p.samplesPerBeat();
        barBeat.setText(e.isCountingIn() ? tr("Sayım...") : tr("Ölçü {0}.{1}", (long) beats / p.beatsPerBar + 1, (long) beats % p.beatsPerBar + 1));
        // count-in: beats left, e.g. 4 3 2 1 in 4/4; empty otherwise (the place stays, nothing jumps)
        countdown.setText(e.isCountingIn() ? String.valueOf((long) Math.ceil(e.countInLeft() / p.samplesPerBeat())) : "");
        boolean playing = e.isPlaying() && !e.isRecording();
        playButton.setIcon(new Glyph(playing ? Glyph.PAUSE : Glyph.PLAY, 18, playing ? Theme.AMBER_LIGHT : Theme.TEXT));
        if (e.isRecording()) {
            boolean blink = (System.currentTimeMillis() / 500) % 2 == 0 || !e.isCountingIn();
            recordButton.setText(e.isCountingIn() ? tr("Sayıyor") : tr("Kayıtta"));
            recordButton.setIcon(new Glyph(Glyph.RECORD, 16, blink ? Color.WHITE : Theme.RED));
        } else {
            recordButton.setText(tr("Kayıt"));
            recordButton.setIcon(new Glyph(Glyph.RECORD, 16, Color.WHITE));
        }
        if (e.isRunning()) {
            driverDot.setColor(Theme.GREEN);
            driverName.setText(e.driverName());
            double ms = (e.inputLatency() + e.outputLatency()) * 1000.0 / e.sampleRate();
            driverInfo.setText(String.format(java.util.Locale.ROOT, "%.1f", ms).replace('.', guitarstudio.i18n.Lang.decimalMark()) + " ms · " + khz(e.sampleRate()) + " kHz");
            driverInfo.setForeground(Theme.TEAL_LIGHT);
        } else {
            driverDot.setColor(Theme.OUTLINE);
            driverName.setText(tr("Bağlı değil"));
            String s = e.status();
            driverInfo.setText(s.length() > 34 ? s.substring(0, 33) + "…" : s);
            driverInfo.setToolTipText(s);
            driverInfo.setForeground(Theme.TEXT_MUTED);
        }
    }

    static String khz(double rate) {
        double k = rate / 1000.0;
        return k == Math.rint(k) ? String.valueOf((int) k) : String.format(java.util.Locale.ROOT, "%.1f", k).replace('.', guitarstudio.i18n.Lang.decimalMark());
    }

    private void projectMenu(Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem start = new JMenuItem(tr("Başlangıç ekranı..."));
        start.addActionListener(e -> studio.showStartScreen());
        JMenuItem free = new JMenuItem(tr("Projesiz çal"));
        free.addActionListener(e -> studio.freePlay());
        JMenuItem n = new JMenuItem(tr("Yeni proje..."));
        n.addActionListener(e -> studio.newProject());
        JMenuItem o = new JMenuItem(tr("Proje aç..."));
        o.addActionListener(e -> studio.openProject());
        JMenuItem s = new JMenuItem(studio.project.scratch ? tr("Projeye kaydet (Ctrl+S)") : tr("Kaydet (Ctrl+S)"));
        s.addActionListener(e -> studio.save());
        JMenuItem f = new JMenuItem(tr("Proje klasörünü aç"));
        f.addActionListener(e -> openFolder(studio));
        menu.add(start);
        menu.addSeparator();
        menu.add(n);
        menu.add(o);
        menu.add(free);
        menu.add(s);
        menu.addSeparator();
        menu.add(f);
        menu.show(anchor, 0, anchor.getHeight() + 2);
    }

    static void openFolder(Studio studio) {
        try {
            java.nio.file.Files.createDirectories(studio.project.folder.toPath());
            java.awt.Desktop.getDesktop().open(studio.project.folder);
        } catch (Exception ex) {
            studio.message(tr("Klasör açılamadı: {0}", ex.getMessage()));
        }
    }

    /** Dark rounded box with a line that groups buttons (tabs, transport). */
    private static RoundPanel group() {
        RoundPanel p = new RoundPanel(new FlowLayout(FlowLayout.LEFT, 4, 0), Theme.SURFACE_LOWEST, Theme.LINE, 4, 0);
        p.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        return p;
    }

    private static FlatButton iconButton(char glyph, String tip) {
        FlatButton b = new FlatButton("", Theme.CONTAINER_HIGH, Theme.TEXT).radius(2).icon(glyph, 18, Theme.TEXT);
        b.setToolTipText(tip);
        b.setPreferredSize(new Dimension(32, 32));
        return b;
    }
}

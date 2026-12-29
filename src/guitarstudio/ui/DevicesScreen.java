package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;

import guitarstudio.audio.AudioEngine;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.Meter;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Aygıtlar" screen: choose the sound card (an ASIO driver or any Windows sound device),
 * see the delay and check every input's level; recording timing, metronome volume and the
 * project folder on the right.
 */
public final class DevicesScreen extends JPanel {

    private final Studio studio;
    private final JComboBox<String> drivers = new JComboBox<>();
    private final List<AudioEngine.Device> deviceList = AudioEngine.devices();
    private final JComboBox<String> windowsBuffer = new JComboBox<>(new String[]{samples(128), samples(256), samples(512), samples(1024), samples(2048)});
    private final JPanel asioPart = Ui.column(), windowsPart = Ui.column();
    private final JComboBox<String> rates = new JComboBox<>();
    private final JComboBox<String> outputs = new JComboBox<>();
    private final JLabel cardTitle = Ui.text(tr("Ses kartı"), Theme.HEADLINE_LG, Theme.TEXT);
    private final JLabel badge = Ui.text(tr("Bağlı değil"), Theme.LABEL_SM, Theme.TEXT_MUTED);
    private final JLabel status = Ui.text(" ", Theme.BODY_SM, Theme.TEXT_MUTED);
    private final JLabel latencyBig = Ui.text("-- ms", Theme.DISPLAY, Theme.TEAL_LIGHT);
    private final JLabel latencyDetail = Ui.text(" ", Theme.MONO_SM, Theme.TEXT_MUTED);
    private final JPanel inputList = Ui.column();
    private final JLabel metronomePercent = Ui.text("", Theme.MONO_SM, Theme.AMBER_LIGHT);
    /** The ASIO driver's own window, shown inside the driver card above its button. */
    private final AsioPanelHost asioPanel = new AsioPanelHost(this::asioPanelMoved);
    private JComponent latencyBox, driverCardBox;
    private JPanel grid;
    private boolean updating;

    public static final String PREF_DRIVER = "driver";          // device id, e.g. "asio:ASIO4ALL v2" (older versions: just the name)
    public static final String PREF_WINDOWS_BUFFER = "windowsBuffer";

    public DevicesScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);
        // their lists open as windows of their own, so the native ASIO panel cannot cover them
        for (JComboBox<String> c : List.of(drivers, rates, outputs, windowsBuffer)) c.setLightWeightPopupEnabled(false);
        grid = new JPanel(new CardColumns());
        grid.setOpaque(false);
        grid.add(driverCard());
        grid.add(inputsCard());
        grid.add(recordingCard());
        // the design keeps the three cards at most 1360 px wide, centred
        JPanel centre = new JPanel(null) {
            @Override public void doLayout() {
                java.awt.Insets in = getInsets();
                int avail = getWidth() - in.left - in.right;
                int w = Math.min(avail, 1360);
                grid.setBounds(in.left + (avail - w) / 2, in.top, w, getHeight() - in.top - in.bottom);
            }
        };
        centre.setOpaque(false);
        centre.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        centre.add(grid);
        add(centre, BorderLayout.CENTER);

        studio.engine.onChange(() -> SwingUtilities.invokeLater(this::refresh));
        refresh();
    }

    // ---------------------------------------------------------------

    private JComponent driverCard() {
        JPanel top = Ui.column();
        JPanel head = Ui.border(8, 0);
        head.add(cardTitle, BorderLayout.CENTER);
        JComponent badgeBox = badgeBox();
        head.add(badgeBox, BorderLayout.EAST);
        head.setBorder(Ui.lineBelow(12));
        top.add(Ui.full(head));
        top.add(Ui.gap(12));

        for (AudioEngine.Device d : deviceList) drivers.addItem(d.label());
        if (deviceList.isEmpty()) drivers.addItem(tr("Ses aygıtı bulunamadı"));
        drivers.setSelectedIndex(Math.max(0, indexOf(savedDeviceId())));
        drivers.setToolTipText(tr("ASIO: en düşük gecikme. Windows: ASIO'su olmayan her ses kartı (daha fazla gecikme)."));
        drivers.addActionListener(e -> showDriverKind());
        top.add(Ui.field(tr("Sürücü"), drivers));
        top.add(Ui.gap(12));

        FlatButton connect = FlatButton.teal(tr("Bağlan"));
        connect.addActionListener(e -> connect());
        FlatButton disconnect = FlatButton.secondary(tr("Bağlantıyı kes"));
        disconnect.addActionListener(e -> studio.engine.close());
        JPanel row = new JPanel(new GridLayout(1, 2, 8, 0));
        row.setOpaque(false);
        row.add(connect);
        row.add(disconnect);
        top.add(Ui.full(row, 36));
        top.add(Ui.gap(6));
        top.add(Ui.left(status));
        top.add(Ui.gap(8));

        rates.setFont(Theme.MONO_MD);
        rates.addActionListener(e -> {
            if (updating || rates.getSelectedItem() == null) return;
            double r = Double.parseDouble(((String) rates.getSelectedItem()).replace(" Hz", "").replace(".", ""));
            studio.engine.setSampleRate(r);
        });
        top.add(Ui.field(tr("Örnekleme hızı"), rates));
        top.add(Ui.gap(12));

        RoundPanel big = new RoundPanel(null, Theme.SURFACE_LOWEST, Theme.LINE, 4, 16);
        big.setLayout(new javax.swing.BoxLayout(big, javax.swing.BoxLayout.Y_AXIS));
        big.add(Ui.text(tr("Gecikme (gidiş-dönüş)"), Theme.LABEL_SM, Theme.TEXT_MUTED));
        big.add(Ui.gap(4));
        big.add(latencyBig);
        big.add(Ui.gap(2));
        big.add(latencyDetail);
        top.add(Ui.full(big));
        latencyBox = big;

        // ASIO: the driver's own panel sets the buffer
        FlatButton panel = FlatButton.secondary(tr("ASIO panelini aç (tampon boyutu)"));
        panel.addActionListener(e -> {
            if (!studio.engine.isAsio()) studio.message(tr("Önce ASIO sürücüsüne bağlan."));
            else if (asioPanel.isOpen()) asioPanel.close();
            else asioPanel.open(studio.engine::openControlPanel,
                    () -> studio.message(tr("ASIO paneli programın içine alınamadı; kendi penceresinde açıldı.")));
        });
        asioPart.add(Ui.full(panel, 36));
        asioPart.add(Ui.gap(8));
        asioPart.add(Ui.left(Ui.note(tr("Gecikmeyi ASIO4ALL panelinden \"ASIO Buffer Size\" ile ayarla: 64-128 örnek çalarken gecikme hissettirmez. Cızırtı olursa bir kademe büyüt."), 300)));

        // Windows device: our own buffer choice
        int savedBuffer = java.util.prefs.Preferences.userNodeForPackage(DevicesScreen.class).getInt(PREF_WINDOWS_BUFFER, 256);
        windowsBuffer.setSelectedItem(samples(savedBuffer));
        studio.engine.setWindowsBlock(savedBuffer);
        windowsBuffer.addActionListener(e -> {
            if (updating) return;
            int n = Integer.parseInt(((String) windowsBuffer.getSelectedItem()).replaceAll("\\D", ""));
            java.util.prefs.Preferences.userNodeForPackage(DevicesScreen.class).putInt(PREF_WINDOWS_BUFFER, n);
            studio.engine.setWindowsBlock(n);
        });
        windowsPart.add(Ui.field(tr("Tampon"), windowsBuffer));
        windowsPart.add(Ui.gap(8));
        windowsPart.add(Ui.left(Ui.note(tr("Windows ses aygıtı (WASAPI): ASIO'su olmayan her kart çalışır, diğer programların sesi de kesilmez. ")
                + tr("Windows kendi tamponunu eklediği için gecikme ASIO'dan fazladır (30-45 ms). Gitarı bilgisayardan dinleyerek çalacaksan ASIO4ALL'ı seç."), 300)));

        JPanel bottom = Ui.column();
        bottom.setBorder(Ui.lineAbove(12));
        bottom.add(Ui.full(asioPart));
        bottom.add(Ui.full(windowsPart));
        showDriverKind();
        JComponent c = card(top, bottom);
        c.add(asioPanel, BorderLayout.CENTER);
        driverCardBox = c;
        return c;
    }

    private JComponent badgeBox() {
        RoundPanel box = new RoundPanel(new BorderLayout(), Theme.SURFACE_LOWEST, Theme.LINE, 2, 0);
        box.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        box.add(badge);
        JPanel holder = new JPanel(new java.awt.GridBagLayout());
        holder.setOpaque(false);
        holder.add(box);
        return holder;
    }

    /** ASIO panel button only for ASIO drivers, buffer choice only for Windows devices. */
    private void showDriverKind() {
        AudioEngine.Device d = selectedDevice();
        boolean asio = d == null || d.asio();
        asioPart.setVisible(asio);
        windowsPart.setVisible(!asio);
        cardTitle.setText(asio ? tr("Ses kartı (ASIO)") : tr("Ses kartı (Windows)"));
        revalidate();
        repaint();
    }

    private AudioEngine.Device selectedDevice() {
        int i = drivers.getSelectedIndex();
        return i >= 0 && i < deviceList.size() ? deviceList.get(i) : null;
    }

    private static String savedDeviceId() {
        String saved = java.util.prefs.Preferences.userNodeForPackage(DevicesScreen.class).get(PREF_DRIVER, "asio:ASIO4ALL v2");
        return saved.contains(":") ? saved : "asio:" + saved;
    }

    private int indexOf(String id) {
        for (int i = 0; i < deviceList.size(); i++) if (deviceList.get(i).id().equals(id)) return i;
        return -1;
    }

    private JComponent inputsCard() {
        JPanel top = Ui.column();
        JPanel head = Ui.column();
        head.add(Ui.text(tr("Girişler"), Theme.HEADLINE_LG, Theme.TEXT));
        head.add(Ui.gap(4));
        head.add(Ui.note(tr("Gitarı tak ve tel çal: hangi giriş oynuyorsa kanalın girişini o yap."), 300));
        head.setBorder(Ui.lineBelow(12));
        top.add(Ui.full(head));
        top.add(Ui.gap(12));
        JScrollPane sp = Ui.verticalScroll(inputList, null);
        JPanel middle = new JPanel(new BorderLayout());
        middle.setOpaque(false);
        middle.add(top, BorderLayout.NORTH);
        middle.add(sp, BorderLayout.CENTER);

        JPanel bottom = Ui.column();
        RoundPanel warn = new RoundPanel(new BorderLayout(8, 0), Theme.alpha(Theme.WARNING, 0.15f), Theme.alpha(Theme.WARNING, 0.5f), 4, 12);
        JLabel icon = new JLabel(new Glyph(Glyph.WARNING, 20, Theme.WARNING));
        icon.setVerticalAlignment(JLabel.TOP);
        warn.add(icon, BorderLayout.WEST);
        warn.add(Ui.text(Theme.wrap(tr("Kartta Inst / Hi-Z düğmesi varsa aç. Mikrofon açıkken hoparlörden dinleme, ses döner ve öter: kulaklık tak."), 260),
                Theme.BODY_SM, Theme.TEXT), BorderLayout.CENTER);
        bottom.add(Ui.full(warn));
        bottom.add(Ui.gap(12));
        outputs.addActionListener(e -> {
            if (updating || outputs.getSelectedIndex() < 0) return;
            studio.engine.setOutputPair(outputs.getSelectedIndex());
        });
        bottom.add(Ui.field(tr("Çıkış"), outputs));
        bottom.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        return card(middle, bottom);
    }

    private JComponent recordingCard() {
        JPanel top = Ui.column();
        JPanel head = Ui.column();
        head.add(Ui.text(tr("Kayıt zamanlaması"), Theme.HEADLINE_LG, Theme.TEXT));
        head.setBorder(Ui.lineBelow(12));
        top.add(Ui.full(head));
        top.add(Ui.gap(8));
        top.add(Ui.left(Ui.note(tr("Altlığa eşlik ederek kaydederken ses kartının gecikmesi kadar geç kalırsın. ")
                + tr("Program sürücünün bildirdiği gecikmeyi kayıttan otomatik siler. Kayıtlar hâlâ kaymış duyuluyorsa buradan ince ayar yap."), 300)));
        top.add(Ui.gap(12));
        JSpinner offset = new JSpinner(new SpinnerNumberModel(studio.project.latencyOffsetMs, -200.0, 200.0, 0.5));
        offset.setFont(Theme.MONO_MD);
        JComponent editor;
        offset.setUI(new javax.swing.plaf.basic.BasicSpinnerUI() {   // a plain number box like the design, no arrow buttons
            @Override protected java.awt.Component createNextButton() { return noButton(); }
            @Override protected java.awt.Component createPreviousButton() { return noButton(); }

            private java.awt.Component noButton() {
                JPanel p = new JPanel();
                p.setPreferredSize(new Dimension(0, 0));
                return p;
            }
        });
        offset.setBorder(new guitarstudio.ui.widgets.LineBorder(Theme.LINE, 4));
        offset.setToolTipText(tr("Yaz ya da üzerinde tekeri çevir (0,5 ms adım)"));
        java.awt.event.MouseWheelListener wheel = e -> {
            Object next = e.getPreciseWheelRotation() < 0 ? offset.getNextValue() : offset.getPreviousValue();
            if (next != null) offset.setValue(next);
        };
        offset.addMouseWheelListener(wheel);
        offset.addChangeListener(e -> studio.project.latencyOffsetMs = ((Number) offset.getValue()).doubleValue());
        editor = offset.getEditor();
        if (editor instanceof JSpinner.DefaultEditor) {
            javax.swing.JFormattedTextField tf = ((JSpinner.DefaultEditor) editor).getTextField();
            tf.setFont(Theme.MONO_MD);
            tf.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            tf.setHorizontalAlignment(JLabel.LEFT);
            tf.setBackground(Theme.SURFACE_LOWEST);
            tf.addMouseWheelListener(wheel);
        }
        top.add(Ui.field(tr("Ek düzeltme (ms)"), offset));
        top.add(Ui.gap(6));
        top.add(Ui.left(Ui.note(tr("Artı değer: kayıtlar daha erkene kayar. Eksi değer: daha geçe kayar."), 300)));
        top.add(Ui.gap(16));

        JPanel metro = Ui.column();
        metro.setBorder(Ui.lineAbove(12));
        metro.add(Ui.full(Ui.row(Ui.text(tr("Metronom"), Theme.HEADLINE_MD, Theme.TEXT), metronomePercent)));
        metro.add(Ui.gap(8));
        javax.swing.JSlider vol = new javax.swing.JSlider(0, 100, Math.round(studio.engine.metronome().volume * 100));
        vol.setOpaque(false);
        vol.setFocusable(false);
        metronomePercent.setText(tr("%{0}", vol.getValue()));
        vol.addChangeListener(e -> {
            studio.engine.metronome().volume = vol.getValue() / 100f;
            metronomePercent.setText(tr("%{0}", vol.getValue()));
        });
        metro.add(Ui.field(tr("Ses seviyesi"), vol));
        top.add(Ui.full(metro));

        JPanel bottom = Ui.column();
        bottom.setBorder(Ui.lineAbove(12));
        bottom.add(Ui.text(tr("Proje klasörü"), Theme.HEADLINE_MD, Theme.TEXT));
        bottom.add(Ui.gap(6));
        RoundPanel path = new RoundPanel(new BorderLayout(), Theme.SURFACE_LOWEST, Theme.LINE, 4, 12);
        JLabel folder = Ui.text("", Theme.MONO_SM, Theme.TEXT);
        path.add(folder);
        path.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        path.setToolTipText(tr("Tıkla: klasörü aç"));
        path.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { TopBar.openFolder(studio); }
        });
        Runnable showFolder = () -> {
            folder.setText(Theme.shortPath(studio.project.folder));
            folder.setToolTipText(studio.project.folder == null ? null : studio.project.folder.getAbsolutePath());
        };
        studio.project.onChange(() -> SwingUtilities.invokeLater(showFolder));
        showFolder.run();
        bottom.add(Ui.full(path));
        bottom.add(Ui.gap(6));
        bottom.add(Ui.left(Ui.note(tr("Tam yol için Proje menüsünden \"Proje klasörünü aç\"."), 300)));
        return card(top, bottom);
    }

    // ---------------------------------------------------------------

    /** Connects to the selected device. Returns false when there is nothing to connect to. */
    public boolean connect() {
        AudioEngine.Device d = selectedDevice();
        if (d == null) {
            studio.message(tr("Ses aygıtı bulunamadı. ASIO4ALL'ı kur (asio4all.org) veya Windows ses ayarlarına bak."));
            return false;
        }
        java.util.prefs.Preferences.userNodeForPackage(DevicesScreen.class).put(PREF_DRIVER, d.id());
        studio.engine.open(d.id());
        return true;
    }

    private void refresh() {
        updating = true;
        AudioEngine e = studio.engine;
        boolean running = e.isRunning();
        badge.setText(running ? tr("Bağlı") : tr("Bağlı değil"));
        badge.setForeground(running ? Theme.GREEN : Theme.TEXT_MUTED);
        String state = running ? "" : tr("Durum: {0}", e.status());
        if (e.lowQualityDevice()) {
            state += (state.isEmpty() ? "" : "<br>") + "<span style='color:#FFB4AB'>" + tr("Sürücü {0} Hz çalışıyor: büyük ihtimalle Bluetooth kulaklık seçili. ASIO panelini aç, Bluetooth/Hands-Free aygıtını kapat, ses kartını veya bilgisayarın ses girişini aç.", (int) e.sampleRate())
                    + "</span>";
        }
        status.setText(state.isEmpty() ? " " : Theme.wrap(state, 300));
        status.setVisible(!state.isEmpty());
        windowsBuffer.setSelectedItem(samples(e.windowsBlock()));

        rates.removeAllItems();
        if (running) {
            for (double r : e.supportedSampleRates()) rates.addItem(String.format("%d Hz", (int) r));
            rates.setSelectedItem(String.format("%d Hz", (int) e.sampleRate()));
            double inMs = e.inputLatency() * 1000.0 / e.sampleRate(), outMs = e.outputLatency() * 1000.0 / e.sampleRate();
            latencyBig.setText(fmt(inMs + outMs) + " ms");
            latencyDetail.setText(tr("{0} örnek tampon · {1} kHz", e.bufferSize(), TopBar.khz(e.sampleRate())));
            latencyDetail.setToolTipText(e.isAsio()
                    ? tr("Giriş {0} ms + çıkış {1} ms (sürücünün bildirdiği). Program ek gecikme eklemez.", fmt(inMs), fmt(outMs)) : tr("Giriş {0} ms + çıkış {1} ms (Windows ses aygıtı, WASAPI)", fmt(inMs), fmt(outMs)));
        } else {
            latencyBig.setText("-- ms");
            latencyDetail.setText(tr("Bağlı değil"));
            latencyDetail.setToolTipText(null);
        }

        outputs.removeAllItems();
        String[] outs = e.outputNames();
        if (e.isAsio()) {
            for (int i = 0; i + 1 < outs.length; i += 2) outputs.addItem(outs[i] + tr(" (Çıkış {0}-{1})", i + 1, i + 2));
        } else {
            for (String o : outs) outputs.addItem(o);       // Windows: every playback device
        }
        if (outputs.getItemCount() > 0) outputs.setSelectedIndex(Math.min(e.outputPair(), outputs.getItemCount() - 1));

        inputList.removeAll();
        String[] ins = e.inputNames();
        if (ins.length == 0) inputList.add(Ui.left(Ui.note(tr("Sürücüye bağlanınca girişler burada görünür."), 300)));
        for (int i = 0; i < ins.length; i++) {
            inputList.add(Ui.full(new InputRow(i, ins[i])));
            inputList.add(Ui.gap(8));
        }
        inputList.revalidate();
        inputList.repaint();
        updating = false;
    }

    /** One input: name, level in dB and a bar; the border turns teal while there is signal. */
    private final class InputRow extends RoundPanel {
        private final int channel;
        private final JLabel name;
        private final JLabel db = Ui.text("-∞ dB", Theme.MONO_SM, Theme.TEXT_MUTED);
        private float hold;
        private long holdTime;

        InputRow(int channel, String label) {
            super(new BorderLayout(0, 6), Theme.SURFACE_LOWEST, Theme.LINE, 4, 12);
            this.channel = channel;
            name = Ui.text(tr("Giriş {0}", channel + 1) + "  " + label, Theme.TITLE_SM, Theme.TEXT_MUTED);
            add(Ui.row(name, db), BorderLayout.NORTH);
            JComponent bar = new Meter(() -> studio.engine.inputMeter(channel), false, 8, 200).plain();
            add(bar, BorderLayout.CENTER);
        }

        void update() {
            float lvl = studio.engine.inputMeter(channel);
            long now = System.currentTimeMillis();
            if (lvl >= hold || now - holdTime > 1500) {
                hold = lvl;
                holdTime = now;
            }
            float d = Theme.toDb(hold);
            boolean signal = d > -50f;
            db.setText(hold >= 0.999f ? tr("KIRPIYOR") : Theme.db(d) + tr(" dB"));
            db.setForeground(hold >= 0.999f ? Theme.RED : signal ? Theme.GREEN : Theme.TEXT_MUTED);
            name.setForeground(signal ? Theme.TEXT : Theme.TEXT_MUTED);
            setLine(signal ? Theme.alpha(Theme.TEAL, 0.5f) : Theme.LINE);
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    public void tick() {
        for (java.awt.Component c : inputList.getComponents()) {
            if (c instanceof InputRow) ((InputRow) c).update();
        }
        inputList.repaint();
    }

    // ---- small layout helpers ----

    /** "256 örnek" / "256 samples" (the number is read back with replaceAll("\\D", "")). */
    private static String samples(int n) { return tr("{0} örnek", n); }

    private static String fmt(double v) { return guitarstudio.i18n.Lang.decimal(String.format(java.util.Locale.ROOT, "%.1f", v)); }

    /** The design's card: content at the top, a footer pushed to the bottom. */
    /** The ASIO panel came or went: make room (the latency box steps aside, the card may widen). */
    private void asioPanelMoved() {
        latencyBox.setVisible(!asioPanel.isOpen());
        grid.revalidate();
        grid.repaint();
    }

    /**
     * Three equal columns, like a 1x3 grid; only while the ASIO panel is inside the first
     * card, that card gets as wide as the panel needs and the other two share the rest.
     */
    private final class CardColumns implements java.awt.LayoutManager {
        private static final int GAP = 16;
        @Override public void addLayoutComponent(String name, java.awt.Component c) {}
        @Override public void removeLayoutComponent(java.awt.Component c) {}
        @Override public Dimension preferredLayoutSize(java.awt.Container p) { return new Dimension(900, 500); }
        @Override public Dimension minimumLayoutSize(java.awt.Container p) { return new Dimension(600, 300); }
        @Override public void layoutContainer(java.awt.Container p) {
            int n = p.getComponentCount();
            if (n == 0) return;
            int h = p.getHeight(), total = p.getWidth() - GAP * (n - 1);
            int first = total / n;
            if (asioPanel.isOpen() && driverCardBox != null) first = Math.max(first, Math.min(total - 2 * 260, driverCardBox.getPreferredSize().width));
            int rest = n > 1 ? (total - first) / (n - 1) : 0;
            int x = 0;
            for (int i = 0; i < n; i++) {
                int w = i == 0 ? first : rest;
                p.getComponent(i).setBounds(x, 0, w, h);
                x += w + GAP;
            }
        }
    }

    private static JComponent card(JComponent top, JComponent bottom) {
        RoundPanel c = RoundPanel.card(new BorderLayout(0, 16), 24);
        c.add(top, top instanceof JScrollPane || top.getLayout() instanceof BorderLayout ? BorderLayout.CENTER : BorderLayout.NORTH);
        c.add(bottom, BorderLayout.SOUTH);
        return c;
    }
}

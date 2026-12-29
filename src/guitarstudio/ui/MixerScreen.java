package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.vst.PluginScanner;
import guitarstudio.plugin.vst.VstPlugin;
import guitarstudio.ui.widgets.Fader;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.Knob;
import guitarstudio.ui.widgets.Meter;
import guitarstudio.ui.widgets.RoundPanel;

/** "Mikser" screen: one strip per track plus the master, and settings for the selected track. */
public final class MixerScreen extends JPanel {

    private final Studio studio;
    private final JPanel strips = new JPanel();
    private final JPanel side = new JPanel(new BorderLayout());

    public MixerScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);

        strips.setLayout(new BoxLayout(strips, BoxLayout.X_AXIS));
        strips.setBackground(Theme.SURFACE_LOWEST);
        strips.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        JScrollPane sp = new JScrollPane(strips, JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        sp.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE));
        sp.getViewport().setBackground(Theme.SURFACE_LOWEST);
        sp.getHorizontalScrollBar().setUnitIncrement(24);
        add(sp, BorderLayout.CENTER);

        side.setBackground(Theme.SURFACE_LOW);
        side.setOpaque(true);
        side.setPreferredSize(new Dimension(340, 400));
        side.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        add(side, BorderLayout.EAST);

        studio.project.onChange(() -> SwingUtilities.invokeLater(this::rebuild));
        studio.engine.onChange(() -> SwingUtilities.invokeLater(this::rebuild));
        studio.plugins.onChange(() -> SwingUtilities.invokeLater(this::rebuild));
        rebuild();
    }

    private void rebuild() {
        Project p = studio.project;
        strips.removeAll();
        Track[] ts = p.tracks();
        // the master always stands at the far left, the tracks follow it
        strips.add(masterStrip());
        strips.add(Box.createHorizontalStrut(20));
        for (int i = 0; i < ts.length; i++) {
            strips.add(strip(ts[i], i));
            strips.add(Box.createHorizontalStrut(12));
        }
        strips.add(addTrackCard()); // always right after the last strip
        strips.add(Box.createHorizontalGlue());
        strips.revalidate();
        strips.repaint();

        side.removeAll();
        side.add(selectedPanel(p.selected), BorderLayout.CENTER);
        side.revalidate();
        side.repaint();
    }

    /** A tall dashed card the size of a track strip: "+ Kanal ekle". */
    private JComponent addTrackCard() {
        JComponent card = new JComponent() {
            private boolean hover;
            {
                setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                setToolTipText(tr("Yeni kanal ekle"));
                addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mousePressed(java.awt.event.MouseEvent e) { studio.addTrack(); }
                    @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                    @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
                });
            }

            @Override protected void paintComponent(java.awt.Graphics g0) {
                java.awt.Graphics2D g = Theme.smooth(g0);
                int w = getWidth(), h = getHeight();
                g.setColor(hover ? Theme.CONTAINER : Theme.SURFACE_LOW);
                g.fillRoundRect(1, 1, w - 3, h - 3, 12, 12);
                g.setColor(hover ? Theme.AMBER : Theme.OUTLINE);
                g.setStroke(new java.awt.BasicStroke(1.5f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND, 1, new float[]{7, 6}, 0));
                g.drawRoundRect(1, 1, w - 3, h - 3, 12, 12);
                // a round "+" in the middle and the text under it
                int cx = w / 2, cy = h / 2 - 14;
                g.setStroke(new java.awt.BasicStroke(1.5f));
                g.setColor(hover ? Theme.AMBER : Theme.CONTAINER_HIGH);
                g.fillOval(cx - 24, cy - 24, 48, 48);
                g.setColor(hover ? Theme.ON_AMBER : Theme.TEXT);
                g.setStroke(new java.awt.BasicStroke(3f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                g.drawLine(cx - 10, cy, cx + 10, cy);
                g.drawLine(cx, cy - 10, cx, cy + 10);
                g.setFont(Theme.TITLE_SM);
                String t = tr("Kanal ekle");
                g.setColor(hover ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
                g.drawString(t, cx - g.getFontMetrics().stringWidth(t) / 2, cy + 50);
                g.dispose();
            }
        };
        card.setPreferredSize(new Dimension(176, 400));
        card.setMinimumSize(new Dimension(176, 300));
        card.setMaximumSize(new Dimension(176, Integer.MAX_VALUE));
        return card;
    }

    /** Fixed-width strip card; the middle (fader + meters) takes the free height. */
    private static RoundPanel stripCard(int width, Color fill, Color line) {
        RoundPanel s = new RoundPanel(new BorderLayout(0, 12), fill, line, 6, 12);
        s.setPreferredSize(new Dimension(width, 400));
        s.setMinimumSize(new Dimension(width, 300));
        s.setMaximumSize(new Dimension(width, Integer.MAX_VALUE));
        return s;
    }

    private static JComponent stripHead(String name, String sub, Color nameColor) {
        JPanel head = Ui.column();
        JLabel n = Ui.text(name, Theme.TITLE_SM, nameColor);
        n.setAlignmentX(CENTER_ALIGNMENT);
        n.setHorizontalAlignment(JLabel.CENTER);
        JLabel s = Ui.text(sub, Theme.BODY_SM, Theme.TEXT_MUTED);
        s.setAlignmentX(CENTER_ALIGNMENT);
        head.add(n);
        head.add(Ui.gap(2));
        head.add(s);
        head.setBorder(Ui.lineBelow(8));
        return head;
    }

    private JComponent strip(Track t, int index) {
        boolean selected = t == studio.project.selected;
        RoundPanel s = stripCard(176, Theme.CONTAINER, selected ? Theme.AMBER : Theme.LINE);
        Color light = Theme.trackLight(index);

        JPanel top = Ui.column();
        JComponent head = stripHead(t.name, t.input >= 0 ? tr("Giriş {0}", t.input + 1) : Ui.trackSource(studio, t).replace(tr(" · Dosya"), ""),
                selected ? Theme.AMBER_LIGHT : Theme.TEXT);
        head.setToolTipText(tr("Seç (çift tık: yeniden adlandır)"));
        head.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) studio.renameTrack(t); }
        });
        top.add(head);
        top.add(Ui.gap(12));
        JLabel panText = Ui.text(panLabel(t.pan.get()), Theme.MONO_SM, Theme.TEXT_MUTED);
        Knob pan = new Knob(t.pan, 40, () -> panText.setText(panLabel(t.pan.get()))).pointer(selected ? Theme.AMBER_LIGHT : light);
        pan.setAlignmentX(CENTER_ALIGNMENT);
        panText.setAlignmentX(CENTER_ALIGNMENT);
        top.add(pan);
        top.add(Ui.gap(4));
        top.add(panText);
        s.add(top, BorderLayout.NORTH);

        DbBox db = new DbBox(t.volume.get(), selected ? Theme.AMBER_LIGHT : Theme.TEXT);
        s.add(faderRow(new Fader(t.volume, 32, 300, () -> db.show(t.volume.get()))
                        .style(Theme.CONTAINER_HIGHEST, selected ? Theme.AMBER : Theme.OUTLINE, selected ? Theme.AMBER_LIGHT : Theme.TEXT, 28),
                new Meter(() -> t.meterL, true, 8, 300).color(t.input >= 0 ? Theme.GREEN : light),
                new Meter(() -> t.meterR, true, 8, 300).color(t.input >= 0 ? Theme.GREEN : light)), BorderLayout.CENTER);

        FlatButton mute = toggle(tr("Sustur"), t.muted, Theme.AMBER, Theme.ON_AMBER);
        mute.addActionListener(e -> { t.muted = !t.muted; studio.project.changed(); });
        FlatButton solo = toggle(tr("Solo"), t.solo, Theme.TEAL, Theme.ON_TEAL);
        solo.addActionListener(e -> { t.solo = !t.solo; studio.project.changed(); });
        FlatButton arm = toggle(t.armed ? tr("Kayda hazır") : tr("Hazır değil"), t.armed, Theme.RED, Color.WHITE);
        if (t.armed) arm.setFont(Theme.font(java.awt.Font.BOLD, 12));
        arm.setToolTipText(tr("Kayda hazırla (K)"));
        arm.addActionListener(e -> { t.armed = !t.armed; studio.project.changed(); });
        JPanel two = new JPanel(new GridLayout(1, 2, 4, 0));
        two.setOpaque(false);
        two.add(mute);
        two.add(solo);
        JPanel bottom = Ui.column();
        bottom.add(Ui.full(db, 28));
        bottom.add(Ui.gap(8));
        bottom.add(Ui.full(two, 26));
        bottom.add(Ui.gap(8));
        bottom.add(Ui.full(arm, 26));
        s.add(bottom, BorderLayout.SOUTH);

        MouseAdapter select = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (studio.project.selected != t) {
                    studio.project.selected = t;
                    studio.project.changed();
                }
            }
        };
        s.addMouseListener(select);
        head.addMouseListener(select);
        return s;
    }

    private JComponent masterStrip() {
        Project p = studio.project;
        RoundPanel s = stripCard(192, Theme.CONTAINER_HIGH, Theme.alpha(Theme.TEAL, 0.6f));
        s.add(stripHead(tr("Ana çıkış"), outputLabel(), Theme.TEAL_LIGHT), BorderLayout.NORTH);
        DbBox db = new DbBox(p.masterVolume.get(), Theme.TEAL_LIGHT);
        s.add(faderRow(new Fader(p.masterVolume, 36, 300, () -> db.show(p.masterVolume.get()))
                        .style(Theme.TEAL, Theme.TEAL_LIGHT, Theme.ON_TEAL, 32),
                new Meter(() -> p.masterMeterL, true, 10, 300),
                new Meter(() -> p.masterMeterR, true, 10, 300)), BorderLayout.CENTER);
        FlatButton mute = toggle(tr("Sustur"), p.masterMuted, Theme.AMBER, Theme.ON_AMBER);
        mute.setToolTipText(p.masterMuted ? tr("Ana çıkışın sesini aç") : tr("Ana çıkışın sesini kapat (canlı yayın da susar)"));
        mute.addActionListener(e -> { p.masterMuted = !p.masterMuted; p.changed(); });
        JPanel bottom = Ui.column();
        bottom.add(Ui.full(db, 28));
        bottom.add(Ui.gap(8));
        bottom.add(Ui.full(mute, 26));
        s.add(bottom, BorderLayout.SOUTH);
        return s;
    }

    /** Fader and the two meters side by side, filling the strip's height. */
    private static JComponent faderRow(Fader fader, Meter left, Meter right) {
        JPanel row = new JPanel(new java.awt.GridBagLayout());
        row.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.fill = java.awt.GridBagConstraints.VERTICAL;
        c.weighty = 1;
        c.insets = new java.awt.Insets(8, 0, 8, 16);
        row.add(fader, c);
        c.insets = new java.awt.Insets(8, 0, 8, 4);
        row.add(left, c);
        c.insets = new java.awt.Insets(8, 0, 8, 0);
        row.add(right, c);
        return row;
    }

    /** dB readout in a recessed box under the fader. */
    private static final class DbBox extends RoundPanel {
        private final JLabel label;

        DbBox(float value, Color color) {
            super(new BorderLayout(), Theme.SURFACE_LOWEST, Theme.LINE, 4, 0);
            setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
            label = Ui.text(Theme.db(value) + " dB", Theme.MONO_MD, color);
            label.setHorizontalAlignment(JLabel.CENTER);
            add(label);
        }

        void show(float db) { label.setText(Theme.db(db) + " dB"); }
    }

    private String outputLabel() {
        if (!studio.engine.isRunning()) return tr("Stereo Master");
        if (!studio.engine.isAsio()) return tr("Stereo · Windows");
        int pair = studio.engine.outputPair();
        return tr("Çıkış {0}-{1}", pair * 2 + 1, pair * 2 + 2);
    }

    // =====================================================================
    // Right panel: the selected track
    // =====================================================================

    private JComponent selectedPanel(Track t) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        if (t == null) {
            panel.add(Ui.text(tr("Kanal seçili değil"), Theme.BODY_MD, Theme.TEXT_MUTED), BorderLayout.NORTH);
            return panel;
        }
        JPanel col = Ui.column();
        JPanel head = Ui.column();
        head.add(Ui.text(t.name, Theme.HEADLINE_LG, Theme.TEXT));
        head.add(Ui.text(tr("Seçili kanal ayarları ve efekt zinciri"), Theme.BODY_SM, Theme.TEXT_MUTED));
        head.setBorder(Ui.lineBelow(12));
        col.add(Ui.full(head));
        col.add(Ui.gap(16));

        JTextField name = new JTextField(t.name);
        name.addActionListener(e -> { if (!name.getText().isBlank()) { t.name = name.getText().trim(); studio.project.changed(); } });
        name.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) {
                if (!name.getText().isBlank() && !name.getText().trim().equals(t.name)) { t.name = name.getText().trim(); studio.project.changed(); }
            }
        });
        col.add(Ui.field(tr("Ad"), name));
        col.add(Ui.gap(12));

        JComboBox<String> input = new JComboBox<>(studio.inputChoices());
        input.setSelectedIndex(Math.min(input.getItemCount() - 1, t.input + 1));
        input.addActionListener(e -> { t.input = input.getSelectedIndex() - 1; studio.project.changed(); });
        col.add(Ui.field(studio.engine.isRunning() && !studio.engine.isAsio() ? tr("Giriş (ses kartı kanalı)") : tr("Giriş (ASIO kanalı)"), input));
        col.add(Ui.gap(14));

        JCheckBox monitor = new JCheckBox(tr("Çalarken kendimi duyayım"), t.monitor);
        monitor.setOpaque(false);
        monitor.setFocusable(false);
        monitor.setFont(Theme.BODY_MD);
        monitor.setIconTextGap(8);
        monitor.setIcon(new guitarstudio.ui.widgets.CheckIcon(Theme.TEAL));
        monitor.setToolTipText(tr("Kayda hazırken girişi doğrudan kulaklığa gönderir (ses kartı tamponu kadar gecikme)"));
        monitor.addActionListener(e -> t.monitor = monitor.isSelected());
        col.add(Ui.left(monitor));
        col.add(Ui.gap(16));

        JPanel plugins = Ui.column();
        plugins.setBorder(Ui.lineAbove(12));
        plugins.add(Ui.full(pluginHeader(t)));
        plugins.add(Ui.gap(8));
        Plugin[] slots = t.plugins();
        for (int i = 0; i < slots.length; i++) {
            plugins.add(Ui.full(slots[i] == null ? emptySlot(t, i) : usedSlot(t, i, slots[i]), 36));
            plugins.add(Ui.gap(4));
        }
        plugins.add(Ui.gap(4));
        plugins.add(Ui.left(Ui.note(tr("Ses yukarıdan aşağı pluginlerden geçer. Kayıt duyduğun sesle (pluginlerle) alınır; temiz hâli de ayrıca saklanır."), 280)));
        col.add(Ui.full(plugins));

        JScrollPane sp = Ui.verticalScroll(col, Theme.SURFACE_LOW);
        panel.add(sp, BorderLayout.CENTER);

        FlatButton delete = FlatButton.secondary(tr("Kanalı sil"));
        delete.addActionListener(e -> studio.removeTrack(t));
        FlatButton add = FlatButton.primary(tr("+ Kanal ekle"));
        add.addActionListener(e -> studio.addTrack());
        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        buttons.setOpaque(false);
        buttons.add(delete);
        buttons.add(add);
        buttons.setBorder(Ui.lineAbove(12));
        buttons.setPreferredSize(new Dimension(10, 36 + 13));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    // =====================================================================
    // Plugin slots (like the FL Studio mixer: max 5 per track)
    // =====================================================================

    private JComponent pluginHeader(Track t) {
        JPanel titles = Ui.flow(6);
        titles.add(Ui.text(tr("Pluginler"), Theme.TITLE_SM, Theme.TEXT));
        titles.add(Ui.text(t.pluginCount() + "/" + Track.MAX_PLUGINS, Theme.MONO_SM, Theme.AMBER_LIGHT));
        FlatButton add = FlatButton.teal(tr("+ Plugin ekle")).height(26);
        add.setFont(Theme.font(java.awt.Font.BOLD, 12));
        add.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        add.setToolTipText(tr("Bilgisayardaki pluginler (Guitar Rig, BIAS FX...) ve programın kendi efektleri"));
        int free = t.firstFreeSlot();
        add.setEnabled(free >= 0);
        add.addActionListener(e -> { if (free >= 0) chooser(t, free).show(add, 0, add.getHeight() + 2); });
        JPanel centre = new JPanel(new java.awt.GridBagLayout()); // keeps the title vertically centred
        centre.setOpaque(false);
        centre.add(titles);
        return Ui.row(centre, add);
    }

    private JComponent emptySlot(Track t, int slot) {
        RoundPanel row = slotRow(slot, Theme.SURFACE_LOWEST, Theme.LINE);
        JLabel text = Ui.text(tr("+ Ekle"), Theme.LABEL_SM, Theme.TEXT_MUTED);
        row.add(text, BorderLayout.CENTER);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row.setToolTipText(tr("Bu slota plugin ekle"));
        row.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { row.setLine(Theme.OUTLINE); text.setForeground(Theme.TEXT); }
            @Override public void mouseExited(MouseEvent e) { row.setLine(Theme.LINE); text.setForeground(Theme.TEXT_MUTED); }
            @Override public void mousePressed(MouseEvent e) { chooser(t, slot).show(row, 0, row.getHeight() + 2); }
        });
        return row;
    }

    private JComponent usedSlot(Track t, int slot, Plugin p) {
        RoundPanel row = slotRow(slot, Theme.CONTAINER, Theme.alpha(Theme.AMBER, p.bypassed ? 0.25f : 0.6f));

        Ui.Dot power = new Ui.Dot(p.bypassed ? Theme.OUTLINE : Theme.GREEN, 8);
        power.setPreferredSize(new Dimension(16, 16));
        power.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        power.setToolTipText(p.bypassed ? tr("Kapalı (bypass). Açmak için tıkla") : tr("Açık. Kapatmak (bypass) için tıkla"));
        power.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { studio.toggleBypass(t, slot); }
        });

        JLabel name = Ui.text(p.name(), Theme.LABEL_LG, p.bypassed ? Theme.TEXT_MUTED : Theme.TEXT);
        name.setToolTipText((p instanceof VstPlugin ? ((VstPlugin) p).file().getAbsolutePath() : tr("Programın efekti"))
                + tr("  ·  tıkla: pencereyi aç  ·  sağ tık: taşı, kapat, çıkar"));
        name.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter open = new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) slotMenu(t, slot).show(e.getComponent(), e.getX(), e.getY());
                else studio.openPlugin(t, slot);
            }
        };
        name.addMouseListener(open);
        row.addMouseListener(open);
        JPanel center = Ui.border(8, 0);
        center.add(power, BorderLayout.WEST);
        center.add(name, BorderLayout.CENTER);
        row.add(center, BorderLayout.CENTER);

        FlatButton tune = new FlatButton("", Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED).icon(Glyph.TUNE, 16, Theme.TEXT_MUTED).height(24);
        tune.setBorder(BorderFactory.createEmptyBorder());
        tune.setPreferredSize(new Dimension(24, 24));
        tune.setToolTipText(tr("Pencereyi aç"));
        tune.addActionListener(e -> studio.openPlugin(t, slot));
        FlatButton remove = new FlatButton("", Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED).icon(Glyph.CLOSE, 16, Theme.TEXT_MUTED).height(24);
        remove.setBorder(BorderFactory.createEmptyBorder());
        remove.setPreferredSize(new Dimension(24, 24));
        remove.setToolTipText(tr("Slottan çıkar"));
        remove.addActionListener(e -> studio.removePlugin(t, slot));
        JPanel actions = Ui.flow(2);
        actions.add(tune);
        actions.add(remove);
        JPanel actionsBox = new JPanel(new java.awt.GridBagLayout());
        actionsBox.setOpaque(false);
        actionsBox.add(actions);
        row.add(actionsBox, BorderLayout.EAST);
        return row;
    }

    private static RoundPanel slotRow(int slot, Color fill, Color line) {
        RoundPanel row = new RoundPanel(new BorderLayout(8, 0), fill, line, 4, 0);
        row.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 6));
        JLabel n = Ui.text(String.valueOf(slot + 1), Theme.MONO_SM, Theme.TEXT_MUTED);
        n.setPreferredSize(new Dimension(10, 10));
        row.add(n, BorderLayout.WEST);
        return row;
    }

    /** Right-click menu of a used slot. */
    private JPopupMenu slotMenu(Track t, int slot) {
        JPopupMenu m = new JPopupMenu();
        Plugin p = t.plugins()[slot];
        m.add(item(tr("Pencereyi aç"), () -> studio.openPlugin(t, slot)));
        m.add(item(p != null && p.bypassed ? tr("Aç") : tr("Kapat (bypass)"), () -> studio.toggleBypass(t, slot)));
        JMenuItem up = item(tr("Yukarı taşı"), () -> studio.movePlugin(t, slot, -1));
        up.setEnabled(slot > 0);
        m.add(up);
        JMenuItem down = item(tr("Aşağı taşı"), () -> studio.movePlugin(t, slot, 1));
        down.setEnabled(slot < Track.MAX_PLUGINS - 1);
        m.add(down);
        m.addSeparator();
        m.add(item(tr("Slottan çıkar"), () -> studio.removePlugin(t, slot)));
        return m;
    }

    /** The small list that opens from "+ Plugin ekle" or an empty slot. */
    private JPopupMenu chooser(Track t, int slot) {
        JPopupMenu m = new JPopupMenu();
        java.util.List<guitarstudio.tone.ToneLibrary.Entry> tones = studio.tones.entries();
        m.add(header(tr("Tonlarım (Efektler ekranı)")));
        if (Studio.toneRack(t) != null) {
            m.add(disabled(tr("Bu kanalda zaten bir ton var: değiştirmek için tona tıkla")));
        } else if (tones.isEmpty()) {
            m.add(disabled(tr("Kayıtlı ton yok")));
        } else {
            javax.swing.JMenu sub = new javax.swing.JMenu(tr("Ton ekle"));
            ToneMenus.fill(sub, studio.tones, e -> tr(e.name()), e -> studio.loadTone(t, e.tone, slot));
            m.add(sub);
        }
        m.addSeparator();
        m.add(header(tr("Programın pluginleri")));
        for (BuiltIns.Entry e : BuiltIns.ALL) {
            JMenuItem it = item(e.name(), () -> studio.addBuiltIn(t, slot, e.id()));
            it.setToolTipText(e.description());
            m.add(it);
        }
        m.addSeparator();
        m.add(header(tr("Bilgisayardaki pluginler (VST)")));
        java.util.List<PluginScanner.Found> found = studio.plugins.found();
        if (studio.plugins.isScanning()) {
            m.add(disabled(tr("Taranıyor...")));
        } else if (found.isEmpty()) {
            m.add(disabled(tr("Bulunamadı: aşağıdan klasör ekle")));
        } else {
            for (PluginScanner.Found f : found) {
                JMenuItem it = item(f.name(), () -> studio.addVst(t, slot, f));
                it.setToolTipText(f.file().getAbsolutePath());
                m.add(it);
            }
        }
        m.addSeparator();
        m.add(item(tr("Plugin klasörü ekle..."), () -> {
            java.io.File dir = FileDialogs.pickFolder(this, tr("VST plugin klasörünü seç"), null, tr("Klasörü seç"));
            if (dir != null) {
                studio.plugins.addFolder(dir);
                studio.message(tr("Klasör eklendi, taranıyor: {0}", dir));
            }
        }));
        m.add(item(tr("Yeniden tara"), () -> { studio.plugins.scanAsync(); studio.message(tr("Pluginler taranıyor...")); }));
        return m;
    }

    private static JMenuItem item(String text, Runnable action) {
        JMenuItem it = new JMenuItem(text);
        it.addActionListener(e -> action.run());
        return it;
    }

    private static JMenuItem header(String text) {
        JMenuItem it = new JMenuItem(text);
        it.setFont(Theme.font(java.awt.Font.BOLD, 12));
        it.setEnabled(false);
        return it;
    }

    private static JMenuItem disabled(String text) {
        JMenuItem it = new JMenuItem(text);
        it.setEnabled(false);
        return it;
    }

    private static FlatButton toggle(String text, boolean on, Color onFill, Color onText) {
        FlatButton b = new FlatButton(text, on ? onFill : Theme.CONTAINER_HIGH, on ? onText : Theme.TEXT_MUTED).radius(2).height(26);
        b.setFont(Theme.LABEL_SM);
        b.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        if (!on) b.outline(Theme.LINE);
        return b;
    }

    static String panLabel(float v) {
        int r = Math.round(v);
        if (r == 0) return tr("Orta");
        return r < 0 ? tr("{0} sol", Math.abs(r)) : tr("{0} sağ", Math.abs(r));
    }

    public void tick() { strips.repaint(); }
}

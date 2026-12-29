package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import guitarstudio.i18n.Lang;
import guitarstudio.model.Track;
import guitarstudio.tone.ToneLibrary;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Ayarlar" screen (the gear at the top right):
 *  - Kısayollar: every action's key; "Değiştir" then press the new key.
 *  - Ton geçişleri: all tones on the left (folders, search), "Pedalım" on the right: the
 *    tones the next/previous keys and the Kayıt screen arrows step through, in order, and
 *    a key of their own for each tone (a USB foot switch that sends keys works too).
 */
public final class SettingsScreen extends JPanel {

    private final Studio studio;
    private final JPanel keysCol = Ui.column();
    private final JPanel tonesCol = Ui.column();
    private final JPanel libList = Ui.column(), pedalList = Ui.column(), stepsBox = Ui.column();
    private final javax.swing.JTextField toneSearch = new javax.swing.JTextField();
    private final JLabel pedalCount = Ui.text("", Theme.LABEL_SM, Theme.TEXT_MUTED);
    /** Folders opened in the tone list (all closed at first). */
    private final java.util.Set<String> openFolders = new java.util.HashSet<>();
    /** What waits for a key: an action id, or "tone:" + tone name; null = nothing. */
    private String capturing;

    public SettingsScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);

        // the tone card holds two lists side by side, so it gets the wider part
        JPanel grid = new JPanel(new Split(0.38, 24));
        grid.setOpaque(false);
        // left: shortcuts, the language right below them
        JPanel left = Ui.column();
        left.add(Ui.full(card(tr("Kısayollar"), tr("Değiştir'e bas, sonra yeni tuşa (veya Ctrl/Shift/Alt ile birlikte). Esc: vazgeç."), keysCol, Glyph.KEYBOARD)));
        left.add(Ui.gap(24));
        left.add(Ui.full(card(tr("Dil"), tr("Programın dili. Değiştirince GuitarStudio projeyi kaydedip yeniden açılır."), languageRow(), Glyph.LANGUAGE)));
        JPanel leftCell = new JPanel(new BorderLayout());
        leftCell.setOpaque(false);
        leftCell.add(left, BorderLayout.NORTH);
        grid.add(leftCell);
        grid.add(card(tr("Ton geçişleri"), tr("Soldaki tonlardan istediklerini Pedalım'a ekle. Kayıt ekranındaki oklar ve Sonraki / Önceki ton tuşları Pedalım'daki tonlar arasında sırayla geçer; ")
                + tr("her tona kendi tuşunu da verebilirsin. USB ayak pedalı tuş gönderiyorsa o tuşu ata."), tonesCol, Glyph.PEDAL));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(grid, BorderLayout.NORTH);
        // at most 1360 px wide and centred, like the Aygıtlar screen
        JPanel centre = new JPanel(null) {
            @Override public void doLayout() {
                java.awt.Insets in = getInsets();
                int avail = getWidth() - in.left - in.right, w = Math.min(avail, 1360);
                top.setBounds(in.left + (avail - w) / 2, in.top, w, Math.max(getHeight() - in.top - in.bottom, top.getPreferredSize().height));
            }
            @Override public Dimension getPreferredSize() {
                Dimension d = top.getPreferredSize();
                java.awt.Insets in = getInsets();
                return new Dimension(d.width + in.left + in.right, d.height + in.top + in.bottom);
            }
        };
        centre.setOpaque(false);
        centre.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        centre.add(top);
        add(Ui.verticalScroll(centre, Theme.SURFACE), BorderLayout.CENTER);

        buildToneLists();
        Shortcuts.onChange(this::fill);
        studio.tones.onChange(this::fill);
        // a plugin added to / removed from a track changes the end of the list
        studio.project.onChange(() -> SwingUtilities.invokeLater(this::fillPedal));
        // stop waiting for a key when the screen is left
        addComponentListener(new ComponentAdapter() {
            @Override public void componentHidden(ComponentEvent e) { stopCapture(); }
        });
        fill();
    }

    private JComponent card(String title, String note, JPanel body, char glyph) {
        RoundPanel c = RoundPanel.card(new BorderLayout(0, 12), 24);
        JPanel head = Ui.column();
        head.add(Ui.full(Ui.row(Ui.text(title, Theme.HEADLINE_LG, Theme.TEXT), new JLabel(new Glyph(glyph, 22, Theme.AMBER_LIGHT)))));
        head.add(Ui.gap(4));
        head.add(Ui.left(Ui.note(note, 560)));
        head.setBorder(Ui.lineBelow(12));
        c.add(head, BorderLayout.NORTH);
        c.add(body, BorderLayout.CENTER);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(c, BorderLayout.NORTH);
        return holder;
    }

    /** Türkçe / English: each written in its own language, the one in use is lit. */
    private JPanel languageRow() {
        JPanel row = Ui.flow(8);
        for (Lang.Language l : Lang.Language.values()) {
            boolean on = l == Lang.current();
            FlatButton b = (on ? FlatButton.teal(l.label) : FlatButton.secondary(l.label)).height(32);
            b.addActionListener(e -> changeLanguage(l));
            row.add(b);
        }
        return row;
    }

    private void changeLanguage(Lang.Language l) {
        if (l == Lang.current()) return;
        // asked in both languages: the person may not read the current one
        String text = l == Lang.Language.EN
                ? "GuitarStudio will restart in English. Your project is saved.\nGuitarStudio İngilizce olarak yeniden başlayacak. Projen kaydedilir."
                : "GuitarStudio Türkçe olarak yeniden başlayacak. Projen kaydedilir.\nGuitarStudio will restart in Turkish. Your project is saved.";
        String restart = l == Lang.Language.EN ? "Restart" : "Yeniden başlat";
        String cancel = l == Lang.Language.EN ? "Cancel" : "Vazgeç";
        int r = javax.swing.JOptionPane.showOptionDialog(this, text, l.label, javax.swing.JOptionPane.OK_CANCEL_OPTION,
                javax.swing.JOptionPane.QUESTION_MESSAGE, null, new Object[]{restart, cancel}, restart);
        if (r != 0) return;
        java.awt.Window w = SwingUtilities.getWindowAncestor(this);
        if (!(w instanceof MainWindow)) return;
        Lang.save(l);
        if (!((MainWindow) w).restart()) Lang.save(Lang.current()); // stayed (e.g. kept "Projesiz çal" open)
    }

    // ---- filling ----

    private void fill() {
        keysCol.removeAll();
        for (Shortcuts.Action a : Shortcuts.ACTIONS) {
            KeyStroke k = Shortcuts.get(a.id());
            boolean custom = !java.util.Objects.equals(k, a.defaultKey());
            keysCol.add(Ui.full(keyRow(a.label(), a.id(), Shortcuts.text(k), k != null,
                    () -> { Shortcuts.set(a.id(), null); studio.message(tr("{0}: kısayol kaldırıldı.", a.label())); },
                    custom ? () -> Shortcuts.reset(a.id()) : null), 40));
            keysCol.add(Ui.gap(6));
        }
        keysCol.add(Ui.full(fixedRow(tr("Yakınlaştır / uzaklaştır"), tr("Ctrl+Teker")), 40));
        keysCol.add(Ui.gap(12));
        FlatButton all = FlatButton.secondary(tr("Hepsini varsayılana döndür")).icon(Glyph.RESTORE, 16, Theme.TEXT_MUTED).height(32);
        all.addActionListener(e -> { Shortcuts.resetAll(); studio.message(tr("Kısayollar varsayılana döndü.")); });
        keysCol.add(Ui.left(all));

        fillLibrary();
        fillPedal();

        keysCol.revalidate();
        tonesCol.revalidate();
        repaint();
    }

    /** "Label   [key]   Değiştir  x  ↺" */
    private JComponent keyRow(String label, String id, String keyText, boolean hasKey, Runnable remove, Runnable reset) {
        RoundPanel row = new RoundPanel(new BorderLayout(10, 0), Theme.SURFACE_LOW, Theme.LINE, 4, 0);
        row.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 6));
        row.add(Ui.text(label, Theme.BODY_MD, Theme.TEXT), BorderLayout.CENTER);
        row.add(Ui.middle(actions(id, keyText, hasKey, remove, reset)), BorderLayout.EAST);
        return row;
    }

    private JComponent fixedRow(String label, String key) {
        RoundPanel row = new RoundPanel(new BorderLayout(10, 0), Theme.SURFACE_LOW, Theme.LINE, 4, 0);
        row.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        row.add(Ui.text(label, Theme.BODY_MD, Theme.TEXT_MUTED), BorderLayout.CENTER);
        JPanel east = Ui.flow(8);
        east.add(Ui.chip(key, Theme.MONO_SM, Theme.TEXT_MUTED));
        east.add(Ui.text(tr("sabit"), Theme.LABEL_SM, Theme.TEXT_MUTED));
        row.add(Ui.middle(east), BorderLayout.EAST);
        return row;
    }



    // ---- "Ton geçişleri": tones on the left, "Pedalım" on the right ----

    /** Builds the two lists once; fill() only refills them (so the search box keeps its text and focus). */
    private void buildToneLists() {
        JPanel lists = new JPanel(new GridLayout(1, 2, 16, 0));
        lists.setOpaque(false);

        JPanel left = Ui.column();
        left.add(Ui.full(Ui.row(Ui.text(tr("Tonlar"), Theme.TITLE_SM, Theme.TEXT), Ui.text(tr("+ ile Pedalım'a ekle"), Theme.LABEL_SM, Theme.TEXT_MUTED)), 24));
        left.add(Ui.gap(8));
        left.add(Ui.full(toneSearchBox(), 32));
        left.add(Ui.gap(10));
        left.add(Ui.full(libList));

        JPanel right = Ui.column();
        right.add(Ui.full(Ui.row(Ui.text(tr("Pedalım"), Theme.TITLE_SM, Theme.AMBER_LIGHT), pedalCount), 24));
        right.add(Ui.gap(8));
        right.add(Ui.full(pedalList));

        JPanel l = new JPanel(new BorderLayout());
        l.setOpaque(false);
        l.add(left, BorderLayout.NORTH);
        JPanel r = new JPanel(new BorderLayout());
        r.setOpaque(false);
        r.add(right, BorderLayout.NORTH);
        lists.add(l);
        lists.add(r);
        tonesCol.add(Ui.full(lists));
        tonesCol.add(Ui.gap(14));
        tonesCol.add(Ui.full(stepsBox));
    }

    /** Search box over the tone list; typing shows the matching tones with their folders open. */
    private JComponent toneSearchBox() {
        toneSearch.setFont(Theme.BODY_MD);
        toneSearch.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        toneSearch.setOpaque(false);
        toneSearch.setToolTipText(tr("Ton, banka ya da pedal adına göre ara (Esc: temizle)"));
        toneSearch.registerKeyboardAction(e -> toneSearch.setText(""), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_FOCUSED);
        RoundPanel box = new RoundPanel(new BorderLayout(6, 0), Theme.SURFACE_LOWEST, Theme.LINE, 4, 0);
        box.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
        box.add(new JLabel(new Glyph(Glyph.SEARCH, 18, Theme.TEXT_MUTED)), BorderLayout.WEST);
        JLabel placeholder = Ui.text(tr("Ton ara..."), Theme.BODY_MD, Theme.OUTLINE);
        JPanel layered = new JPanel(null) {
            @Override public void doLayout() {
                toneSearch.setBounds(0, 0, getWidth(), getHeight());
                placeholder.setBounds(4, 0, getWidth(), getHeight());
            }
            @Override public boolean isOptimizedDrawingEnabled() { return false; }
        };
        layered.setOpaque(false);
        layered.add(toneSearch);
        layered.add(placeholder);
        box.add(layered, BorderLayout.CENTER);
        toneSearch.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void changed() {
                placeholder.setVisible(toneSearch.getText().isEmpty());
                fillLibrary();
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
        });
        return box;
    }

    /** Left: every tone, folder by folder; folders are closed until clicked. */
    private void fillLibrary() {
        libList.removeAll();
        ToneLibrary lib = studio.tones;
        String q = toneSearch.getText().trim().toLowerCase(CASE);
        List<String> groups = new java.util.ArrayList<>(lib.folders());
        groups.add(""); // "Tonlarım": tones in no folder
        int shown = 0;
        for (String f : groups) {
            List<ToneLibrary.Entry> tones = lib.inFolder(f);
            if (f.isEmpty() && tones.isEmpty()) continue;
            List<ToneLibrary.Entry> hits = new java.util.ArrayList<>();
            for (ToneLibrary.Entry e : tones) if (q.isEmpty() || matches(e, f, q)) hits.add(e);
            if (!q.isEmpty() && hits.isEmpty()) continue;
            boolean open = !q.isEmpty() || openFolders.contains(f);
            libList.add(Ui.full(folderRow(f, tones, open), 30));
            libList.add(Ui.gap(4));
            if (!open) continue;
            for (ToneLibrary.Entry e : hits) {
                JPanel indent = new JPanel(new BorderLayout());
                indent.setOpaque(false);
                indent.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 0));
                indent.add(libraryRow(e));
                libList.add(Ui.full(indent, 34));
                libList.add(Ui.gap(4));
                shown++;
            }
        }
        if (lib.entries().isEmpty()) libList.add(Ui.left(Ui.note(tr("Kayıtlı ton yok: Efektler ekranında ton yaz ve kaydet."), 300)));
        else if (!q.isEmpty() && shown == 0) libList.add(Ui.left(Ui.note(tr("\"{0}\" ile eşleşen ton yok.", toneSearch.getText().trim()), 300)));
        libList.revalidate();
        libList.repaint();
    }

    private static final java.util.Locale CASE = Lang.english() ? java.util.Locale.ROOT : java.util.Locale.forLanguageTag("tr");

    private static boolean matches(ToneLibrary.Entry e, String folder, String q) {
        if (e.name().toLowerCase(CASE).contains(q) || tr(e.name()).toLowerCase(CASE).contains(q)) return true;
        if (bankName(folder).toLowerCase(CASE).contains(q)) return true;
        for (guitarstudio.tone.Tone.PedalState p : e.tone.pedals) {
            guitarstudio.plugin.builtin.BuiltIns.Pedal info = guitarstudio.plugin.builtin.BuiltIns.pedal(p.id());
            if (info != null && info.name().toLowerCase(CASE).contains(q)) return true;
        }
        return false;
    }

    private static String bankName(String folder) {
        return folder.isEmpty() ? tr("Tonlarım") : ToneLibrary.isFactoryBank(folder) ? tr(folder) : folder;
    }

    /** Folder header: arrow, icon, name, how many of its tones are on the pedal. Click opens / closes. */
    private JComponent folderRow(String folder, List<ToneLibrary.Entry> tones, boolean open) {
        long on = tones.stream().filter(t -> t.inSwitch).count();
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 8));
        JPanel west = Ui.flow(6);
        west.add(new JLabel(new Glyph(open ? Glyph.CHEVRON : Glyph.RIGHT, 18, Theme.TEXT_MUTED)));
        west.add(new JLabel(new Glyph(Glyph.FOLDER, 18, Theme.AMBER_LIGHT)));
        west.add(Ui.text(bankName(folder), Theme.TITLE_SM, Theme.TEXT));
        p.add(Ui.middle(west), BorderLayout.WEST);
        JPanel east = Ui.flow(6);
        east.add(Ui.text(tr("{0} / {1} pedalda", on, tones.size()), Theme.LABEL_SM, Theme.TEXT_MUTED));
        p.add(Ui.middle(east), BorderLayout.EAST);
        p.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        p.setToolTipText(tr("Tıkla: aç / kapat"));
        p.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent m) {
                if (!openFolders.remove(folder)) openFolders.add(folder);
                fillLibrary();
            }
        });
        return p;
    }

    /** A tone in the left list: name, its key, and "+" (or a tick when it is on the pedal already). */
    private JComponent libraryRow(ToneLibrary.Entry e) {
        RoundPanel row = new RoundPanel(new BorderLayout(8, 0), Theme.SURFACE_LOW, e.inSwitch ? Theme.alpha(Theme.AMBER, 0.35f) : Theme.LINE, 4, 0);
        row.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 4));
        JLabel name = new JLabel(tr(e.name())) {
            @Override public Dimension getMinimumSize() { return new Dimension(20, super.getMinimumSize().height); }
            @Override public Dimension getPreferredSize() { return new Dimension(20, super.getPreferredSize().height); }
        };
        name.setFont(Theme.BODY_MD);
        name.setForeground(e.inSwitch ? Theme.TEXT : Theme.TEXT_MUTED);
        row.add(name, BorderLayout.CENTER);
        JPanel east = Ui.flow(4);
        if (e.key != null) east.add(Ui.chip(Shortcuts.text(e.key), Theme.MONO_SM, Theme.TEXT_MUTED));
        FlatButton b = e.inSwitch
                ? FlatButton.teal(tr("Pedalda")).icon(Glyph.CHECK, 14, Theme.ON_TEAL).height(26)
                : FlatButton.secondary(tr("Ekle")).icon(Glyph.ADD, 14, Theme.AMBER_LIGHT).height(26);
        b.setFont(Theme.LABEL_SM);
        b.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 10));
        b.setFocusable(false);
        b.setToolTipText(e.inSwitch ? tr("Pedalım'dan çıkar") : tr("Pedalım'ın sonuna ekle"));
        b.addActionListener(a -> studio.tones.setInSwitch(e.name(), !e.inSwitch));
        east.add(b);
        row.add(Ui.middle(east), BorderLayout.EAST);
        return row;
    }

    /** Right: the pedal, in the order the keys step through it. */
    private void fillPedal() {
        pedalList.removeAll();
        List<ToneLibrary.Entry> list = studio.tones.switchList();
        pedalCount.setText(tr("{0} ton", list.size()));
        for (int i = 0; i < list.size(); i++) {
            pedalList.add(Ui.full(pedalRow(i, list.get(i), i > 0, i < list.size() - 1), 40));
            pedalList.add(Ui.gap(6));
        }
        // the VST plugins of the tone track come after the tones by themselves, one "tone" each
        Track tt = studio.toneTrack();
        int k = list.size();
        for (Object item : studio.switchItems(tt)) {
            if (!(item instanceof guitarstudio.plugin.Plugin p)) continue;
            pedalList.add(Ui.full(pluginRow(++k, p, tt), 40));
            pedalList.add(Ui.gap(6));
        }
        if (list.isEmpty() && k == 0) {
            RoundPanel empty = new RoundPanel(new BorderLayout(), Theme.SURFACE_LOWEST, Theme.LINE, 6, 14);
            empty.add(Ui.note(tr("Pedalın boş. Soldaki listeden tonlara \"Ekle\" de: oklar ve tuşlar onlar arasında geçer."), 300));
            pedalList.add(Ui.full(empty));
        }
        pedalList.revalidate();
        pedalList.repaint();

        stepsBox.removeAll();
        JPanel steps = Ui.flow(8);
        steps.add(Ui.text(tr("Sonraki ton"), Theme.BODY_SM, Theme.TEXT_MUTED));
        steps.add(Ui.chip(Shortcuts.text(Shortcuts.get("nextTone")), Theme.MONO_SM, Theme.TEXT));
        steps.add(Ui.hgap(8));
        steps.add(Ui.text(tr("Önceki ton"), Theme.BODY_SM, Theme.TEXT_MUTED));
        steps.add(Ui.chip(Shortcuts.text(Shortcuts.get("prevTone")), Theme.MONO_SM, Theme.TEXT));
        steps.add(Ui.hgap(8));
        steps.add(Ui.text(tr("(Kısayollar'dan değişir)"), Theme.LABEL_SM, Theme.TEXT_MUTED));
        stepsBox.add(Ui.left(steps));
        stepsBox.add(Ui.gap(10));
        FlatButton toEffects = FlatButton.teal(tr("Efektler ekranına git")).icon(Glyph.PEDAL, 16, Theme.ON_TEAL).height(32);
        toEffects.addActionListener(e -> studio.showScreen("effects"));
        stepsBox.add(Ui.left(toEffects));
        stepsBox.revalidate();
    }

    /** A VST plugin on the tone track: it is on the list by itself while it is on the track. */
    private JComponent pluginRow(int number, guitarstudio.plugin.Plugin p, Track t) {
        RoundPanel row = new RoundPanel(new BorderLayout(10, 0), Theme.SURFACE_LOWEST, Theme.alpha(Theme.TEAL, 0.4f), 4, 0);
        row.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        row.add(Ui.middle(Ui.text(String.format("%02d", number), Theme.MONO_SM, Theme.TEAL_LIGHT)), BorderLayout.WEST);
        row.add(Ui.text(p.name(), Theme.BODY_MD, Theme.TEXT), BorderLayout.CENTER);
        JLabel note = Ui.text(tr("plugin · {0}", t.name), Theme.LABEL_SM, Theme.TEXT_MUTED);
        row.add(note, BorderLayout.EAST);
        row.setToolTipText(tr("Kanaldaki VST plugin: tek bir ton gibi listede. Kanaldan kaldırınca listeden de çıkar."));
        return row;
    }

    /** "03  Blues crunch   [key] Değiştir x   ↑ ↓  🗑" */
    private JComponent pedalRow(int index, ToneLibrary.Entry e, boolean canUp, boolean canDown) {
        RoundPanel row = new RoundPanel(new BorderLayout(10, 0), Theme.SURFACE_LOW, Theme.alpha(Theme.AMBER, 0.35f), 4, 0);
        row.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 4));
        JPanel west = Ui.flow(8);
        west.add(Ui.text(String.format("%02d", index + 1), Theme.MONO_SM, Theme.AMBER));
        row.add(Ui.middle(west), BorderLayout.WEST);
        JLabel name = new JLabel(tr(e.name())) {
            @Override public Dimension getMinimumSize() { return new Dimension(20, super.getMinimumSize().height); }
            @Override public Dimension getPreferredSize() { return new Dimension(20, super.getPreferredSize().height); }
        };
        name.setFont(Theme.BODY_MD);
        name.setForeground(Theme.TEXT);
        name.setToolTipText(tr(e.name()) + " · " + bankName(e.folder));
        row.add(name, BorderLayout.CENTER);
        JPanel east = Ui.flow(2);
        east.add(actions("tone:" + e.name(), Shortcuts.text(e.key), e.key != null, () -> studio.tones.setKey(e.name(), null), null));
        east.add(Ui.hgap(4));
        east.add(icon(Glyph.UP, tr("Yukarı taşı"), canUp, () -> studio.tones.movePedal(e.name(), -1)));
        east.add(icon(Glyph.DOWN, tr("Aşağı taşı"), canDown, () -> studio.tones.movePedal(e.name(), 1)));
        east.add(icon(Glyph.DELETE, tr("Pedalım'dan çıkar"), true, () -> studio.tones.setInSwitch(e.name(), false)));
        row.add(Ui.middle(east), BorderLayout.EAST);
        return row;
    }

    /**
     * Two columns: the left one gets a share of the width (0.38), the right one the rest;
     * the height is the taller of the two.
     */
    private static final class Split implements java.awt.LayoutManager {
        private final double share;
        private final int gap;

        Split(double share, int gap) {
            this.share = share;
            this.gap = gap;
        }

        @Override public void addLayoutComponent(String name, java.awt.Component c) {}
        @Override public void removeLayoutComponent(java.awt.Component c) {}

        @Override public Dimension preferredLayoutSize(java.awt.Container p) {
            int h = 0;
            for (java.awt.Component c : p.getComponents()) h = Math.max(h, c.getPreferredSize().height);
            return new Dimension(900, h);
        }

        @Override public Dimension minimumLayoutSize(java.awt.Container p) { return new Dimension(600, 0); }

        @Override public void layoutContainer(java.awt.Container p) {
            int w = p.getWidth() - gap, h = p.getHeight();
            int left = (int) (w * share);
            if (p.getComponentCount() > 0) p.getComponent(0).setBounds(0, 0, left, h);
            if (p.getComponentCount() > 1) p.getComponent(1).setBounds(left + gap, 0, w - left, h);
        }
    }

    /** [key chip] Değiştir  x  (↺): shared by action and tone rows. */
    private JComponent actions(String id, String keyText, boolean hasKey, Runnable remove, Runnable reset) {
        boolean waiting = id.equals(capturing);
        JPanel p = Ui.flow(4);
        JComponent chip = waiting ? Ui.chip(tr("Tuşa bas..."), Theme.MONO_SM, Theme.AMBER_LIGHT) : Ui.chip(keyText, Theme.MONO_SM, hasKey ? Theme.TEXT : Theme.TEXT_MUTED);
        p.add(chip);
        FlatButton change = (waiting ? FlatButton.primary(tr("Vazgeç")) : FlatButton.secondary(tr("Değiştir"))).height(28);
        change.setFont(Theme.LABEL_SM);
        change.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        change.setFocusable(false);
        change.addActionListener(e -> {
            if (waiting) stopCapture();
            else startCapture(id);
        });
        p.add(change);
        p.add(icon(Glyph.CLOSE, tr("Kısayolu kaldır"), hasKey && !waiting, remove));
        if (reset != null) p.add(icon(Glyph.RESTORE, tr("Varsayılana döndür"), !waiting, reset));
        return p;
    }

    private static FlatButton icon(char glyph, String tip, boolean enabled, Runnable action) {
        FlatButton b = new FlatButton("", Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                .icon(glyph, 16, enabled ? Theme.TEXT_MUTED : Theme.alpha(Theme.TEXT_MUTED, 0.3f)).height(28);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setPreferredSize(new Dimension(26, 28));
        b.setFocusable(false);
        b.setToolTipText(tip);
        b.setEnabled(enabled);
        b.addActionListener(e -> action.run());
        return b;
    }

    // ---- waiting for a key ----

    private void startCapture(String id) {
        capturing = id;
        Shortcuts.capture = k -> SwingUtilities.invokeLater(() -> captured(id, k));
        fill();
    }

    private void stopCapture() {
        if (capturing == null) return;
        capturing = null;
        Shortcuts.capture = null;
        fill();
    }

    private void captured(String id, KeyStroke k) {
        if (!id.equals(capturing)) return;
        capturing = null;
        Shortcuts.capture = null;
        if (k.getKeyCode() == KeyEvent.VK_ESCAPE && k.getModifiers() == 0) {
            fill();
            return;
        }
        String text = Shortcuts.text(k);
        if (id.startsWith("tone:")) {
            String tone = id.substring(5);
            String action = Shortcuts.actionFor(k);
            if (action != null) {
                Shortcuts.set(action, null);
                studio.message(tr("{0} artık \"{1}\" tonunda; \"{2}\" kısayolu kaldırıldı.", text, tone, Shortcuts.action(action).label()));
            } else {
                studio.message(text + " → " + tone);
            }
            studio.tones.setKey(tone, k.toString());
        } else {
            for (ToneLibrary.Entry e : studio.tones.entries()) {
                if (k.toString().equals(e.key)) {
                    studio.tones.setKey(e.name(), null);
                    studio.message(tr("{0} tuşu \"{1}\" tonundan alındı.", text, tr(e.name())));
                }
            }
            String taken = Shortcuts.set(id, k);
            String label = Shortcuts.action(id).label();
            studio.message(label + ": " + text + (taken != null ? tr("  (\"{0}\" kısayolu kaldırıldı)", taken) : ""));
        }
        fill();
    }
}

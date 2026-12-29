package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import guitarstudio.model.Track;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.builtin.ToneRack;
import guitarstudio.tone.Tone;
import guitarstudio.tone.ToneLibrary;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Efektler" screen: build a tone from guitar pedals and save it.
 *
 * Left: the tone browser (ToneBrowser: banks, tone list, details); a click plays a tone on
 * the chosen track. Right: that
 * track's tone as a pedalboard, signal from left to right. Every change is heard at once
 * (the pedals are the ones playing); "Kaydet" writes the tone into the library, from where
 * it can be put on any track (Mikser "Plugin ekle", the Kayıt screen mixer) and switched
 * to with the arrows / keys like a multi-effects processor.
 */
public final class EffectsScreen extends JPanel {

    private final Studio studio;
    private final JComboBox<String> trackChoice = new JComboBox<>();
    private final JTextField toneName = new JTextField();
    private final JLabel state = Ui.text(" ", Theme.LABEL_SM, Theme.TEXT_MUTED);
    private final FlatButton powerButton = FlatButton.secondary(tr("Ton açık")).height(34);
    private final Pedalboard board = new Pedalboard();
    private final ToneBrowser browser;
    private boolean updatingTracks;

    public EffectsScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);
        browser = new ToneBrowser(studio.tones, () -> { ToneRack r = Studio.toneRack(target()); return r == null ? null : r.toneName(); }, browserActions());

        add(browser, BorderLayout.WEST);
        add(mainPanel(), BorderLayout.CENTER);

        studio.project.onChange(() -> SwingUtilities.invokeLater(this::rebuild));
        studio.tones.onChange(this::rebuild);
        rebuild();
    }

    // =====================================================================
    // left: the saved tones
    // =====================================================================

    private JPopupMenu folderMenu(String folder) {
        JPopupMenu m = new JPopupMenu();
        m.add(item(tr("Yeniden adlandır..."), () -> {
            String n = ask(tr("Klasörün yeni adı:"), folder);
            if (n == null || n.equals(folder)) return;
            if (!studio.tones.renameFolder(folder, n)) studio.message(tr("\"{0}\" adında bir klasör zaten var.", n));
        }));
        m.addSeparator();
        m.add(item(tr("Klasörü sil (tonlar kalır)"), () -> {
            int r = JOptionPane.showConfirmDialog(this, tr("\"{0}\" klasörü silinsin mi?\nİçindeki tonlar silinmez, klasörsüz olarak listede kalır.", folder),
                    tr("Klasörü sil"), JOptionPane.OK_CANCEL_OPTION);
            if (r == JOptionPane.OK_OPTION) studio.tones.deleteFolder(folder);
        }));
        return m;
    }

    /** Asks for a folder name and creates it; with a tone name the tone is moved into it. */
    private void newFolder(String toneName) {
        String n = ask(tr("Yeni klasörün adı:"), tr(""));
        if (n == null) return;
        if (toneName != null) {
            studio.tones.setFolder(toneName, n);
        } else if (!studio.tones.addFolder(n)) {
            studio.message(tr("\"{0}\" adında bir klasör zaten var.", n));
        }
    }

    private JPopupMenu libraryMenu(ToneLibrary.Entry e) {
        JPopupMenu m = new JPopupMenu();
        m.add(item(tr("Seçili kanalda çal"), () -> play(e)));
        m.add(item(tr("Yeniden adlandır..."), () -> {
            String n = ask(tr("Tonun yeni adı:"), tr(e.name()));
            if (n == null || n.equals(e.name()) || n.equals(tr(e.name()))) return;
            if (studio.tones.find(n) != null) {
                studio.message(tr("\"{0}\" adında bir ton zaten var.", n));
                return;
            }
            for (Track t : studio.project.tracks()) {
                ToneRack r = Studio.toneRack(t);
                if (r != null && r.toneName().equals(e.name())) r.rename(n);
            }
            studio.tones.rename(e.name(), n);
            studio.project.changed();
        }));
        // move into a folder
        javax.swing.JMenu move = new javax.swing.JMenu(tr("Klasöre taşı"));
        for (String f : studio.tones.folders()) {
            JMenuItem it = item(f, () -> studio.tones.setFolder(e.name(), f));
            it.setEnabled(!f.equals(e.folder));
            move.add(it);
        }
        if (!studio.tones.folders().isEmpty()) move.addSeparator();
        move.add(item(tr("Yeni klasör..."), () -> newFolder(e.name())));
        m.add(move);
        if (!e.folder.isEmpty()) m.add(item(tr("Klasörden çıkar"), () -> studio.tones.setFolder(e.name(), tr(""))));
        m.addSeparator();
        m.add(item(tr("Yukarı taşı (sıra)"), () -> studio.tones.move(e.name(), -1)));
        m.add(item(tr("Aşağı taşı (sıra)"), () -> studio.tones.move(e.name(), 1)));
        m.addSeparator();
        m.add(item(tr("Sil"), () -> {
            int r = JOptionPane.showConfirmDialog(this, tr("\"{0}\" tonu listeden silinsin mi?\n(Kanallarda çalan kopyası kalır.)", tr(e.name())),
                    tr("Tonu sil"), JOptionPane.OK_CANCEL_OPTION);
            if (r == JOptionPane.OK_OPTION) studio.tones.delete(e.name());
        }));
        return m;
    }

    private ToneBrowser.Actions browserActions() {
        return new ToneBrowser.Actions() {
            @Override public void play(ToneLibrary.Entry e) { EffectsScreen.this.play(e); }
            @Override public JPopupMenu toneMenu(ToneLibrary.Entry e) { return libraryMenu(e); }
            @Override public JPopupMenu folderMenu(String folder) { return EffectsScreen.this.folderMenu(folder); }
            @Override public void newTone() { EffectsScreen.this.newTone(); }
            @Override public void newFolder() { EffectsScreen.this.newFolder(null); }
            @Override public void restoreFactory() {
                int n = studio.tones.restoreFactory();
                studio.message(n == 0 ? tr("Hazır tonların hepsi zaten listede.") : tr("{0} hazır ton geri getirildi.", n));
            }
        };
    }

    private void play(ToneLibrary.Entry e) {
        Track t = target();
        if (t == null) {
            studio.message(tr("Önce bir kanal ekle."));
            return;
        }
        ToneRack r = Studio.toneRack(t);
        if (r != null && r.modified && !r.toneName().equals(e.name())) {
            int a = JOptionPane.showConfirmDialog(this, tr("\"{0}\" tonundaki değişiklikler kaydedilmedi. Yine de geçilsin mi?", tr(r.toneName())),
                    tr("Kaydedilmemiş değişiklik"), JOptionPane.OK_CANCEL_OPTION);
            if (a != JOptionPane.OK_OPTION) return;
        }
        browser.show(e.name());
        studio.selectTone(t, e);
        browser.refresh();
    }

    private void newTone() {
        Track t = target();
        if (t == null) {
            studio.message(tr("Önce bir kanal ekle."));
            return;
        }
        String name = studio.tones.freeName(tr("Yeni ton"));
        Tone starter = new Tone(name, List.of(
                new Tone.PedalState("noisegate", false, java.util.Map.of()),
                new Tone.PedalState("amp", false, java.util.Map.of()),
                new Tone.PedalState("cab", false, java.util.Map.of())));
        ToneRack r = studio.loadTone(t, starter);
        if (r != null) {
            r.modified = true;
            studio.message(tr("Yeni ton başladı: pedal ekle, düğmeleri çevir, sonra Kaydet."));
            rebuild();
        }
    }

    // =====================================================================
    // right: header and pedalboard
    // =====================================================================

    private JComponent mainPanel() {
        JPanel main = new JPanel(new BorderLayout(0, 16));
        main.setOpaque(false);
        main.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));

        JPanel head = Ui.column();
        JPanel titles = Ui.column();
        titles.add(Ui.left(Ui.text(tr("Efektler"), Theme.HEADLINE_LG, Theme.TEXT)));
        titles.add(Ui.gap(4));
        titles.add(Ui.left(Ui.text(tr("Pedallardan ton yaz ve kaydet. Kaydettiğin tonlar arasında Kayıt ekranındaki oklarla ya da kısayollarla geçersin."),
                Theme.BODY_MD, Theme.TEXT_MUTED)));
        head.add(Ui.full(titles));
        head.add(Ui.gap(16));

        // track, name, save
        trackChoice.addActionListener(e -> {
            if (updatingTracks) return;
            int i = trackChoice.getSelectedIndex();
            Track[] ts = studio.project.tracks();
            if (i >= 0 && i < ts.length && studio.project.selected != ts[i]) {
                studio.project.selected = ts[i];
                studio.project.changed();
            }
        });
        trackChoice.setPreferredSize(new Dimension(200, 34));
        toneName.setFont(Theme.TITLE_SM);
        toneName.setBorder(Theme.field(6, 10));
        toneName.setToolTipText(tr("Tonun adı (Kaydet'e basınca bu adla kaydedilir)"));
        toneName.addActionListener(e -> { save(false); MainWindow.focusScreens(toneName); });
        FlatButton save = FlatButton.primary(tr("Kaydet")).icon(Glyph.SAVE, 16, Theme.ON_AMBER).height(34);
        save.setToolTipText(tr("Bu adla Tonlarım'a kaydet (aynı adda ton varsa üstüne yazar)"));
        save.addActionListener(e -> save(false));
        FlatButton saveNew = FlatButton.secondary(tr("Yeni olarak kaydet")).height(34);
        saveNew.setToolTipText(tr("Kopya olarak kaydet: eskisi kalır"));
        saveNew.addActionListener(e -> save(true));
        powerButton.setToolTipText(tr("Tonun tamamını kapat / aç (bypass)"));
        powerButton.addActionListener(e -> {
            ToneRack r = Studio.toneRack(target());
            if (r == null) return;
            r.bypassed = !r.bypassed;
            studio.project.changed();
        });

        JPanel row = new JPanel(new java.awt.GridBagLayout());
        row.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.insets = new java.awt.Insets(0, 0, 0, 8);
        c.anchor = java.awt.GridBagConstraints.WEST;
        row.add(fieldLabel(tr("Kanal")), c);
        row.add(trackChoice, c);
        c.insets = new java.awt.Insets(0, 8, 0, 8);
        row.add(fieldLabel(tr("Ton adı")), c);
        c.insets = new java.awt.Insets(0, 0, 0, 8);
        c.weightx = 1;
        c.fill = java.awt.GridBagConstraints.HORIZONTAL;
        row.add(toneName, c);
        // second line: the buttons (one line was too tight for the name next to the browser)
        JPanel buttons = Ui.flow(8);
        buttons.add(save);
        buttons.add(saveNew);
        buttons.add(powerButton);
        FlatButton clear = FlatButton.secondary(tr("Temizle")).icon(Glyph.CLOSE, 16, Theme.TEXT_MUTED).height(34);
        clear.setToolTipText(tr("Tonu kanaldan kaldır: gitar temiz (efektsiz) çalar. Ton Tonlarım'da kalır."));
        clear.addActionListener(e -> studio.clearTone(target()));
        buttons.add(clear);
        head.add(Ui.full(row, 34));
        head.add(Ui.gap(8));
        head.add(Ui.full(buttons, 34));
        head.add(Ui.gap(6));
        head.add(Ui.left(state));
        main.add(head, BorderLayout.NORTH);

        JScrollPane sp = new JScrollPane(board, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        sp.setBorder(BorderFactory.createLineBorder(Theme.LINE));
        sp.getViewport().setBackground(board.getBackground());
        sp.getHorizontalScrollBar().setUnitIncrement(24);
        main.add(sp, BorderLayout.CENTER);
        main.add(Ui.left(Ui.text(tr("Ses soldan sağa, kablolar boyunca akar: girişten ilk pedala, oradan sonrakine. Düğme: sürükle veya teker · çift tık: varsayılan · ayak düğmesi: aç/kapat."),
                Theme.LABEL_SM, Theme.TEXT_MUTED)), BorderLayout.SOUTH);
        return main;
    }

    private static JLabel fieldLabel(String s) { return Ui.text(s, Theme.LABEL_SM, Theme.TEXT_MUTED); }

    /** The track whose tone is shown: the selected track (or the first). */
    private Track target() {
        Track t = studio.project.selected;
        if (t != null) return t;
        Track[] ts = studio.project.tracks();
        return ts.length > 0 ? ts[0] : null;
    }

    private void save(boolean asNew) {
        ToneRack r = Studio.toneRack(target());
        if (r == null) {
            studio.message(tr("Kaydedilecek ton yok: önce soldan bir ton seç veya \"Yeni ton\"."));
            return;
        }
        String name = toneName.getText().trim();
        if (name.isEmpty() || name.equals(tr(r.toneName()))) name = r.toneName(); // the field shows the name translated
        ToneLibrary.Entry existing = studio.tones.find(r.toneName());
        String folder = null; // null = keep the folder of the tone being overwritten
        if (asNew || existing == null || !name.equals(r.toneName())) {
            // a new tone in the library: ask for its name and folder
            String[] answer = askSave(asNew ? studio.tones.freeName(name) : name,
                    existing == null ? "" : existing.folder, asNew ? tr("Yeni olarak kaydet") : tr("Tonu kaydet"));
            if (answer == null) return;
            name = answer[0];
            folder = answer[1];
            if (studio.tones.find(name) != null && (asNew || !name.equals(r.toneName()))) {
                int a = JOptionPane.showConfirmDialog(this, tr("\"{0}\" adında bir ton var. Üstüne yazılsın mı?", tr(name)),
                        tr("Tonu kaydet"), JOptionPane.OK_CANCEL_OPTION);
                if (a != JOptionPane.OK_OPTION) return;
            }
        }
        r.rename(name);
        studio.tones.put(r.toTone(), folder);
        r.modified = false;
        ToneLibrary.Entry saved = studio.tones.find(name);
        String where = saved == null || saved.folder.isEmpty() ? "" : tr(" · klasör: {0}", saved.folder);
        studio.message(tr("Ton kaydedildi: {0} ({1})", tr(name), String.format("%02d", studio.tones.number(name))) + where);
        toneName.setText(tr(name));
        studio.project.changed();
        studio.saveQuietly();
    }

    /**
     * The "Tonu kaydet" dialog: name and folder. The folder list is editable: typing a new
     * name creates that folder. Returns {name, folder} ("" = no folder) or null when cancelled.
     */
    private String[] askSave(String name, String folder, String title) {
        JTextField nameField = new JTextField(name, 22);
        nameField.setFont(Theme.TITLE_SM);
        nameField.setBorder(Theme.field(6, 10));
        String none = tr("Klasörsüz (Tonlarım)");
        JComboBox<String> folderBox = new JComboBox<>();
        folderBox.addItem(none);
        for (String f : studio.tones.folders()) folderBox.addItem(f);
        folderBox.setEditable(true);
        folderBox.setSelectedItem(folder.isEmpty() ? none : folder);
        folderBox.setPreferredSize(new Dimension(260, 34));
        JPanel form = Ui.column();
        form.add(Ui.full(Ui.field(tr("Ton adı"), nameField)));
        form.add(Ui.gap(12));
        form.add(Ui.full(Ui.field(tr("Klasör (yeni bir ad yazarsan klasör oluşur)"), folderBox)));
        SwingUtilities.invokeLater(() -> { nameField.requestFocusInWindow(); nameField.selectAll(); });
        int r = JOptionPane.showConfirmDialog(this, form, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return null;
        String n = nameField.getText().trim();
        if (n.isEmpty()) n = name;
        Object sel = folderBox.getEditor().getItem();
        String f = sel == null ? "" : sel.toString().trim();
        if (f.equals(none)) f = "";
        return new String[]{n, f};
    }

    private void changed(ToneRack r) {
        r.modified = true;
        updateState(r);
    }

    private static String bankName(String folder) {
        return folder.isEmpty() ? tr("Tonlarım") : ToneLibrary.isFactoryBank(folder) ? tr(folder) : folder;
    }

    private void updateState(ToneRack r) {
        if (r == null) {
            state.setText(tr("Bu kanalda ton yok."));
            state.setForeground(Theme.TEXT_MUTED);
            return;
        }
        boolean saved = studio.tones.find(r.toneName()) != null;
        state.setText(r.modified ? tr("● Kaydedilmemiş değişiklik var") : saved ? tr("Kayıtlı: {0} bankasında, {1} numara", bankName(studio.tones.find(r.toneName()).folder), String.format("%02d", studio.tones.number(r.toneName()))) : tr("Tonlarım'da değil: Kaydet'e bas"));
        state.setForeground(r.modified || !saved ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
    }

    // ---- rebuild after changes ----

    private void rebuild() {
        Track[] ts = studio.project.tracks();
        Track t = target();
        updatingTracks = true;
        trackChoice.removeAllItems();
        for (Track x : ts) trackChoice.addItem(x.name);
        int idx = Arrays.asList(ts).indexOf(t);
        if (idx >= 0) trackChoice.setSelectedIndex(idx);
        updatingTracks = false;

        ToneRack r = Studio.toneRack(t);
        if (!toneName.isFocusOwner()) toneName.setText(r == null ? "" : tr(r.toneName()));
        toneName.setEnabled(r != null);
        powerButton.setEnabled(r != null);
        boolean on = r != null && !r.bypassed;
        powerButton.setText(r == null ? tr("Ton yok") : on ? tr("Ton açık") : tr("Ton kapalı"));
        powerButton.setColors(on ? Theme.TEAL : Theme.CONTAINER_HIGH, on ? Theme.ON_TEAL : Theme.TEXT_MUTED);
        powerButton.icon(Glyph.POWER, 16, on ? Theme.ON_TEAL : Theme.TEXT_MUTED);
        updateState(r);
        browser.refresh();
        fillBoard(t, r);
        revalidate();
        repaint();
    }

    private void fillBoard(Track t, ToneRack r) {
        board.removeAll();
        if (t == null || r == null) {
            board.add(Box.createHorizontalGlue());
            board.add(emptyState(t));
            board.add(Box.createHorizontalGlue());
        } else {
            BuiltInPlugin[] chain = r.chain();
            PedalView.Actions actions = new PedalView.Actions() {
                @Override public void move(int index, int dir) { movePedal(r, index, dir); }
                @Override public void remove(int index) { removePedal(r, index); }
                @Override public void changed() { EffectsScreen.this.changed(r); }
                @Override public void loopToTrack(guitarstudio.plugin.builtin.Looper l) { studio.loopToTrack(l); }
            };
            // guitar -> cable -> pedal -> cable -> ... -> output, then the card to add a pedal
            board.add(new Pedalboard.End(true));
            for (int i = 0; i < chain.length; i++) {
                board.add(Box.createHorizontalStrut(Pedalboard.GAP - PedalView.SIDE));
                board.add(new PedalView(chain[i], i, chain.length, actions));
            }
            board.add(Box.createHorizontalStrut(Pedalboard.GAP - (chain.length > 0 ? PedalView.SIDE : 0)));
            board.add(new Pedalboard.End(false));
            board.add(Box.createHorizontalStrut(32));
            board.add(addCard(r));
            board.add(Box.createHorizontalGlue());
        }
        board.revalidate();
        board.repaint();
    }

    private JComponent emptyState(Track t) {
        RoundPanel card = RoundPanel.card(new BorderLayout(0, 12), 24);
        JPanel col = Ui.column();
        col.add(Ui.left(Ui.text(t == null ? tr("Kanal yok") : tr("{0} kanalında ton yok", t.name), Theme.HEADLINE_MD, Theme.TEXT)));
        col.add(Ui.gap(6));
        col.add(Ui.left(Ui.note(t == null ? tr("Önce Kayıt ekranından bir kanal ekle.")
                : tr("Soldan hazır bir ton seç ya da \"Yeni ton\" ile boş başla. Ton, kanalın ilk boş plugin slotuna girer."), 360)));
        card.add(col, BorderLayout.CENTER);
        if (t != null) {
            FlatButton b = FlatButton.primary(tr("Yeni ton")).icon(Glyph.ADD, 16, Theme.ON_AMBER).height(34);
            b.addActionListener(e -> newTone());
            card.add(Ui.left(b), BorderLayout.SOUTH);
        }
        card.setMaximumSize(new Dimension(440, 200));
        return Ui.middle(card);
    }

    private JComponent addCard(ToneRack r) {
        JComponent card = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Theme.smooth(g0);
                g.setColor(Theme.SURFACE_LOW);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.setColor(Theme.OUTLINE);
                g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[]{6, 6}, 0));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
                g.setFont(Theme.TITLE_SM);
                String s = tr("+ Pedal ekle");
                int w = g.getFontMetrics().stringWidth(s);
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(s, (getWidth() - w) / 2, getHeight() / 2);
                g.dispose();
            }
        };
        Dimension d = new Dimension(150, PedalView.HEIGHT - PedalView.TOOLS_H - PedalView.BOTTOM);
        card.setPreferredSize(d);
        card.setMaximumSize(d);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.setToolTipText(tr("Pedal seç: her pedalın resmi ve ne yaptığı (her zamanki sırasına girer, oklarla taşırsın)"));
        card.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                // the pedal window: list with search, a picture of the pedal and what it does
                java.util.Set<String> have = new java.util.HashSet<>();
                for (BuiltInPlugin b : r.chain()) have.add(b.id());
                String id = PedalPicker.show(card, have);
                if (id != null) addPedal(r, id);
            }
        });
        return Ui.middle(card);
    }

    /** Adds a pedal where it usually goes on a pedalboard (gate first, reverb last). */
    private void addPedal(ToneRack r, String id) {
        List<BuiltInPlugin> list = new ArrayList<>(Arrays.asList(r.chain()));
        int rank = rank(id), at = list.size();
        for (int i = 0; i < list.size(); i++) {
            if (rank(list.get(i).id()) > rank) {
                at = i;
                break;
            }
        }
        list.add(at, r.newPedal(id));
        r.setChain(list);
        changed(r);
        fillBoard(target(), r);
    }

    private static int rank(String id) {
        for (int i = 0; i < BuiltIns.PEDALS.size(); i++) if (BuiltIns.PEDALS.get(i).id().equals(id)) return i;
        return BuiltIns.PEDALS.size();
    }

    private void movePedal(ToneRack r, int index, int dir) {
        List<BuiltInPlugin> list = new ArrayList<>(Arrays.asList(r.chain()));
        int j = index + dir;
        if (j < 0 || j >= list.size()) return;
        list.add(j, list.remove(index));
        r.setChain(list);
        changed(r);
        fillBoard(target(), r);
    }

    private void removePedal(ToneRack r, int index) {
        List<BuiltInPlugin> list = new ArrayList<>(Arrays.asList(r.chain()));
        list.remove(index);
        r.setChain(list);
        changed(r);
        fillBoard(target(), r);
    }

    /** ~30 times a second while the screen is shown. */
    public void tick() {}

    // ---- helpers ----

    private static JMenuItem item(String text, Runnable action) {
        JMenuItem it = new JMenuItem(text);
        it.addActionListener(e -> action.run());
        return it;
    }

    private String ask(String question, String initial) {
        Object r = JOptionPane.showInputDialog(this, question, tr("Ton"), JOptionPane.PLAIN_MESSAGE, null, null, initial);
        if (r == null) return null;
        String s = r.toString().trim();
        return s.isEmpty() ? null : s;
    }
}

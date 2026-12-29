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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.tone.Tone;
import guitarstudio.tone.ToneLibrary;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * The tone browser on the left of the Efektler screen, in three columns like the preset
 * browser of a guitar amp plugin:
 *
 *   Banks             | Tone list           | Details
 *   Hazır bankalar    | ☆ Temiz             | [picture of the pedals]
 *    Favoriler        | ★ Parlak temiz      | Temiz
 *    Temiz  ◀ chosen  | ...                 | GuitarStudio
 *    Blues ...        |                     | Bank · pedals · dates
 *   Kullanıcı bankaları
 *    Tonlarım (tones in no folder), the user's folders
 *
 * A bank is a folder of the tone library (ToneLibrary). The ready-made tones come in the
 * factory banks; the user's own tones go to "Tonlarım" or to a folder of their own.
 * The search box looks through every bank. What a click or a right click does is up to
 * the Efektler screen (Actions).
 */
final class ToneBrowser extends JPanel {

    /** What the Efektler screen does for the browser. */
    interface Actions {
        void play(ToneLibrary.Entry e);
        JPopupMenu toneMenu(ToneLibrary.Entry e);
        /** Menu of a folder (null for the two fixed banks). */
        JPopupMenu folderMenu(String folder);
        void newTone();
        void newFolder();
        void restoreFactory();
    }

    /** The bank of starred tones; not a folder. */
    private static final String FAVORITES = "\u0000favorites";
    /** "Tonlarım": the tones in no folder (folder ""). */
    private static final String MINE = "";

    static final int BANKS_W = 176, LIST_W = 250, DETAILS_W = 236;
    private static final int ROW_H = 31;
    private static final Color GOLD_DARK = new Color(0xB4560F), GOLD = new Color(0xE2B04A);
    private static final Locale CASE = guitarstudio.i18n.Lang.english() ? Locale.ROOT : Locale.forLanguageTag("tr");
    private static final SimpleDateFormat DATE = new SimpleDateFormat("d MMM yyyy  HH:mm", Locale.forLanguageTag(guitarstudio.i18n.Lang.current().code));

    private final ToneLibrary lib;
    private final Supplier<String> playing;
    private final Actions actions;
    private final JTextField search = new JTextField();
    private final JPanel banks = Ui.column(), list = Ui.column(), details = Ui.column();
    private final JLabel listTitle = Ui.text(" ", Theme.LABEL_SM, Theme.TEXT_MUTED);
    private String bank;      // the bank chosen on the left (null = follow the tone playing)
    private String shownTone; // the tone in the details column

    ToneBrowser(ToneLibrary lib, Supplier<String> playing, Actions actions) {
        super(new BorderLayout());
        this.lib = lib;
        this.playing = playing;
        this.actions = actions;
        setBackground(Theme.SURFACE_LOWEST);
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 12));
        top.add(Ui.full(searchBox(), 34));

        JPanel cols = new JPanel(new BorderLayout());
        cols.setOpaque(false);
        cols.add(column(Ui.text(tr("Bankalar"), Theme.LABEL_SM, Theme.TEXT_MUTED), banks, bankButtons(), BANKS_W, Theme.SURFACE_LOW), BorderLayout.WEST);
        cols.add(column(listTitle, list, listButtons(), LIST_W, Theme.SURFACE_LOWEST), BorderLayout.CENTER);
        cols.add(column(Ui.text(tr("Detaylar"), Theme.LABEL_SM, Theme.TEXT_MUTED), details, null, DETAILS_W, Theme.SURFACE_LOW), BorderLayout.EAST);

        JPanel all = new JPanel(new BorderLayout());
        all.setBackground(Theme.SURFACE_LOW);
        all.add(top, BorderLayout.NORTH);
        all.add(cols, BorderLayout.CENTER);
        add(all);
        setPreferredSize(new Dimension(BANKS_W + LIST_W + DETAILS_W + 1, 400));
    }

    /** One column: a small title over a dashed line, the scrolling rows, buttons at the bottom. */
    private static JComponent column(JComponent title, JPanel rows, JComponent bottom, int width, Color bg) {
        JPanel col = new JPanel(new BorderLayout());
        col.setBackground(bg);
        col.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 1, Theme.LINE));
        col.setPreferredSize(new Dimension(width, 300));
        JPanel head = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = (Graphics2D) g0.create();
                g.setColor(Theme.OUTLINE);
                g.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]{2, 3}, 0));
                g.drawLine(12, getHeight() - 1, getWidth() - 12, getHeight() - 1);
                g.dispose();
            }
        };
        head.setOpaque(false);
        head.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        head.add(title);
        col.add(head, BorderLayout.NORTH);
        rows.setBackground(bg);
        rows.setOpaque(true);
        col.add(Ui.verticalScroll(rows, bg), BorderLayout.CENTER);
        if (bottom != null) {
            bottom.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));
            col.add(bottom, BorderLayout.SOUTH);
        }
        return col;
    }

    private JComponent bankButtons() {
        FlatButton folder = FlatButton.secondary(tr("Yeni banka")).icon(Glyph.NEW_FOLDER, 16, Theme.TEXT_MUTED).height(32);
        folder.setToolTipText(tr("Yeni klasör: kendi tonlarını grupla"));
        folder.addActionListener(e -> actions.newFolder());
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(folder);
        return p;
    }

    private JComponent listButtons() {
        FlatButton add = FlatButton.primary(tr("Yeni ton")).icon(Glyph.ADD, 16, Theme.ON_AMBER).height(32);
        add.setToolTipText(tr("Seçili kanala boş bir ton başlat (kapı, amfi, kabin)"));
        add.addActionListener(e -> actions.newTone());
        FlatButton restore = FlatButton.secondary("").icon(Glyph.RESTORE, 16, Theme.TEXT_MUTED).height(32);
        restore.setPreferredSize(new Dimension(32, 32));
        restore.setToolTipText(tr("Hazır tonlar: silinen hazır tonları geri getir"));
        restore.addActionListener(e -> actions.restoreFactory());
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.add(add, BorderLayout.CENTER);
        p.add(restore, BorderLayout.EAST);
        return p;
    }

    /** Search box with an icon and a placeholder; filters every bank while typing. */
    private JComponent searchBox() {
        search.setFont(Theme.BODY_MD);
        search.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        search.setOpaque(false);
        search.setToolTipText(tr("Ton, banka ya da pedal adına göre ara (Esc: temizle)"));
        search.registerKeyboardAction(e -> { search.setText(""); MainWindow.focusScreens(search); },
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_FOCUSED);
        RoundPanel box = new RoundPanel(new BorderLayout(6, 0), Theme.SURFACE_LOWEST, Theme.LINE, 4, 0);
        box.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
        JLabel placeholder = Ui.text(tr("Ton ara..."), Theme.BODY_MD, Theme.OUTLINE);
        JLabel icon = new JLabel(new Glyph(Glyph.SEARCH, 18, Theme.TEXT_MUTED));
        icon.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        icon.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { search.setText(""); }
        });
        JPanel layered = new JPanel(null) {
            @Override public void doLayout() {
                search.setBounds(0, 0, getWidth(), getHeight());
                placeholder.setBounds(4, 0, getWidth(), getHeight());
            }
            @Override public boolean isOptimizedDrawingEnabled() { return false; }
        };
        layered.setOpaque(false);
        layered.add(search);
        layered.add(placeholder);
        box.add(layered, BorderLayout.CENTER);
        box.add(icon, BorderLayout.EAST);
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void changed() {
                boolean empty = search.getText().isEmpty();
                placeholder.setVisible(empty);
                icon.setIcon(new Glyph(empty ? Glyph.SEARCH : Glyph.CLOSE, 18, Theme.TEXT_MUTED));
                refresh();
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
        });
        return box;
    }

    // =====================================================================
    // filling
    // =====================================================================

    /** Rebuilds the three columns (after any change of the library or of the tone playing). */
    void refresh() {
        String now = playing.get();
        ToneLibrary.Entry nowEntry = now == null ? null : lib.find(now);
        if (bank == null || (!bank.equals(FAVORITES) && !bank.equals(MINE) && !lib.folders().contains(bank))) {
            bank = nowEntry != null ? nowEntry.folder : lib.folders().isEmpty() ? MINE : lib.folders().get(0);
        }
        if (shownTone == null || lib.find(shownTone) == null) shownTone = nowEntry != null ? now : null;
        fillBanks();
        fillList(now);
        fillDetails();
    }

    /** Shows a tone (the one just played) in the details and its bank on the left. */
    void show(String toneName) {
        shownTone = toneName;
        ToneLibrary.Entry e = lib.find(toneName);
        if (e != null && !FAVORITES.equals(bank)) bank = e.folder;
    }

    private void fillBanks() {
        banks.removeAll();
        String q = query();
        bankSelectionHidden = !q.isEmpty();
        banks.add(section(tr("Hazır bankalar")));
        banks.add(bankRow(FAVORITES, tr("Favoriler"), lib.favorites().size(), Glyph.STAR));
        List<String> user = new ArrayList<>();
        for (String f : lib.folders()) {
            if (ToneLibrary.isFactoryBank(f)) banks.add(bankRow(f, tr(f), lib.inFolder(f).size(), (char) 0));
            else user.add(f);
        }
        banks.add(Ui.gap(8));
        banks.add(divider());
        banks.add(section(tr("Kullanıcı bankaları")));
        banks.add(bankRow(MINE, tr("Tonlarım"), lib.inFolder(MINE).size(), (char) 0));
        for (String f : user) banks.add(bankRow(f, f, lib.inFolder(f).size(), (char) 0));
        banks.add(Box.createVerticalGlue());
        banks.revalidate();
        banks.repaint();
    }

    private boolean bankSelectionHidden; // while searching no bank is chosen

    private void fillList(String now) {
        list.removeAll();
        String q = query();
        List<ToneLibrary.Entry> rows = new ArrayList<>();
        if (!q.isEmpty()) {
            for (ToneLibrary.Entry e : lib.entries()) if (matches(e, q)) rows.add(e);
            listTitle.setText(tr("Arama sonucu · {0}", rows.size()));
        } else {
            rows = FAVORITES.equals(bank) ? lib.favorites() : lib.inFolder(bank);
            String name = FAVORITES.equals(bank) ? tr("Favoriler") : MINE.equals(bank) ? tr("Tonlarım") : ToneLibrary.isFactoryBank(bank) ? tr(bank) : bank;
            listTitle.setText(tr("Ton listesi · {0}", name));
        }
        for (ToneLibrary.Entry e : rows) list.add(Ui.full(new ToneRow(e, e.name().equals(now), !q.isEmpty()), ROW_H));
        if (rows.isEmpty()) {
            String msg = !q.isEmpty() ? tr("\"{0}\" ile eşleşen ton yok.", search.getText().trim())
                    : FAVORITES.equals(bank) ? tr("Favori yok: bir tonun yanındaki yıldıza bas.")
                    : MINE.equals(bank) ? tr("Kendi tonların burada durur: pedallardan ton yaz, Kaydet'e bas.")
                    : tr("Boş: tona sağ tıkla → Klasöre taşı");
            JLabel l = Ui.note(msg, LIST_W - 40);
            l.setBorder(BorderFactory.createEmptyBorder(10, 14, 0, 10));
            list.add(Ui.left(l));
        }
        list.add(Box.createVerticalGlue());
        list.revalidate();
        list.repaint();
    }

    private void fillDetails() {
        details.removeAll();
        ToneLibrary.Entry e = shownTone == null ? null : lib.find(shownTone);
        if (e == null) {
            JLabel l = Ui.note(tr("Bir ton seç: pedalları ve bilgileri burada görünür."), DETAILS_W - 32);
            l.setBorder(BorderFactory.createEmptyBorder(12, 14, 0, 12));
            details.add(Ui.left(l));
            details.add(Box.createVerticalGlue());
            details.revalidate();
            details.repaint();
            return;
        }
        JPanel pad = Ui.column();
        pad.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        pad.add(Ui.full(new Preview(e.tone), Preview.H));
        pad.add(Ui.gap(12));
        pad.add(dashed());
        pad.add(Ui.gap(10));
        JLabel name = Ui.text(tr(e.name()), Theme.headline(17), Theme.TEXT);
        pad.add(Ui.left(name));
        pad.add(Ui.gap(4));
        pad.add(Ui.left(Ui.text(e.factory() ? "GuitarStudio" : tr("Senin tonun"), Theme.BODY_SM, Theme.TEXT_MUTED)));
        pad.add(Ui.gap(10));
        pad.add(dashed());
        pad.add(Ui.gap(8));
        String bankName = e.folder.isEmpty() ? tr("Tonlarım") : ToneLibrary.isFactoryBank(e.folder) ? tr(e.folder) : e.folder;
        pad.add(Ui.full(info(tr("Banka"), bankName), 22));
        pad.add(Ui.full(info(tr("Pedal"), String.valueOf(e.tone.pedals.size())), 22));
        pad.add(Ui.full(info(tr("Numara"), String.format("%02d", lib.number(e.name()))), 22));
        pad.add(Ui.full(info(tr("Pedalım"), e.inSwitch ? String.format("%02d", lib.pedalNumber(e.name())) : "-"), 22));
        if (e.key != null) pad.add(Ui.full(info(tr("Kısayol"), Shortcuts.text(e.key)), 22));
        pad.add(Ui.gap(6));
        pad.add(Ui.full(info(tr("Oluşturulma"), e.created > 0 ? DATE.format(new java.util.Date(e.created)) : "-"), 22));
        pad.add(Ui.full(info(tr("Değiştirilme"), e.modified > 0 ? DATE.format(new java.util.Date(e.modified)) : "-"), 22));
        pad.add(Ui.gap(12));
        FlatButton play = FlatButton.teal(e.name().equals(playing.get()) ? tr("Çalıyor") : tr("Seçili kanalda çal"))
                .icon(Glyph.PLAY, 16, Theme.ON_TEAL).height(32);
        play.addActionListener(a -> actions.play(e));
        pad.add(Ui.full(play, 32));
        details.add(Ui.full(pad));
        details.add(Box.createVerticalGlue());
        details.revalidate();
        details.repaint();
    }

    private static JComponent info(String label, String value) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.add(Ui.text(label, Theme.font(java.awt.Font.BOLD, 12), Theme.TEXT), BorderLayout.WEST);
        p.add(Ui.text(value, Theme.MONO_SM, Theme.TEXT_MUTED), BorderLayout.EAST);
        return p;
    }

    private String query() { return search.getText().trim().toLowerCase(CASE); }

    private static boolean matches(ToneLibrary.Entry e, String q) {
        if (e.name().toLowerCase(CASE).contains(q) || tr(e.name()).toLowerCase(CASE).contains(q)) return true;
        if (!e.folder.isEmpty() && (e.folder.toLowerCase(CASE).contains(q) || tr(e.folder).toLowerCase(CASE).contains(q))) return true;
        // also by pedal: "delay" finds every tone with a delay pedal
        for (Tone.PedalState p : e.tone.pedals) {
            BuiltIns.Pedal info = BuiltIns.pedal(p.id());
            if (info != null && info.name().toLowerCase(CASE).contains(q)) return true;
        }
        return false;
    }

    // =====================================================================
    // pieces
    // =====================================================================

    private static JComponent section(String s) {
        JLabel l = Ui.text(s, Theme.LABEL_SM, Theme.OUTLINE);
        l.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 8));
        return Ui.left(l);
    }

    private static JComponent divider() {
        JComponent c = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(Theme.LINE);
                g.fillRect(12, 0, getWidth() - 24, 1);
            }
        };
        return Ui.full(c, 1);
    }

    private static JComponent dashed() {
        JComponent c = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setColor(Theme.OUTLINE);
                g.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]{2, 3}, 0));
                g.drawLine(0, 0, getWidth(), 0);
                g.dispose();
            }
        };
        return Ui.full(c, 1);
    }

    /** The chosen-row look: dark orange to gold, like a lit preset. */
    private static void paintChosen(Graphics2D g, int w, int h) {
        g.setPaint(new GradientPaint(0, 0, GOLD_DARK, w, 0, GOLD));
        g.fillRect(0, 0, w, h);
    }

    private JComponent bankRow(String key, String label, int count, char glyph) {
        JComponent row = new JComponent() {
            boolean hover;
            {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent m) { hover = true; repaint(); }
                    @Override public void mouseExited(MouseEvent m) { hover = false; repaint(); }
                    @Override public void mousePressed(MouseEvent m) {
                        if (SwingUtilities.isRightMouseButton(m)) {
                            JPopupMenu menu = FAVORITES.equals(key) || MINE.equals(key) ? null : actions.folderMenu(key);
                            if (menu != null) menu.show(m.getComponent(), m.getX(), m.getY());
                            return;
                        }
                        bank = key;
                        if (!search.getText().isEmpty()) search.setText(""); // refreshes
                        else refresh();
                    }
                });
            }

            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Theme.smooth(g0);
                int w = getWidth(), h = getHeight();
                boolean chosen = !bankSelectionHidden && key.equals(bank);
                if (chosen) paintChosen(g, w, h);
                else if (hover) {
                    g.setColor(Theme.CONTAINER);
                    g.fillRect(0, 0, w, h);
                }
                int x = 14;
                if (glyph != 0) {
                    new Glyph(glyph, 16, chosen ? Theme.TEXT : Theme.AMBER_LIGHT).paintIcon(this, g, x, (h - 16) / 2);
                    x += 22;
                }
                g.setFont(Theme.LABEL_LG);
                FontMetrics fm = g.getFontMetrics();
                int base = (h + fm.getAscent() - fm.getDescent()) / 2;
                String c = String.valueOf(count);
                g.setFont(Theme.MONO_SM);
                int cw = g.getFontMetrics().stringWidth(c);
                g.setColor(chosen ? Theme.alpha(Theme.TEXT, 0.8f) : Theme.OUTLINE);
                g.drawString(c, w - cw - 12, base);
                g.setFont(Theme.LABEL_LG);
                g.setColor(chosen ? Color.WHITE : Theme.TEXT);
                g.drawString(ToneSwitcher.fit(fm, label, w - x - cw - 22), x, base);
                g.dispose();
            }
        };
        row.setToolTipText(FAVORITES.equals(key) ? tr("Yıldızladığın tonlar") : MINE.equals(key) ? tr("Klasöre koymadığın kendi tonların")
                : tr("Tıkla: tonlarını göster · sağ tık: adlandır, sil"));
        return Ui.full(row, ROW_H);
    }

    /** A tone in the list: star, number, name; the one playing is lit. */
    private final class ToneRow extends JComponent {
        private final ToneLibrary.Entry e;
        private final boolean on, showBank;
        private boolean hover, hoverStar;

        ToneRow(ToneLibrary.Entry e, boolean on, boolean showBank) {
            this.e = e;
            this.on = on;
            this.showBank = showBank;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(tr(e.name()) + " · " + tr("{0} pedal", e.tone.pedals.size())
                    + tr(" · tıkla: çal · yıldız: favori · sağ tık: adlandır, klasöre taşı, sil"));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent m) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent m) { hover = false; hoverStar = false; repaint(); }
                @Override public void mouseMoved(MouseEvent m) {
                    boolean s = m.getX() < 36;
                    if (s != hoverStar) { hoverStar = s; repaint(); }
                }
                @Override public void mousePressed(MouseEvent m) {
                    if (SwingUtilities.isRightMouseButton(m)) {
                        actions.toneMenu(e).show(ToneRow.this, m.getX(), m.getY());
                    } else if (m.getX() < 36) {
                        lib.setFavorite(e.name(), !e.favorite); // the library tells the screen to refresh
                    } else {
                        shownTone = e.name();
                        actions.play(e);
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        @Override public Dimension getPreferredSize() { return new Dimension(LIST_W, ROW_H); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, ROW_H); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            if (on) paintChosen(g, w, h);
            else if (hover) {
                g.setColor(Theme.CONTAINER);
                g.fillRect(0, 0, w, h);
            }
            Color starColor = e.favorite ? (on ? Color.WHITE : Theme.AMBER) : hoverStar ? Theme.AMBER_LIGHT : on ? Theme.alpha(Color.WHITE, 0.7f) : Theme.OUTLINE;
            new Glyph(e.favorite ? Glyph.STAR : Glyph.STAR_BORDER, 16, starColor).paintIcon(this, g, 12, (h - 16) / 2);

            g.setFont(Theme.LABEL_LG);
            FontMetrics fm = g.getFontMetrics();
            int base = (h + fm.getAscent() - fm.getDescent()) / 2;
            // right side: key, "not in switching", the bank while searching
            String right = e.key != null ? Shortcuts.text(e.key) : "";
            if (showBank) right = (e.folder.isEmpty() ? tr("Tonlarım") : ToneLibrary.isFactoryBank(e.folder) ? tr(e.folder) : e.folder) + (right.isEmpty() ? "" : "  " + right);
            g.setFont(Theme.MONO_SM);
            int rw = right.isEmpty() ? 0 : g.getFontMetrics().stringWidth(right);
            g.setColor(on ? Theme.alpha(Color.WHITE, 0.8f) : Theme.OUTLINE);
            if (rw > 0) g.drawString(right, w - rw - 12, base);
            g.setFont(Theme.LABEL_LG);
            g.setColor(on ? Color.WHITE : Theme.TEXT);
            g.drawString(ToneSwitcher.fit(fm, tr(e.name()), w - 38 - rw - 20), 36, base);
            g.dispose();
        }
    }

    /** A small picture of a tone: its pedals in a row on a board, joined by a cable. */
    private static final class Preview extends JComponent {
        static final int H = 118;
        private final Tone tone;

        Preview(Tone tone) { this.tone = tone; }

        @Override public Dimension getPreferredSize() { return new Dimension(DETAILS_W - 24, H); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            // the board: dark wooden slats
            g.setColor(new Color(0x15171A));
            g.fillRoundRect(0, 0, w, h, 8, 8);
            g.setColor(new Color(0x1E2125));
            for (int y = 8; y < h - 4; y += 14) g.fillRect(6, y, w - 12, 9);
            int n = tone.pedals.size();
            if (n == 0) {
                g.dispose();
                return;
            }
            // up to 6 pedals in one row, more in two rows
            int perRow = n <= 6 ? n : (n + 1) / 2;
            int rows = n <= 6 ? 1 : 2;
            int gap = 6;
            int pw = Math.min(30, (w - 16 - gap * (perRow - 1)) / perRow);
            int ph = rows == 1 ? Math.min(54, pw * 7 / 4) : Math.min(44, (h - 24) / 2 - 4);
            int totalW = perRow * pw + (perRow - 1) * gap;
            int x0 = (w - totalW) / 2;
            int rowGap = 10;
            int y0 = (h - (rows * ph + (rows - 1) * rowGap)) / 2;
            // cable through the middle of each row
            g.setStroke(new BasicStroke(2f));
            g.setColor(new Color(0x0B0C0E));
            for (int r = 0; r < rows; r++) g.drawLine(x0 - 6, y0 + r * (ph + rowGap) + ph / 3, x0 + totalW + 6, y0 + r * (ph + rowGap) + ph / 3);
            for (int i = 0; i < n; i++) {
                Tone.PedalState p = tone.pedals.get(i);
                BuiltIns.Pedal info = BuiltIns.pedal(p.id());
                Color body = new Color(info == null ? 0x5A5F66 : info.color());
                int r = i / perRow, c = i % perRow;
                int x = x0 + c * (pw + gap), y = y0 + r * (ph + rowGap);
                if (p.bypassed()) body = Theme.alpha(body, 0.45f);
                g.setPaint(new GradientPaint(x, y, body.brighter(), x, y + ph, body.darker()));
                g.fillRoundRect(x, y, pw, ph, 5, 5);
                g.setColor(Theme.alpha(Color.BLACK, 0.5f));
                g.drawRoundRect(x, y, pw, ph, 5, 5);
                // two knobs, a LED and the footswitch
                int k = Math.max(4, pw / 4);
                g.setColor(new Color(0x111214));
                g.fillOval(x + pw / 4 - k / 2, y + 5, k, k);
                g.fillOval(x + 3 * pw / 4 - k / 2, y + 5, k, k);
                g.setColor(p.bypassed() ? new Color(0x3A1010) : new Color(0xFF4D4D));
                g.fillOval(x + pw / 2 - 2, y + 7 + k, 4, 4);
                g.setColor(new Color(0xC9CDD2));
                int fs = Math.max(5, pw / 3);
                g.fillOval(x + (pw - fs) / 2, y + ph - fs - 4, fs, fs);
            }
            g.dispose();
        }
    }
}

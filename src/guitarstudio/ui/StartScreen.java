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
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;

import guitarstudio.project.ProjectStore;
import guitarstudio.project.RecentProjects;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * The window shown when the program starts: start a new project, open one
 * (recent projects are listed on the right), or just play without a project.
 * It only returns the user's choice; Main and Studio do the actual work.
 */
public final class StartScreen extends JDialog {

    /** What the user picked. */
    public enum Action { NEW, OPEN, FREE_PLAY, CLOSED }

    /** The choice; file is set for OPEN, project for NEW. */
    public static final class Choice {
        public final Action action;
        public final File file;
        public final ProjectStore.NewProject project;

        public Choice(Action action, File file) { this(action, file, null); }

        Choice(Action action, File file, ProjectStore.NewProject project) {
            this.action = action;
            this.file = file;
            this.project = project;
        }
    }

    private static final String[] TIPS = {
        tr("Boşluk tuşu çalar ve durdurur, R kayda başlar. Kısayolları sağ üstteki dişli ile değiştirebilirsin."),
        tr("Gecikme için ASIO sürücüsü seç: Aygıtlar ekranında ASIO4ALL ya da ses kartının kendi sürücüsü."),
        tr("Efektler ekranında pedalları dizip tonunu kaydet; kayıt ekranındaki oklarla tonlar arasında geç."),
        tr("Kamerayı açarsan kayıtla birlikte video da çekilir; Dışa aktar ekranından sesli MP4 alabilirsin."),
        tr("Projesiz çalarken beğendiğin bir kayıt olursa Ctrl+S ile onu kalıcı bir projeye çevirebilirsin."),
    };

    private Choice choice = new Choice(Action.CLOSED, null);
    private final JPanel recentList = new JPanel();
    private int tip = (int) (System.currentTimeMillis() / 1000 % TIPS.length);
    private File openProject;

    private StartScreen(Window owner) {
        this(owner, null);
    }

    /** @param openProject the project open in the program right now (it cannot be deleted here), or null */
    private StartScreen(Window owner, File openProject) {
        super(owner, "GuitarStudio", ModalityType.APPLICATION_MODAL);
        setIconImages(Theme.appIcons());
        setResizable(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.SURFACE);
        root.add(new Hero(), BorderLayout.NORTH);
        root.add(body(), BorderLayout.CENTER);
        root.add(footer(), BorderLayout.SOUTH);
        setContentPane(root);

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        this.openProject = openProject == null ? null : openProject.getAbsoluteFile();
        fillRecent();
        pack();
        setLocationRelativeTo(owner);
    }

    /** Shows the start screen and waits until the user picks something. */
    public static Choice show(Window owner) {
        return show(owner, null);
    }

    /** Same, from inside the program: openProject is the project open now, or null. */
    public static Choice show(Window owner, File openProject) {
        StartScreen s = new StartScreen(owner, openProject);
        s.setVisible(true); // modal: returns when the window is closed
        return s.choice;
    }

    private void pick(Action a, File f) {
        choice = new Choice(a, f);
        dispose();
    }

    // ---- layout ----

    private JComponent body() {
        JPanel body = new JPanel(new BorderLayout(24, 0));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));

        JPanel left = Ui.column();
        left.setPreferredSize(new Dimension(280, 10));
        left.add(Ui.left(heading(tr("Başla"))));
        left.add(Ui.gap(12));
        left.add(new Tile(Glyph.NEW_FOLDER, tr("Yeni proje"), tr("Boş bir projeyle kayda başla"), true, this::newProject));
        left.add(Ui.gap(10));
        left.add(new Tile(Glyph.FOLDER, tr("Proje aç"), tr("Bilgisayarındaki bir projeyi seç"), false, this::browse));
        left.add(Ui.gap(10));
        left.add(new Tile(Glyph.MUSIC, tr("Projesiz çal"), tr("Kaydetmeden sadece çal, ton dene"), false, () -> pick(Action.FREE_PLAY, null)));
        left.add(Box.createVerticalGlue());
        body.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout(0, 12));
        right.setOpaque(false);
        right.add(Ui.left(heading(tr("Son projeler"))), BorderLayout.NORTH);
        recentList.setLayout(new BoxLayout(recentList, BoxLayout.Y_AXIS));
        recentList.setBackground(Theme.SURFACE_LOWEST);
        javax.swing.JScrollPane scroll = Ui.verticalScroll(recentList, Theme.SURFACE_LOWEST);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.LINE));
        scroll.setPreferredSize(new Dimension(440, 236));
        right.add(scroll, BorderLayout.CENTER);
        body.add(right, BorderLayout.CENTER);

        JPanel wrap = new JPanel(new BorderLayout(0, 18));
        wrap.setOpaque(false);
        wrap.add(body, BorderLayout.CENTER);
        JPanel tipRow = new JPanel(new BorderLayout());
        tipRow.setOpaque(false);
        tipRow.setBorder(BorderFactory.createEmptyBorder(0, 28, 20, 28));
        tipRow.add(tipCard());
        wrap.add(tipRow, BorderLayout.SOUTH);
        return wrap;
    }

    private static JLabel heading(String s) {
        return Ui.text(s, Theme.HEADLINE_MD, Theme.TEXT);
    }

    private JComponent tipCard() {
        RoundPanel card = new RoundPanel(new BorderLayout(14, 0), Theme.CONTAINER, Theme.LINE, 6, 14);
        JLabel icon = new JLabel(new Glyph(Glyph.INFO, 22, Theme.TEAL_LIGHT));
        card.add(icon, BorderLayout.WEST);
        JLabel text = Ui.text(Theme.wrap(TIPS[tip], 560), Theme.BODY_MD, Theme.TEXT_MUTED);
        JPanel col = Ui.column();
        col.add(Ui.left(Ui.text(tr("İpucu"), Theme.LABEL_LG, Theme.TEAL_LIGHT)));
        col.add(Ui.gap(3));
        col.add(Ui.left(text));
        card.add(col, BorderLayout.CENTER);
        JLabel next = Ui.text(tr("Sonraki"), Theme.LABEL_SM, Theme.AMBER_LIGHT);
        next.setIcon(new Glyph(Glyph.RIGHT, 16, Theme.AMBER_LIGHT));
        next.setHorizontalTextPosition(JLabel.LEFT);
        next.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        next.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                tip = (tip + 1) % TIPS.length;
                text.setText(Theme.wrap(TIPS[tip], 560));
            }
        });
        card.add(next, BorderLayout.EAST);
        return card;
    }

    private JComponent footer() {
        JPanel f = new JPanel(new BorderLayout());
        f.setBackground(Theme.SURFACE_LOW);
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(10, 24, 10, 24)));
        JCheckBox show = new JCheckBox(tr("Açılışta göster"), RecentProjects.showStartScreen());
        show.setOpaque(false);
        show.setFocusable(false);
        show.setFont(Theme.LABEL_SM);
        show.setForeground(Theme.TEXT_MUTED);
        show.setToolTipText(tr("Kapalıyken program doğrudan son projeyle açılır. Bu ekran Proje menüsünden her zaman açılabilir."));
        show.addActionListener(e -> RecentProjects.setShowStartScreen(show.isSelected()));
        f.add(show, BorderLayout.WEST);
        f.add(new Signature(), BorderLayout.EAST);
        return f;
    }

    /** Asks for the name and settings; Vazgeç comes back to this screen. */
    private void newProject() {
        ProjectStore.NewProject n = NewProjectDialog.ask(this);
        if (n == null) return;
        choice = new Choice(Action.NEW, null, n);
        dispose();
    }

    private void browse() {
        File f = FileDialogs.openFile(this, tr("Proje aç"), ProjectStore.defaultRoot(),
                new FileDialogs.Filter(tr("GuitarStudio projesi ({0})", ProjectStore.FILE_NAME), "gstudio"));
        if (f == null) return;
        if (f.isDirectory()) f = new File(f, ProjectStore.FILE_NAME);
        if (f.isFile()) pick(Action.OPEN, f);
    }

    private void fillRecent() {
        recentList.removeAll();
        List<File> files = RecentProjects.files();
        if (files.isEmpty()) {
            JPanel empty = Ui.column();
            empty.setOpaque(false);
            empty.setBorder(BorderFactory.createEmptyBorder(70, 20, 20, 20));
            JLabel icon = new JLabel(new Glyph(Glyph.HISTORY, 34, Theme.OUTLINE));
            icon.setAlignmentX(0.5f);
            JLabel t = Ui.text(tr("Henüz proje yok"), Theme.LABEL_LG, Theme.TEXT_MUTED);
            t.setAlignmentX(0.5f);
            JLabel n = Ui.text(tr("Yeni bir proje başlattığında burada görünür."), Theme.BODY_SM, Theme.OUTLINE);
            n.setAlignmentX(0.5f);
            empty.add(icon);
            empty.add(Ui.gap(8));
            empty.add(t);
            empty.add(Ui.gap(4));
            empty.add(n);
            recentList.add(empty);
        } else {
            for (File f : files) recentList.add(new RecentRow(RecentProjects.describe(f)));
        }
        recentList.add(Box.createVerticalGlue());
        recentList.revalidate();
        recentList.repaint();
    }

    // ---- pieces ----

    /** Top banner: big logo, program name and a faint sound wave. */
    private static final class Hero extends JComponent {
        Hero() { setPreferredSize(new Dimension(780, 112)); }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setPaint(new GradientPaint(0, 0, Theme.SURFACE_LOW, w, 0, new Color(0x1B1A17)));
            g.fillRect(0, 0, w, h);

            // decorative waveform on the right, like a recorded guitar take
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int mid = h / 2;
            for (int x = w / 2; x < w - 20; x += 5) {
                double t = (x - w / 2.0) / (w / 2.0);
                double env = Math.sin(Math.PI * t) * (0.55 + 0.45 * Math.sin(x * 0.045)) * Math.abs(Math.sin(x * 0.11 + 1.3));
                int a = (int) Math.round(env * (h * 0.36));
                g.setColor(Theme.alpha(Theme.AMBER, (float) (0.10 + 0.22 * t)));
                g.drawLine(x, mid - a, x, mid + a);
            }

            Theme.paintLogo(g, 28, (h - 60) / 2, 60);
            g.setFont(Theme.headline(30));
            g.setColor(Theme.TEXT);
            FontMetrics fm = g.getFontMetrics();
            int tx = 28 + 60 + 18;
            g.drawString("Guitar", tx, h / 2 + 2);
            g.setColor(Theme.AMBER_LIGHT);
            g.drawString("Studio", tx + fm.stringWidth("Guitar"), h / 2 + 2);
            g.setFont(Theme.BODY_MD);
            g.setColor(Theme.TEXT_MUTED);
            g.drawString(tr("Gitar kayıt stüdyosu  ·  ASIO ile gecikmesiz kayıt"), tx, h / 2 + 24);

            g.setColor(Theme.LINE);
            g.fillRect(0, h - 1, w, 1);
            g.dispose();
        }
    }

    /** A big clickable action on the left ("Yeni proje", "Proje aç", "Projesiz çal"). */
    private static final class Tile extends JComponent {
        private final char glyph;
        private final String title, note;
        private final boolean primary;
        private boolean hover, pressed;

        Tile(char glyph, String title, String note, boolean primary, Runnable action) {
            this.glyph = glyph;
            this.title = title;
            this.note = note;
            this.primary = primary;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(0f);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; pressed = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { pressed = true; repaint(); }
                @Override public void mouseReleased(MouseEvent e) {
                    boolean inside = pressed && contains(e.getPoint());
                    pressed = false;
                    repaint();
                    if (inside && e.getButton() == MouseEvent.BUTTON1) action.run();
                }
            });
        }

        @Override public Dimension getPreferredSize() { return new Dimension(280, 62); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 62); }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            Color fill = primary ? Theme.AMBER : hover ? Theme.CONTAINER_HIGHEST : Theme.CONTAINER_HIGH;
            if (primary && hover) fill = new Color(0xFFB02E);
            if (pressed) fill = fill.darker();
            g.setColor(fill);
            g.fillRoundRect(0, 0, w, h, 10, 10);
            if (!primary) {
                g.setColor(hover ? Theme.alpha(Theme.AMBER, 0.6f) : Theme.LINE);
                g.drawRoundRect(0, 0, w - 1, h - 1, 10, 10);
            }

            Color ink = primary ? Theme.ON_AMBER : Theme.TEXT;
            Color sub = primary ? Theme.alpha(Theme.ON_AMBER, 0.75f) : Theme.TEXT_MUTED;
            // icon in a small square
            int box = 38, bx = 12, by = (h - box) / 2;
            g.setColor(primary ? Theme.alpha(Theme.ON_AMBER, 0.14f) : Theme.SURFACE_LOWEST);
            g.fillRoundRect(bx, by, box, box, 8, 8);
            new Glyph(glyph, 22, primary ? Theme.ON_AMBER : Theme.AMBER_LIGHT).paintIcon(this, g, bx + 8, by + 8);

            int tx = bx + box + 14;
            g.setFont(Theme.headline(15));
            g.setColor(ink);
            g.drawString(title, tx, h / 2 - 3);
            g.setFont(Theme.BODY_SM);
            g.setColor(sub);
            g.drawString(note, tx, h / 2 + 15);

            new Glyph(Glyph.RIGHT, 20, hover ? ink : sub).paintIcon(this, g, w - 30, (h - 20) / 2);
            g.dispose();
        }
    }

    private static final SimpleDateFormat DATE = new SimpleDateFormat("d MMM yyyy  HH:mm", Locale.forLanguageTag(guitarstudio.i18n.Lang.current().code));

    /** One line in "Son projeler": name, folder, contents and date. Click opens it. */
    private final class RecentRow extends JComponent {
        private final RecentProjects.Entry entry;
        private final boolean isOpen; // the project open in the program now: no delete button
        private boolean hover, hoverDelete;

        RecentRow(RecentProjects.Entry entry) {
            this.entry = entry;
            this.isOpen = entry.file.getAbsoluteFile().equals(openProject);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(entry.file.getParent());
            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; hoverDelete = false; repaint(); }
                @Override public void mouseMoved(MouseEvent e) {
                    boolean d = onDelete(e);
                    if (d != hoverDelete) {
                        hoverDelete = d;
                        setToolTipText(d ? tr("Projeyi sil") : entry.file.getParent());
                        repaint();
                    }
                }
                @Override public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger()) menu(e);
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) menu(e);
                    else if (e.getButton() != MouseEvent.BUTTON1 || !contains(e.getPoint())) return;
                    else if (onDelete(e)) delete();
                    else pick(Action.OPEN, entry.file);
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        /** The ✕ at the right end of the row. */
        private java.awt.Rectangle deleteBox() {
            return isOpen ? new java.awt.Rectangle() : new java.awt.Rectangle(getWidth() - 38, (getHeight() - 28) / 2, 28, 28);
        }

        private boolean onDelete(MouseEvent e) { return deleteBox().contains(e.getPoint()); }

        /** Asks, then deletes the project's folder from the computer. */
        private void delete() {
            String why = ProjectStore.whyNotDeletable(entry.file);
            if (why != null) {
                javax.swing.JOptionPane.showMessageDialog(StartScreen.this,
                        tr("\"{0}\" silinemez: {1}\nKlasörü Windows Gezgini'nde kendin silebilirsin; listeden kaldırmak için sağ tıkla.", entry.name, why),
                        tr("Projeyi sil"), javax.swing.JOptionPane.WARNING_MESSAGE);
                return;
            }
            File folder = entry.file.getAbsoluteFile().getParentFile();
            long[] size = ProjectStore.folderSize(folder);
            String mb = String.format(Locale.ROOT, "%.1f", size[1] / 1048576.0).replace('.', guitarstudio.i18n.Lang.decimalMark());
            String yes = tr("Sil"), no = tr("Vazgeç");
            int r = javax.swing.JOptionPane.showOptionDialog(StartScreen.this,
                    tr("\"{0}\" projesini silmek istediğinize emin misiniz?\n\nKlasör ve içindeki her şey (kayıtlar, videolar, ayarlar) bilgisayardan silinir:\n{1}\n{2} dosya, {3} MB\n\nDosyalar Geri Dönüşüm Kutusu'na taşınır.",
                            entry.name, folder.getPath(), size[0], mb),
                    tr("Projeyi sil"), javax.swing.JOptionPane.YES_NO_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE,
                    null, new Object[]{yes, no}, no);
            if (r != 0) return;
            String error = ProjectStore.deleteProject(entry.file);
            RecentProjects.remove(entry.file);
            fillRecent();
            if (error != null) javax.swing.JOptionPane.showMessageDialog(StartScreen.this, error, tr("Projeyi sil"),
                    javax.swing.JOptionPane.ERROR_MESSAGE);
        }

        private void menu(MouseEvent e) {
            JPopupMenu m = new JPopupMenu();
            JMenuItem open = new JMenuItem(tr("Aç"));
            open.addActionListener(a -> pick(Action.OPEN, entry.file));
            JMenuItem folder = new JMenuItem(tr("Klasörünü göster"));
            folder.addActionListener(a -> {
                try {
                    java.awt.Desktop.getDesktop().open(entry.file.getParentFile());
                } catch (Exception ignored) {
                    // no file manager: nothing to do
                }
            });
            JMenuItem remove = new JMenuItem(tr("Listeden kaldır"));
            remove.addActionListener(a -> {
                RecentProjects.remove(entry.file);
                fillRecent();
            });
            m.add(open);
            m.add(folder);
            m.addSeparator();
            m.add(remove);
            if (!isOpen) {
                JMenuItem del = new JMenuItem(tr("Projeyi sil..."));
                del.addActionListener(a -> delete());
                m.add(del);
            }
            m.show(this, e.getX(), e.getY());
        }

        @Override public Dimension getPreferredSize() { return new Dimension(400, 54); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 54); }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            if (hover) {
                g.setColor(Theme.CONTAINER_HIGH);
                g.fillRect(0, 0, w, h);
                g.setColor(Theme.AMBER);
                g.fillRect(0, 0, 3, h);
            }
            g.setColor(Theme.LINE);
            g.fillRect(12, h - 1, w - 24, 1);

            new Glyph(Glyph.FOLDER, 22, hover ? Theme.AMBER_LIGHT : Theme.OUTLINE).paintIcon(this, g, 14, (h - 22) / 2);

            String date = DATE.format(new java.util.Date(entry.modified));
            g.setFont(Theme.MONO_SM);
            FontMetrics dm = g.getFontMetrics();
            int dateW = dm.stringWidth(date);
            int right = isOpen ? 0 : 40; // room for the ✕
            int tx = 48, maxText = w - tx - dateW - right - 24, maxInfo = w - tx - right - 24;

            g.setFont(Theme.LABEL_LG);
            g.setColor(Theme.TEXT);
            g.drawString(cut(g.getFontMetrics(), entry.name, maxText), tx, 23);
            g.setFont(Theme.BODY_SM);
            g.setColor(Theme.TEXT_MUTED);
            String info = tr("{0} kanal · {1} kayıt", entry.tracks, entry.clips) + (entry.videos > 0 ? tr(" · {0} video", entry.videos) : "")
                    + "   " + Theme.shortPath(entry.file.getParentFile());
            g.drawString(cut(g.getFontMetrics(), info, isOpen ? maxInfo - 60 : maxInfo), tx, 41);

            g.setFont(Theme.MONO_SM);
            g.setColor(hover ? Theme.TEXT : Theme.OUTLINE);
            g.drawString(date, w - dateW - 14 - right, 23);

            if (isOpen) {
                // the project open now: tagged instead of a delete button
                g.setFont(Theme.BODY_SM);
                g.setColor(Theme.TEAL);
                String tag = tr("açık");
                g.drawString(tag, w - g.getFontMetrics().stringWidth(tag) - 14, 41);
            } else {
                java.awt.Rectangle x = deleteBox();
                if (hoverDelete) {
                    g.setColor(new Color(Theme.RED.getRed(), Theme.RED.getGreen(), Theme.RED.getBlue(), 60));
                    g.fillRoundRect(x.x, x.y, x.width, x.height, 6, 6);
                }
                Color c = hoverDelete ? Theme.ERROR_TEXT : hover ? Theme.TEXT_MUTED : Theme.OUTLINE;
                new Glyph(Glyph.CLOSE, 18, c).paintIcon(this, g, x.x + 5, x.y + 5);
            }
            g.dispose();
        }
    }

    private static String cut(FontMetrics fm, String s, int max) {
        if (fm.stringWidth(s) <= max) return s;
        String dots = "…";
        int n = s.length();
        while (n > 0 && fm.stringWidth(s.substring(0, n) + dots) > max) n--;
        return s.substring(0, n) + dots;
    }

    /** "Designed by Alperen Yozcu" in the footer. */
    private static final class Signature extends JComponent {
        private static final String BY = "Designed by ", NAME = "Alperen Yozcu";

        @Override
        public Dimension getPreferredSize() {
            FontMetrics a = getFontMetrics(Theme.BODY_SM), b = getFontMetrics(Theme.headline(13));
            return new Dimension(a.stringWidth(BY) + b.stringWidth(NAME) + 2, 22);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int base = getHeight() / 2 + 5;
            g.setFont(Theme.BODY_SM);
            g.setColor(Theme.TEXT_MUTED);
            g.drawString(BY, 0, base);
            int x = g.getFontMetrics().stringWidth(BY);
            g.setFont(Theme.headline(13));
            g.setColor(Theme.AMBER_LIGHT);
            g.drawString(NAME, x, base);
            g.dispose();
        }
    }
}

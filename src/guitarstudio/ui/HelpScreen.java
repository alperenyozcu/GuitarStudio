package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;

import guitarstudio.ui.widgets.Glyph;

/**
 * "Kullanım kılavuzu" screen (the ? next to the gear): the user guide for end users, with
 * the developer's details at the end.
 *
 * The guide itself is plain HTML in src\guitarstudio\help (kilavuz-tr.html, manual-en.html,
 * by the chosen language), so it can be edited without touching code. The table of
 * contents on the left is made from its sections (an <a name="..."> anchor followed by an
 * <h2> heading); the section being read lights up while scrolling.
 */
public final class HelpScreen extends JPanel {

    public static final String DEVELOPER = "Alperen Yozcu";
    public static final String EMAIL = "alperenyozcu@hotmail.com";

    private static final Pattern SECTION = Pattern.compile("<a name=\"([^\"]+)\"></a><h2>([^<]+)</h2>");

    private record Section(String anchor, String title) {}

    private final JEditorPane page = new JEditorPane();
    private final JScrollPane scroll;
    private final List<Section> sections = new ArrayList<>();
    private final List<NavItem> items = new ArrayList<>();

    public HelpScreen() {
        super(new BorderLayout());
        setBackground(Theme.SURFACE);

        String html = load(guitarstudio.i18n.Lang.english() ? "manual-en.html" : "kilavuz-tr.html");
        Matcher m = SECTION.matcher(html);
        while (m.find()) sections.add(new Section(m.group(1), unescape(m.group(2))));

        // ---- the guide ----
        page.setEditable(false);
        page.setEditorKit(new HTMLEditorKit());
        page.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE); // body text in the program's font
        page.setFont(Theme.font(Font.PLAIN, 14));
        page.setForeground(Theme.TEXT);
        page.setBackground(Theme.SURFACE);
        page.setBorder(BorderFactory.createEmptyBorder(8, 8, 24, 8));
        page.setText(html);
        page.setCaretPosition(0);
        page.addHyperlinkListener(e -> {
            if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
            String href = e.getDescription();
            if (href != null && href.startsWith("#")) page.scrollToReference(href.substring(1));
            else if (href != null) open(href);
        });
        scroll = new JScrollPane(page);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getViewport().addChangeListener(e -> highlightVisible());
        add(scroll, BorderLayout.CENTER);

        add(sidebar(), BorderLayout.WEST);
    }

    // ---- left side: title, contents, developer ----

    private JComponent sidebar() {
        JPanel side = new JPanel(new BorderLayout());
        side.setBackground(Theme.SURFACE_LOW);
        side.setPreferredSize(new Dimension(290, 10));
        side.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE));

        JPanel head = Ui.column();
        head.setBorder(BorderFactory.createEmptyBorder(22, 20, 12, 20));
        JLabel title = Ui.text(tr("Kullanım kılavuzu"), Theme.HEADLINE_LG, Theme.TEXT);
        title.setIcon(new Glyph(Glyph.HELP, 24, Theme.AMBER_LIGHT));
        title.setIconTextGap(10);
        head.add(title);
        head.add(Ui.gap(6));
        head.add(Ui.text(tr("Programı adım adım öğren"), Theme.BODY_SM, Theme.TEXT_MUTED));
        head.add(Ui.gap(16));
        head.add(Ui.text(tr("BÖLÜMLER"), Theme.font(Font.BOLD, 11), Theme.TEXT_MUTED));
        side.add(head, BorderLayout.NORTH);

        JPanel list = Ui.column();
        list.setBorder(BorderFactory.createEmptyBorder(0, 10, 10, 10));
        for (Section s : sections) {
            NavItem item = new NavItem(s);
            items.add(item);
            list.add(item);
        }
        if (!items.isEmpty()) items.get(0).setActive(true);
        side.add(Ui.verticalScroll(list, Theme.SURFACE_LOW), BorderLayout.CENTER);

        side.add(developerCard(), BorderLayout.SOUTH);
        return side;
    }

    /** Name, role and a clickable e-mail address at the bottom of the left side. */
    private JComponent developerCard() {
        JPanel card = new JPanel(new BorderLayout(12, 0));
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(14, 20, 16, 20)));
        JLabel logo = new JLabel(Theme.logoIcon(36));
        card.add(logo, BorderLayout.WEST);
        JPanel text = Ui.column();
        text.add(Ui.text(tr("GELİŞTİRİCİ"), Theme.font(Font.BOLD, 10), Theme.TEXT_MUTED));
        text.add(Ui.gap(2));
        text.add(Ui.text(DEVELOPER, Theme.TITLE_SM, Theme.AMBER_LIGHT));
        text.add(Ui.text(tr("Tasarım ve geliştirme"), Theme.BODY_SM, Theme.TEXT_MUTED));
        JLabel mail = Ui.text(EMAIL, Theme.BODY_SM, Theme.TEAL_LIGHT);
        mail.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        mail.setToolTipText(tr("E-posta gönder"));
        mail.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { open("mailto:" + EMAIL); }
        });
        text.add(Ui.gap(4));
        text.add(mail);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    /** One line of the table of contents; lit while its section is on screen. */
    private final class NavItem extends JComponent {
        private final Section section;
        private boolean active, hover;

        NavItem(Section section) {
            this.section = section;
            setAlignmentX(0f);
            setPreferredSize(new Dimension(260, 32));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { page.scrollToReference(section.anchor); }
            });
        }

        void setActive(boolean on) {
            if (active == on) return;
            active = on;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            int w = getWidth(), h = getHeight();
            if (active || hover) {
                g.setColor(active ? Theme.CONTAINER_HIGH : Theme.alpha(Theme.CONTAINER_HIGH, 0.5f));
                g.fillRoundRect(0, 2, w, h - 4, 8, 8);
            }
            if (active) {
                g.setColor(Theme.AMBER);
                g.fillRoundRect(0, 8, 3, h - 16, 3, 3);
            }
            g.setFont(active ? Theme.LABEL_LG : Theme.BODY_MD);
            g.setColor(active ? Theme.AMBER_LIGHT : Theme.TEXT);
            java.awt.FontMetrics fm = g.getFontMetrics();
            String t = section.title;
            while (fm.stringWidth(t) > w - 24 && t.length() > 4) t = t.substring(0, t.length() - 2) + "…";
            g.drawString(t, 12, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** Lights the contents line of the section at the top of the view. */
    private void highlightVisible() {
        if (items.isEmpty()) return;
        int top = scroll.getViewport().getViewPosition().y + 60;
        boolean atEnd = scroll.getViewport().getViewPosition().y + scroll.getViewport().getHeight() >= page.getHeight() - 4;
        int current = 0;
        javax.swing.text.Document doc = page.getDocument();
        if (!(doc instanceof javax.swing.text.html.HTMLDocument html)) return;
        for (int i = 0; i < sections.size(); i++) {
            int y = anchorY(html, sections.get(i).anchor);
            if (y >= 0 && y <= top) current = i;
        }
        if (atEnd) current = sections.size() - 1;
        for (int i = 0; i < items.size(); i++) items.get(i).setActive(i == current);
    }

    /** y position of the <a name="anchor"> in the page, or -1. */
    private int anchorY(javax.swing.text.html.HTMLDocument doc, String anchor) {
        javax.swing.text.html.HTMLDocument.Iterator it = doc.getIterator(javax.swing.text.html.HTML.Tag.A);
        for (; it.isValid(); it.next()) {
            Object name = it.getAttributes().getAttribute(javax.swing.text.html.HTML.Attribute.NAME);
            if (anchor.equals(name)) {
                try {
                    java.awt.geom.Rectangle2D r = page.modelToView2D(it.getStartOffset());
                    return r == null ? -1 : (int) r.getY();
                } catch (javax.swing.text.BadLocationException e) {
                    return -1;
                }
            }
        }
        return -1;
    }

    // ---- helpers ----

    private static String load(String name) {
        try (InputStream in = HelpScreen.class.getResourceAsStream("/guitarstudio/help/" + name)) {
            if (in == null) throw new IOException(name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "<html><body><h1>" + tr("Kılavuz bulunamadı") + "</h1><p>" + name + "</p></body></html>";
        }
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&middot;", "·").replace("&rarr;", "→").replace("&nbsp;", " ");
    }

    /** Opens a mailto: or web link with Windows' default program. */
    private void open(String href) {
        try {
            java.awt.Desktop d = java.awt.Desktop.getDesktop();
            if (href.startsWith("mailto:")) d.mail(new URI(href));
            else d.browse(new URI(href));
        } catch (Exception e) {
            javax.swing.JOptionPane.showMessageDialog(this, tr("Açılamadı: {0}", href), "GuitarStudio",
                    javax.swing.JOptionPane.INFORMATION_MESSAGE);
        }
    }
}

package guitarstudio.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.File;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;

/**
 * Colours, fonts and Swing defaults of the dark design ("stitch_guitar_studio_ui_redesign").
 * The names follow the design tokens: surfaces get lighter from LOWEST to HIGHEST,
 * amber is the main accent, teal the second one.
 */
public final class Theme {
    private Theme() {}

    // ---- surfaces ----
    public static final Color SURFACE = new Color(0x101418);           // window background
    public static final Color SURFACE_LOWEST = new Color(0x0B0E13);    // recessed: inputs, timeline, meters
    public static final Color SURFACE_LOW = new Color(0x191C21);       // header, side rails, track headers
    public static final Color CONTAINER = new Color(0x1D2025);         // cards
    public static final Color CONTAINER_HIGH = new Color(0x272A2F);    // buttons, active tab
    public static final Color CONTAINER_HIGHEST = new Color(0x32353A); // hover
    public static final Color OUTLINE = new Color(0x75777D);
    public static final Color LINE = new Color(0x2E3036);              // 1 px borders and dividers

    // ---- text ----
    public static final Color TEXT = new Color(0xE1E2E9);
    public static final Color TEXT_MUTED = new Color(0xA9ABB2);

    // ---- accents ----
    public static final Color AMBER = new Color(0xF59E0B);       // primary buttons, first track
    public static final Color AMBER_LIGHT = new Color(0xFFC174); // active tab text, highlighted values
    public static final Color ON_AMBER = new Color(0x2A1700);
    public static final Color TEAL = new Color(0x04B4A2);        // "on" toggles, connect
    public static final Color TEAL_LIGHT = new Color(0x4FDBC8);  // master, info values
    public static final Color ON_TEAL = new Color(0x00201C);
    public static final Color SKY = new Color(0x1ABDFF);
    public static final Color SKY_LIGHT = new Color(0x8FD5FF);
    public static final Color ROSE = new Color(0xFF8A80);
    public static final Color ROSE_LIGHT = new Color(0xFFB4AB);
    public static final Color RED = new Color(0xDC2626);         // record
    public static final Color GREEN = new Color(0x22C55E);       // OK, signal
    public static final Color WARNING = new Color(0xF59E0B);
    public static final Color ERROR_TEXT = new Color(0xFFB4AB);

    /** Track colours in order: amber, teal, sky, rose, then again. */
    private static final Color[][] TRACK_COLORS = {
            {AMBER, AMBER_LIGHT}, {TEAL, TEAL_LIGHT}, {SKY, SKY_LIGHT}, {ROSE, ROSE_LIGHT}};

    /** Strong colour of the n-th track (clip header, dot, fader fill). */
    public static Color trackColor(int index) { return TRACK_COLORS[Math.floorMod(index, TRACK_COLORS.length)][0]; }

    /** Light colour of the n-th track (waveform, knob pointer). */
    public static Color trackLight(int index) { return TRACK_COLORS[Math.floorMod(index, TRACK_COLORS.length)][1]; }

    /** Same colour with alpha 0..1, for the "/60" style borders of the design. */
    public static Color alpha(Color c, float a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(a * 255));
    }

    // ---- fonts ----
    // The design uses Space Grotesk (headings), Geist (text) and Space Mono (numbers).
    // They ship in the "fonts" folder (SIL Open Font License); without it the Windows fonts are used.

    private static final Font GROTESK_BOLD = load("SpaceGrotesk-Bold.ttf", "Segoe UI", Font.BOLD);
    private static final Font GEIST = load("Geist-Regular.ttf", "Segoe UI", Font.PLAIN);
    private static final Font GEIST_SEMIBOLD = load("Geist-SemiBold.ttf", "Segoe UI Semibold", Font.PLAIN);
    private static final Font MONO = load("SpaceMono-Regular.ttf", "Consolas", Font.PLAIN);
    private static final Font MONO_BOLD = load("SpaceMono-Bold.ttf", "Consolas", Font.BOLD);
    public static final Font ICONS = load("MaterialIconsOutlined-Regular.otf", "Segoe UI Symbol", Font.PLAIN);

    private static Font load(String file, String fallback, int fallbackStyle) {
        File f = fontFile(file);
        if (f != null) {
            try {
                Font font = Font.createFont(Font.TRUETYPE_FONT, f); // also reads the .otf icon font
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
                return font;
            } catch (Exception e) {
                System.err.println("Font " + file + ": " + e);
            }
        }
        return new Font(fallback, fallbackStyle, 12);
    }

    /** fonts\ next to the program: the working folder (run.bat) or the folder above "out". */
    private static File fontFile(String name) {
        File f = new File("fonts", name);
        if (f.isFile()) return f;
        try {
            File code = new File(Theme.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            f = new File(code.getParentFile(), "fonts" + File.separator + name);
            if (f.isFile()) return f;
        } catch (Exception ignored) {
            // no code source: fall back to the Windows font
        }
        return null;
    }

    /** Headings: Space Grotesk bold. */
    public static Font headline(float size) { return GROTESK_BOLD.deriveFont(size); }

    /** Body text: Geist; bold means Geist SemiBold (the design's labels and buttons). */
    public static Font font(int style, float size) {
        return (style & Font.BOLD) != 0 ? GEIST_SEMIBOLD.deriveFont(size) : GEIST.deriveFont(size);
    }

    /** Numbers (time, dB, file names): Space Mono. */
    public static Font mono(float size) { return MONO.deriveFont(size); }

    public static Font monoBold(float size) { return MONO_BOLD.deriveFont(size); }

    // The design's type scale.
    public static final Font HEADLINE_LG = headline(22);
    public static final Font HEADLINE_MD = headline(16);
    public static final Font TITLE_SM = headline(14);
    public static final Font BODY_MD = font(Font.PLAIN, 13);
    public static final Font BODY_SM = font(Font.PLAIN, 12);
    public static final Font LABEL_LG = font(Font.BOLD, 13);
    public static final Font LABEL_SM = font(Font.PLAIN, 12);
    public static final Font MONO_LG = monoBold(20);
    public static final Font MONO_MD = mono(13);
    public static final Font MONO_SM = mono(12);
    public static final Font DISPLAY = monoBold(36);

    public static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g2;
    }

    /**
     * Wraps text in HTML with a fixed width (in screen pixels) so long sentences break into
     * lines instead of being cut off. Swing's HTML counts a CSS "px" as 1.3 screen pixels,
     * hence the division.
     */
    public static String wrap(String text, int width) {
        return "<html><body style='width:" + Math.round(width / 1.3f) + "px'>" + text + "</body></html>";
    }

    /** 1 px line border with a little padding inside, the look of every input in the design. */
    public static Border field(int padV, int padH) {
        return BorderFactory.createCompoundBorder(new guitarstudio.ui.widgets.LineBorder(LINE, 4),
                BorderFactory.createEmptyBorder(padV, padH, padV, padH));
    }

    /**
     * Dark Swing defaults: a flat Metal look with our colours, so text fields, lists, menus,
     * message boxes and file dialogs match the design. Call before any window is created.
     */
    public static void install() {
        MetalLookAndFeel.setCurrentTheme(new DarkMetal());
        try {
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception e) {
            System.err.println("Look and feel: " + e);
        }
        FontUIResource body = new FontUIResource(BODY_MD);
        for (String k : new String[]{"Label.font", "ComboBox.font", "CheckBox.font", "RadioButton.font", "TextField.font",
                "Spinner.font", "FormattedTextField.font", "PasswordField.font", "TextArea.font", "MenuItem.font", "Menu.font",
                "CheckBoxMenuItem.font", "RadioButtonMenuItem.font", "PopupMenu.font", "OptionPane.messageFont",
                "OptionPane.buttonFont", "ToolTip.font", "List.font", "Button.font", "ToggleButton.font", "Slider.font",
                "Table.font", "TableHeader.font", "Tree.font", "TitledBorder.font", "ProgressBar.font", "ScrollPane.font",
                "Viewport.font", "TabbedPane.font", "FileChooser.listFont", "MenuBar.font", "EditorPane.font", "TextPane.font"}) {
            UIManager.put(k, body);
        }
        // our own window frame and title bar (logo, colours, buttons) for every window and dialog
        UIManager.put("RootPaneUI", guitarstudio.ui.widgets.FlatRootPaneUI.class.getName());
        javax.swing.JFrame.setDefaultLookAndFeelDecorated(true);
        javax.swing.JDialog.setDefaultLookAndFeelDecorated(true);
        javax.swing.JOptionPane.getRootFrame().setIconImages(appIcons()); // owner of dialogs without a window
        if (!guitarstudio.i18n.Lang.english()) turkishTexts(); // English: Swing's own texts
        put("Label.foreground", TEXT);
        put("Panel.background", SURFACE);
        put("control", CONTAINER);
        put("TextField.background", SURFACE_LOWEST);
        put("TextField.foreground", TEXT);
        put("TextField.caretForeground", AMBER_LIGHT);
        put("TextField.selectionBackground", alpha(AMBER, 0.45f));
        put("TextField.selectionForeground", TEXT);
        put("TextField.inactiveForeground", TEXT_MUTED);
        put("FormattedTextField.background", SURFACE_LOWEST);
        put("FormattedTextField.foreground", TEXT);
        put("FormattedTextField.caretForeground", AMBER_LIGHT);
        put("FormattedTextField.selectionBackground", alpha(AMBER, 0.45f));
        UIManager.put("TextField.border", field(7, 12));
        UIManager.put("FormattedTextField.border", field(7, 12));
        put("ComboBox.background", SURFACE_LOWEST);
        put("ComboBox.foreground", TEXT);
        put("ComboBox.selectionBackground", CONTAINER_HIGHEST);
        put("ComboBox.selectionForeground", TEXT);
        put("ComboBox.disabledForeground", TEXT_MUTED);
        put("ComboBox.disabledBackground", CONTAINER);
        UIManager.put("ComboBoxUI", guitarstudio.ui.widgets.FlatComboBoxUI.class.getName());
        UIManager.put("ScrollBarUI", guitarstudio.ui.widgets.FlatScrollBarUI.class.getName());
        UIManager.put("SliderUI", guitarstudio.ui.widgets.FlatSliderUI.class.getName());
        UIManager.put("ProgressBarUI", javax.swing.plaf.basic.BasicProgressBarUI.class.getName());
        put("ProgressBar.background", SURFACE_LOWEST);
        put("ProgressBar.foreground", AMBER);
        UIManager.put("ProgressBar.border", new guitarstudio.ui.widgets.LineBorder(LINE, 4));
        put("List.background", SURFACE_LOWEST);
        put("List.foreground", TEXT);
        put("List.selectionBackground", CONTAINER_HIGHEST);
        put("List.selectionForeground", AMBER_LIGHT);
        put("ScrollPane.background", SURFACE);
        put("Viewport.background", SURFACE);
        UIManager.put("ScrollPane.border", BorderFactory.createEmptyBorder());
        put("CheckBox.foreground", TEXT);
        put("CheckBox.background", SURFACE);
        UIManager.put("CheckBox.icon", new guitarstudio.ui.widgets.CheckIcon(AMBER));
        put("CheckBoxMenuItem.foreground", TEXT);
        put("PopupMenu.background", CONTAINER);
        UIManager.put("PopupMenu.border", BorderFactory.createCompoundBorder(
                new guitarstudio.ui.widgets.LineBorder(LINE, 0), BorderFactory.createEmptyBorder(4, 0, 4, 0)));
        for (String m : new String[]{"MenuItem", "Menu", "CheckBoxMenuItem", "RadioButtonMenuItem"}) {
            put(m + ".background", CONTAINER);
            put(m + ".foreground", TEXT);
            put(m + ".selectionBackground", CONTAINER_HIGHEST);
            put(m + ".selectionForeground", AMBER_LIGHT);
            put(m + ".disabledForeground", TEXT_MUTED);
            put(m + ".acceleratorForeground", TEXT_MUTED);
            UIManager.put(m + ".border", BorderFactory.createEmptyBorder(6, 10, 6, 14));
        }
        put("Separator.foreground", LINE);
        put("Separator.background", CONTAINER);
        put("ToolTip.background", CONTAINER_HIGHEST);
        put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(
                new guitarstudio.ui.widgets.LineBorder(OUTLINE, 0), BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        put("OptionPane.background", CONTAINER);
        // message box icons in the design's style instead of Metal's
        UIManager.put("OptionPane.warningIcon", new guitarstudio.ui.widgets.Glyph(guitarstudio.ui.widgets.Glyph.WARNING, 36, AMBER));
        UIManager.put("OptionPane.errorIcon", new guitarstudio.ui.widgets.Glyph(guitarstudio.ui.widgets.Glyph.ERROR, 36, RED));
        UIManager.put("OptionPane.informationIcon", new guitarstudio.ui.widgets.Glyph(guitarstudio.ui.widgets.Glyph.INFO, 36, TEAL_LIGHT));
        UIManager.put("OptionPane.questionIcon", new guitarstudio.ui.widgets.Glyph(guitarstudio.ui.widgets.Glyph.HELP, 36, TEAL_LIGHT));
        UIManager.put("OptionPane.border", BorderFactory.createEmptyBorder(18, 18, 14, 18));
        UIManager.put("OptionPane.buttonAreaBorder", BorderFactory.createEmptyBorder(14, 0, 0, 0));
        put("OptionPane.messageForeground", TEXT);
        put("Button.background", CONTAINER_HIGH);
        put("Button.foreground", TEXT);
        put("Button.select", CONTAINER_HIGHEST);
        UIManager.put("Button.border", BorderFactory.createCompoundBorder(
                new guitarstudio.ui.widgets.LineBorder(LINE, 4), BorderFactory.createEmptyBorder(6, 16, 6, 16)));
        UIManager.put("Button.gradient", null);
        UIManager.put("ToggleButton.gradient", null);
        put("Spinner.background", SURFACE_LOWEST);
        put("Spinner.foreground", TEXT);
        UIManager.put("Spinner.border", new guitarstudio.ui.widgets.LineBorder(LINE, 4));
        UIManager.put("Spinner.arrowButtonBorder", BorderFactory.createEmptyBorder());
        put("Table.background", SURFACE_LOWEST);
        put("Table.foreground", TEXT);
        put("Table.gridColor", LINE);
        put("Table.selectionBackground", CONTAINER_HIGHEST);
        put("Table.selectionForeground", AMBER_LIGHT);
        put("TableHeader.background", CONTAINER);
        put("TableHeader.foreground", TEXT_MUTED);
        put("Slider.background", SURFACE);
        put("TitledBorder.titleColor", TEXT_MUTED);
    }

    /** Message boxes and file dialogs in Turkish (Swing's own texts are English). */
    private static void turkishTexts() {
        String[][] texts = {
                {"OptionPane.okButtonText", "Tamam"}, {"OptionPane.cancelButtonText", "Vazgeç"},
                {"OptionPane.yesButtonText", "Evet"}, {"OptionPane.noButtonText", "Hayır"},
                {"OptionPane.inputDialogTitle", "Giriş"}, {"OptionPane.messageDialogTitle", "Mesaj"},
                {"OptionPane.titleText", "Seçim"},
                {"FileChooser.lookInLabelText", "Bakılacak yer:"}, {"FileChooser.saveInLabelText", "Kaydedilecek yer:"},
                {"FileChooser.fileNameLabelText", "Dosya adı:"}, {"FileChooser.folderNameLabelText", "Klasör adı:"},
                {"FileChooser.filesOfTypeLabelText", "Dosya türü:"},
                {"FileChooser.openButtonText", "Aç"}, {"FileChooser.saveButtonText", "Kaydet"},
                {"FileChooser.cancelButtonText", "Vazgeç"}, {"FileChooser.directoryOpenButtonText", "Aç"},
                {"FileChooser.updateButtonText", "Yenile"}, {"FileChooser.helpButtonText", "Yardım"},
                {"FileChooser.openDialogTitleText", "Aç"}, {"FileChooser.saveDialogTitleText", "Kaydet"},
                {"FileChooser.acceptAllFileFilterText", "Tüm dosyalar"},
                {"FileChooser.upFolderToolTipText", "Üst klasör"}, {"FileChooser.homeFolderToolTipText", "Ana klasör"},
                {"FileChooser.newFolderToolTipText", "Yeni klasör"}, {"FileChooser.listViewButtonToolTipText", "Liste"},
                {"FileChooser.detailsViewButtonToolTipText", "Ayrıntılar"},
                {"FileChooser.openButtonToolTipText", "Seçili dosyayı aç"}, {"FileChooser.saveButtonToolTipText", "Seçili dosyaya kaydet"},
                {"FileChooser.cancelButtonToolTipText", "Pencereyi kapat"},
                {"FileChooser.directoryOpenButtonToolTipText", "Seçili klasörü aç"},
                {"FileChooser.newFolderErrorText", "Klasör oluşturulamadı"},
                {"FileChooser.fileNameHeaderText", "Ad"}, {"FileChooser.fileSizeHeaderText", "Boyut"},
                {"FileChooser.fileTypeHeaderText", "Tür"}, {"FileChooser.fileDateHeaderText", "Değiştirilme"},
                {"FileChooser.fileAttrHeaderText", "Öznitelik"},
                {"FileChooser.viewMenuLabelText", "Görünüm"}, {"FileChooser.refreshActionLabelText", "Yenile"},
                {"FileChooser.newFolderActionLabelText", "Yeni klasör"}, {"FileChooser.listViewActionLabelText", "Liste"},
                {"FileChooser.detailsViewActionLabelText", "Ayrıntılar"}};
        for (String[] t : texts) UIManager.put(t[0], t[1]);
        // no underlined letters (mnemonics) in the dialogs
        for (String k : new String[]{"FileChooser.lookInLabelMnemonic", "FileChooser.saveInLabelMnemonic", "FileChooser.fileNameLabelMnemonic",
                "FileChooser.folderNameLabelMnemonic", "FileChooser.filesOfTypeLabelMnemonic", "FileChooser.openButtonMnemonic",
                "FileChooser.saveButtonMnemonic", "FileChooser.cancelButtonMnemonic", "FileChooser.directoryOpenButtonMnemonic",
                "OptionPane.okButtonMnemonic", "OptionPane.cancelButtonMnemonic", "OptionPane.yesButtonMnemonic", "OptionPane.noButtonMnemonic"}) {
            UIManager.put(k, "0");
        }
    }

    // ---- the logo: an amber rounded square with the sound-wave sign ----

    /** Paints the logo at x, y with the given size. */
    public static void paintLogo(java.awt.Graphics g0, int x, int y, int size) {
        java.awt.Graphics2D g = smooth(g0);
        g.setColor(AMBER);
        int arc = Math.max(4, size / 4);
        g.fillRoundRect(x, y, size, size, arc, arc);
        new guitarstudio.ui.widgets.Glyph(guitarstudio.ui.widgets.Glyph.EQUALIZER, Math.round(size * 0.66f), ON_AMBER)
                .paintIcon(null, g, x + Math.round(size * 0.17f), y + Math.round(size * 0.17f));
        g.dispose();
    }

    /** The logo as an icon (title bars). */
    public static javax.swing.Icon logoIcon(int size) {
        return new javax.swing.Icon() {
            @Override public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) { paintLogo(g, x, y, size); }
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
        };
    }

    private static java.util.List<java.awt.Image> appIcons;

    /** The logo in the sizes Windows asks for (taskbar, Alt+Tab, window corner). */
    public static synchronized java.util.List<java.awt.Image> appIcons() {
        if (appIcons == null) {
            java.util.List<java.awt.Image> list = new java.util.ArrayList<>();
            for (int size : new int[]{16, 20, 24, 32, 40, 48, 64, 128, 256}) {
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                java.awt.Graphics2D g = img.createGraphics();
                paintLogo(g, 0, 0, size);
                g.dispose();
                list.add(img);
            }
            appIcons = list;
        }
        return appIcons;
    }

    private static void put(String key, Color c) { UIManager.put(key, new ColorUIResource(c)); }

    /** Metal colours mapped to the dark palette, so even dialogs we do not draw ourselves are dark. */
    private static final class DarkMetal extends DefaultMetalTheme {
        private static final ColorUIResource P1 = new ColorUIResource(OUTLINE);
        private static final ColorUIResource P2 = new ColorUIResource(CONTAINER_HIGHEST);
        private static final ColorUIResource P3 = new ColorUIResource(new Color(0x3A3D44));
        private static final ColorUIResource S1 = new ColorUIResource(LINE);
        private static final ColorUIResource S2 = new ColorUIResource(CONTAINER_HIGH);
        private static final ColorUIResource S3 = new ColorUIResource(CONTAINER);

        @Override public String getName() { return "GuitarStudio"; }
        @Override protected ColorUIResource getPrimary1() { return P1; }
        @Override protected ColorUIResource getPrimary2() { return P2; }
        @Override protected ColorUIResource getPrimary3() { return P3; }
        @Override protected ColorUIResource getSecondary1() { return S1; }
        @Override protected ColorUIResource getSecondary2() { return S2; }
        @Override protected ColorUIResource getSecondary3() { return S3; }
        @Override protected ColorUIResource getBlack() { return new ColorUIResource(TEXT); }
        @Override protected ColorUIResource getWhite() { return new ColorUIResource(SURFACE_LOWEST); }
        @Override public ColorUIResource getControlTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getSystemTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getUserTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getMenuForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getInactiveControlTextColor() { return new ColorUIResource(TEXT_MUTED); }
        @Override public ColorUIResource getInactiveSystemTextColor() { return new ColorUIResource(TEXT_MUTED); }
        @Override public ColorUIResource getHighlightedTextColor() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getWindowTitleForeground() { return new ColorUIResource(TEXT); }
        @Override public ColorUIResource getControlHighlight() { return S2; }
        @Override public FontUIResource getControlTextFont() { return new FontUIResource(LABEL_LG); }
        @Override public FontUIResource getSystemTextFont() { return new FontUIResource(BODY_MD); }
        @Override public FontUIResource getUserTextFont() { return new FontUIResource(BODY_MD); }
        @Override public FontUIResource getMenuTextFont() { return new FontUIResource(BODY_MD); }
        @Override public FontUIResource getWindowTitleFont() { return new FontUIResource(LABEL_LG); }
        @Override public FontUIResource getSubTextFont() { return new FontUIResource(BODY_SM); }
    }

    // ---- text helpers ----

    /** Long folder paths shortened to the last two parts, e.g. "...\\GuitarStudio\\project-01". */
    public static String shortPath(File f) {
        if (f == null) return "";
        File parent = f.getParentFile();
        return parent == null ? f.getAbsolutePath() : "...\\" + parent.getName() + "\\" + f.getName();
    }

    /** "-2,4" style decibel text; very low levels show as "-∞". */
    public static String db(float db) {
        if (db <= -59.9f) return "-∞";
        return String.format(java.util.Locale.ROOT, "%.1f", db).replace('.', guitarstudio.i18n.Lang.decimalMark());
    }

    /** Linear peak to dB (-60 for silence). */
    public static float toDb(float peak) {
        return peak <= 0.001f ? -60f : (float) (20 * Math.log10(peak));
    }

    /** mm:ss.mmm */
    public static String time(long samples, int sampleRate) {
        double s = Math.max(0, samples) / (double) sampleRate;
        int m = (int) (s / 60);
        double rest = s - m * 60;
        return String.format(java.util.Locale.ROOT, "%02d:%06.3f", m, rest);
    }
}

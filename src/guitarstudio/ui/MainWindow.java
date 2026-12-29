package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.text.JTextComponent;

/** The window: top bar, the four screens and a status line at the bottom. */
public final class MainWindow extends JFrame {

    private final Studio studio;
    private final TopBar topBar;
    private final CardLayout cards = new CardLayout();
    private final JPanel screens = new JPanel(cards);
    private final RecordScreen recordScreen;
    private final MixerScreen mixerScreen;
    private final DevicesScreen devicesScreen;
    private final ExportScreen exportScreen;
    private final EffectsScreen effectsScreen;
    private final SettingsScreen settingsScreen;
    private final TunerScreen tunerScreen;
    private final JLabel statusLine = Ui.text(" ", Theme.MONO_SM, Theme.TEXT_MUTED);
    private final JLabel statusInfo = Ui.text(" ", Theme.MONO_SM, Theme.TEXT_MUTED);
    private String current = "record";

    public MainWindow(Studio studio) {
        super("GuitarStudio");
        this.studio = studio;
        studio.setWindow(this);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        // the top bar is the title bar (logo, drag, window buttons); see FlatRootPaneUI
        getRootPane().putClientProperty(guitarstudio.ui.widgets.FlatRootPaneUI.OWN_TITLE_BAR, Boolean.TRUE);
        setIconImages(Theme.appIcons());
        setMinimumSize(new Dimension(1100, 700));
        setSize(1440, 900);
        setLocationRelativeTo(null);
        getContentPane().setBackground(Theme.SURFACE);

        topBar = new TopBar(studio, this::show);
        recordScreen = new RecordScreen(studio);
        mixerScreen = new MixerScreen(studio);
        devicesScreen = new DevicesScreen(studio);
        exportScreen = new ExportScreen(studio);
        effectsScreen = new EffectsScreen(studio);
        settingsScreen = new SettingsScreen(studio);
        tunerScreen = new TunerScreen(studio);
        screens.setBackground(Theme.SURFACE);
        screens.add(recordScreen, "record");
        screens.add(mixerScreen, "mixer");
        screens.add(devicesScreen, "devices");
        screens.add(exportScreen, "export");
        screens.add(effectsScreen, "effects");
        screens.add(settingsScreen, "settings");
        screens.add(new HelpScreen(), "help");
        screens.add(tunerScreen, "tuner");
        // the screens take the keyboard focus when you click outside a text box, so the
        // shortcuts work again after typing a BPM or a track name
        screens.setFocusable(true);
        studio.setScreenSwitcher(this::show);

        // status bar: last message on the left, sample rate and driver type on the right
        JPanel status = new JPanel(new BorderLayout(16, 0));
        status.setBackground(Theme.SURFACE_LOWEST);
        status.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(4, 16, 4, 16)));
        status.add(statusLine, BorderLayout.CENTER);
        status.add(statusInfo, BorderLayout.EAST);
        studio.onMessage(m -> {
            statusLine.setText(m);
            statusLine.setToolTipText(m);
        });

        setLayout(new BorderLayout());
        add(topBar, BorderLayout.NORTH);
        add(screens, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        show("record");

        installShortcuts();

        // Refresh clock, meters and playhead ~30 times per second.
        new Timer(33, e -> {
            topBar.tick();
            statusInfo.setText(engineInfo());
            switch (current) {
                case "record": recordScreen.tick(); break;
                case "mixer": mixerScreen.tick(); break;
                case "devices": devicesScreen.tick(); break;
                case "effects": effectsScreen.tick(); break;
                case "tuner": tunerScreen.tick(); break;
                default: break;
            }
        }).start();

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { exit(); }
            @Override public void windowOpened(WindowEvent e) { focusScreens(); } // not the BPM box
        });
    }

    public void show(String id) {
        current = id;
        cards.show(screens, id);
        topBar.setActiveTab(id);
        if (id.equals("export")) exportScreen.analyse();
        // the tuner mutes every output while it is shown, like a tuner pedal
        if (id.equals("tuner")) tunerScreen.start();
        else tunerScreen.stop();
    }

    public DevicesScreen devices() { return devicesScreen; }

    /** Takes the keyboard focus away from text boxes, so the shortcuts work. */
    public void focusScreens() { screens.requestFocusInWindow(); }

    /** Ui helper: give the focus back to the screens of the window c is in. */
    static void focusScreens(java.awt.Component c) {
        java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(c);
        if (w instanceof MainWindow) ((MainWindow) w).focusScreens();
    }

    /** "48 kHz · 32-bit · ASIO" for the right side of the status bar. */
    private String engineInfo() {
        var e = studio.engine;
        if (!e.isRunning()) return tr("Ses kartı bağlı değil");
        return TopBar.khz(e.sampleRate()) + tr(" kHz · 32-bit kayıt · ") + (e.isAsio() ? "ASIO" : "WASAPI");
    }

    /**
     * Global keys (see Shortcuts; the user can change them on the Ayarlar screen).
     * A KeyEventDispatcher sees every key press before the components, so the keys work
     * on every screen. Typing in a text box (track name, BPM...) is never hijacked.
     */
    private void installShortcuts() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED || !isActive()) return false;
            if (Shortcuts.isModifierKey(e.getKeyCode())) return false;
            java.util.function.Consumer<javax.swing.KeyStroke> capture = Shortcuts.capture;
            if (capture != null) { // the Ayarlar screen waits for a new key
                capture.accept(Shortcuts.of(e));
                return true;
            }
            java.awt.Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (focus instanceof JTextComponent && ((JTextComponent) focus).isEditable()) return false;
            javax.swing.KeyStroke k = Shortcuts.of(e);
            String action = Shortcuts.actionFor(k);
            if (action != null) {
                run(action);
                return true;
            }
            String stored = k.toString();
            for (guitarstudio.tone.ToneLibrary.Entry t : studio.tones.entries()) {
                if (stored.equals(t.key)) {
                    studio.selectTone(studio.toneTrack(), t);
                    return true;
                }
            }
            return false;
        });
        // a click anywhere but in a text box takes the focus out of the text box
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(ev -> {
            if (ev.getID() != java.awt.event.MouseEvent.MOUSE_PRESSED) return;
            Object src = ev.getSource();
            if (!(src instanceof java.awt.Component) || src instanceof JTextComponent) return;
            java.awt.Component c = (java.awt.Component) src;
            if (javax.swing.SwingUtilities.getWindowAncestor(c) != this && c != this) return;
            java.awt.Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (focus instanceof JTextComponent) focusScreens();
        }, java.awt.AWTEvent.MOUSE_EVENT_MASK);
    }

    private void run(String action) {
        switch (action) {
            case "play": studio.togglePlay(); break;
            case "record": studio.record(); break;
            case "start": studio.toStart(); break;
            case "split": studio.splitAtPlayhead(); break;
            case "delete":
                if (studio.selectedClip == null && studio.selectedVideo != null) studio.deleteVideo(studio.selectedVideo);
                else if (studio.selectedClip == null) studio.message(tr("Silinecek kayıt seçili değil: önce kayda tıkla."));
                else studio.deleteSelectedClip();
                break;
            case "undo": studio.undo(); break;
            case "save": studio.save(); break;
            case "metronome":
                studio.project.metronome = !studio.project.metronome;
                studio.project.changed();
                studio.message(studio.project.metronome ? tr("Metronom açık") : tr("Metronom kapalı"));
                break;
            case "nextTone": studio.stepTone(1); break;
            case "prevTone": studio.stepTone(-1); break;
            case "looper": studio.looperKey(false); break;
            case "looperStop": studio.looperKey(true); break;
            default: break;
        }
    }

    private void exit() {
        if (!studio.confirmEndLive()) return;
        if (!studio.leaveScratch()) return; // "Projesiz çal" with recordings: keep them?
        if (studio.engine.isPlaying()) studio.stop();
        studio.endLive();
        studio.saveQuietly();
        studio.shutdown();
        dispose();
        guitarstudio.plugin.vst.VstPlugin.exitProcess(0);
    }

    /**
     * Closes the program like exit() and starts it again (after a language change): straight
     * back into the same project, or into "Projesiz çal". Returns false if the user stayed.
     */
    public boolean restart() {
        if (!studio.confirmEndLive()) return false;
        if (!studio.leaveScratch()) return false;
        if (studio.engine.isPlaying()) studio.stop();
        studio.endLive();
        boolean free = studio.project.scratch;
        java.io.File file = studio.project.folder == null || free ? null
                : new java.io.File(studio.project.folder, guitarstudio.project.ProjectStore.FILE_NAME);
        studio.saveQuietly();
        studio.shutdown(); // the sound card is free before the new program connects
        dispose();
        try {
            new ProcessBuilder(guitarstudio.Main.restartCommand(file, free))
                    .directory(new java.io.File(System.getProperty("user.dir"))).start();
        } catch (java.io.IOException e) {
            javax.swing.JOptionPane.showMessageDialog(null, e.getMessage(), "GuitarStudio", javax.swing.JOptionPane.ERROR_MESSAGE);
        }
        guitarstudio.plugin.vst.VstPlugin.exitProcess(0);
        return true;
    }
}

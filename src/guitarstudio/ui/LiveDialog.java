package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Window;
import java.io.File;
import java.util.List;
import java.util.prefs.Preferences;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import guitarstudio.audio.YouTubeImport;
import guitarstudio.live.FFmpeg;
import guitarstudio.live.LivePlatform;
import guitarstudio.live.LiveStream;
import guitarstudio.live.Secret;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.video.Camera;

/** The "Canlı yayın" window: platform, stream key, picture, a 10 second check, start and stop. */
final class LiveDialog extends JDialog {

    private static final Preferences PREFS = Preferences.userRoot().node("guitarstudio");
    private static final int WIDTH = 500;
    private static final int[] KBPS = {2500, 4000, 6000};
    private static final int[] DELAYS = {0, 50, 80, 120, 160, 200, 250, 300, 400, 500};
    private static LiveDialog open;

    private final Studio studio;
    private final JComboBox<LivePlatform> platform = new JComboBox<>(LivePlatform.values());
    private final JTextField server = new JTextField();
    private final JPasswordField key = new JPasswordField();
    private final char hidden = key.getEchoChar();
    private final JLabel help = Ui.text("", Theme.BODY_SM, Theme.TEXT_MUTED);
    private final JComboBox<String> shape = new JComboBox<>(new String[]{tr("Yatay (16:9)"), tr("Dikey (9:16)")});
    private final JComboBox<String> quality = new JComboBox<>(new String[]{tr("2,5 Mbit/s"), tr("4 Mbit/s"), tr("6 Mbit/s")});
    private final JComboBox<String> delay = new JComboBox<>();
    private final JLabel cameraText = Ui.text("", Theme.BODY_MD, Theme.TEXT);
    private final FlatButton cameraButton = FlatButton.secondary(tr("Kamerayı aç")).icon(Glyph.CAMERA, 16, Theme.TEXT);
    private final Ui.Dot dot = new Ui.Dot(Theme.OUTLINE, 10);
    private final JLabel status = Ui.text("", Theme.BODY_MD, Theme.TEXT);
    private final FlatButton check = FlatButton.secondary(tr("Yayını dene (10 sn)")).height(40);
    private final FlatButton go = FlatButton.primary(tr("Yayını başlat")).height(40);
    private boolean preparing;          // FFmpeg is being downloaded or the check is running
    private String note;                // progress or result shown while not on air

    static void open(Component parent, Studio studio) {
        if (open == null) open = new LiveDialog(SwingUtilities.getWindowAncestor(parent), studio);
        open.refresh();
        open.setVisible(true);
        open.toFront();
    }

    /** "12:34" or "1:02:03" */
    static String clock(long s) {
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%02d:%02d", s / 60, s % 60);
    }

    private LiveDialog(Window owner, Studio studio) {
        super(owner, tr("Canlı yayın"));
        this.studio = studio;
        setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE); // a stream goes on without the window

        JPanel p = Ui.column();
        p.setOpaque(true);
        p.setBackground(Theme.CONTAINER);
        p.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        JPanel state = Ui.border(8, 0);
        state.add(dot, BorderLayout.WEST);
        state.add(status, BorderLayout.CENTER);
        state.setBorder(Ui.lineBelow(12));
        p.add(Ui.full(state));
        p.add(Ui.gap(12));
        p.add(Ui.field(tr("Platform"), platform));
        p.add(Ui.gap(8));
        p.add(Ui.full(help));
        p.add(Ui.gap(12));
        server.setFont(Theme.MONO_SM);
        server.setBorder(Theme.field(6, 8));
        p.add(Ui.field(tr("Sunucu adresi"), server));
        p.add(Ui.gap(12));
        key.setFont(Theme.MONO_SM);
        key.setBorder(Theme.field(6, 8));
        key.setBackground(server.getBackground());
        key.setForeground(server.getForeground());
        key.setCaretColor(Theme.TEXT);
        FlatButton show = FlatButton.secondary(tr("Göster"));
        show.addActionListener(e -> {
            boolean on = key.getEchoChar() != 0;
            key.setEchoChar(on ? (char) 0 : hidden);
            show.setText(on ? tr("Gizle") : tr("Göster"));
        });
        JPanel keyRow = Ui.border(8, 0);
        keyRow.add(key, BorderLayout.CENTER);
        keyRow.add(show, BorderLayout.EAST);
        p.add(Ui.field(tr("Yayın anahtarı (kimseyle paylaşma)"), keyRow));
        p.add(Ui.gap(12));
        for (int d : DELAYS) delay.addItem(d + " ms");
        shape.setToolTipText(tr("Yatay: YouTube, Twitch, Kick · Dikey: Instagram, TikTok"));
        quality.setToolTipText(tr("İnternetinin yükleme hızı bunun en az bir buçuk katı olmalı"));
        delay.setToolTipText(tr("Görüntü sesten geç geliyorsa artır, erken geliyorsa azalt. \"Yayını dene\" ile kontrol et."));
        JPanel picture = new JPanel(new GridLayout(1, 0, 12, 0));
        picture.setOpaque(false);
        picture.add(Ui.field(tr("Görüntü"), shape));
        picture.add(Ui.field(tr("Kalite"), quality));
        picture.add(Ui.field(tr("Ses gecikmesi"), delay));
        p.add(Ui.full(picture));
        p.add(Ui.gap(12));
        JPanel cam = Ui.border(8, 0);
        cam.add(cameraText, BorderLayout.CENTER);
        cam.add(cameraButton, BorderLayout.EAST);
        p.add(Ui.full(cam));
        p.add(Ui.gap(8));
        p.add(Ui.full(Ui.note(tr("Ses: tüm kanallar, tonlar ve pluginler (ana çıkış). Metronom yayına gitmez. Yayındayken Kaydet'e basarsan yayın da projeye kaydedilir."), WIDTH - 40)));
        p.add(Ui.gap(16));
        JPanel buttons = new JPanel(new GridLayout(1, 2, 12, 0));
        buttons.setOpaque(false);
        buttons.add(check);
        buttons.add(go);
        p.add(Ui.full(buttons, 40));

        int saved = PREFS.getInt("live.platform", 0);
        platform.setSelectedIndex(saved >= 0 && saved < platform.getItemCount() ? saved : 0);
        shape.setSelectedIndex(PREFS.getBoolean("live.vertical", false) ? 1 : 0);
        quality.setSelectedIndex(Math.max(0, Math.min(KBPS.length - 1, PREFS.getInt("live.quality", 1))));
        delay.setSelectedIndex(Math.max(0, Math.min(DELAYS.length - 1, PREFS.getInt("live.delay", 2))));
        fillPlatform();
        platform.addActionListener(e -> {
            fillPlatform();
            boolean phone = platform() == LivePlatform.INSTAGRAM || platform() == LivePlatform.TIKTOK;
            shape.setSelectedIndex(phone ? 1 : 0);
            pack();
        });
        cameraButton.addActionListener(e -> toggleCamera());
        check.addActionListener(e -> withFFmpeg(this::runCheck));
        go.addActionListener(e -> {
            if (studio.live() != null) end();
            else begin();
        });
        studio.onLiveChange(this::refresh);
        studio.onCameraChange(this::refresh);
        new Timer(500, e -> { if (isVisible()) refresh(); }).start();

        setContentPane(p);
        refresh();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    @Override public Dimension getPreferredSize() { return new Dimension(WIDTH, super.getPreferredSize().height); }

    private LivePlatform platform() { return (LivePlatform) platform.getSelectedItem(); }

    /** Instagram and TikTok give a new key for every stream: those are not kept. */
    private boolean keepsKey() { return platform() != LivePlatform.INSTAGRAM && platform() != LivePlatform.TIKTOK; }

    private void fillPlatform() {
        LivePlatform pf = platform();
        help.setText(Theme.wrap(pf.help(), WIDTH - 40));
        server.setText(pf.server.isEmpty() ? PREFS.get("live." + pf.name() + ".server", "") : pf.server);
        key.setText(Secret.reveal(PREFS.get("live." + pf.name() + ".key", "")));
    }

    private void save() {
        LivePlatform pf = platform();
        PREFS.putInt("live.platform", platform.getSelectedIndex());
        PREFS.putBoolean("live.vertical", shape.getSelectedIndex() == 1);
        PREFS.putInt("live.quality", quality.getSelectedIndex());
        PREFS.putInt("live.delay", delay.getSelectedIndex());
        if (!keepsKey()) return;
        if (pf.server.isEmpty()) PREFS.put("live." + pf.name() + ".server", server.getText().trim());
        PREFS.put("live." + pf.name() + ".key", Secret.protect(keyText()));
    }

    private String keyText() { return new String(key.getPassword()).trim(); }

    private void refresh() {
        LiveStream s = studio.live();
        boolean on = s != null, free = !on && !preparing;
        for (Component c : new Component[]{platform, server, key, shape, quality, delay}) c.setEnabled(free);
        check.setEnabled(free);
        go.setEnabled(!preparing && (!on || !s.stopping()));
        go.setText(on ? tr("Yayını bitir") : tr("Yayını başlat"));
        go.setColors(on ? Theme.RED : Theme.AMBER, on ? java.awt.Color.WHITE : Theme.ON_AMBER);

        String text;
        java.awt.Color color = Theme.OUTLINE;
        if (on && s.stopping()) {
            color = Theme.WARNING;
            text = tr("Yayın bitiriliyor...");
        } else if (on) {
            switch (s.state()) {
                case LIVE:
                    color = s.slow() ? Theme.WARNING : Theme.RED;
                    text = s.slow() ? tr("Yayında {0}, ama internet ya da bilgisayar yetişemiyor: kaliteyi düşür.", clock(s.seconds()))
                            : tr("Yayında: {0}  ·  {1}", platform(), clock(s.seconds()));
                    break;
                case RECONNECTING:
                    color = Theme.WARNING;
                    text = tr("Bağlantı koptu, yeniden bağlanılıyor...");
                    break;
                default:
                    color = Theme.WARNING;
                    text = tr("Platforma bağlanılıyor...");
                    break;
            }
        } else if (note != null) {
            text = note;
        } else if (studio.lastLive() != null && studio.lastLive().state() == LiveStream.State.FAILED) {
            color = Theme.ERROR_TEXT;
            text = studio.lastLive().error();
        } else {
            text = tr("Yayında değil");
        }
        dot.setColor(color);
        String html = Theme.wrap(text, WIDTH - 70);
        if (!html.equals(status.getText())) {
            status.setText(html);
            pack();
        }
        Camera c = studio.camera();
        cameraText.setText(c != null ? (c.error() != null ? tr("Kamera durdu: {0}", c.error()) : tr("Kamera: {0}", c.name()))
                : studio.isCameraOpening() ? tr("Kamera açılıyor...") : tr("Kamera kapalı: görüntü yerine logo gider"));
        cameraButton.setText(c != null ? tr("Kapat") : tr("Kamerayı aç"));
        cameraButton.setEnabled(!studio.isCameraOpening());
    }

    /** Opens the first camera; another one is chosen on the record screen. */
    private void toggleCamera() {
        if (studio.camera() != null) {
            studio.setCamera(false, 0, null);
            return;
        }
        List<String> names = Camera.deviceNames();
        if (names.isEmpty()) {
            warn(tr("Kamera bulunamadı. Kamerayı tak (veya başka programda açıksa kapat) ve tekrar dene."));
            return;
        }
        studio.setCamera(true, 0, names.get(0));
    }

    private void warn(String text) { JOptionPane.showMessageDialog(this, text, tr("Canlı yayın"), JOptionPane.WARNING_MESSAGE); }

    private LiveStream.Settings settings(String url, File file) {
        boolean tall = shape.getSelectedIndex() == 1;
        return new LiveStream.Settings(url, file, tall ? 720 : 1280, tall ? 1280 : 720,
                KBPS[quality.getSelectedIndex()], DELAYS[delay.getSelectedIndex()]);
    }

    private void begin() {
        String problem = LivePlatform.problem(server.getText(), keyText());
        if (problem != null) {
            warn(problem);
            return;
        }
        if (!studio.engine.isRunning() && JOptionPane.showConfirmDialog(this, tr("Ses kartı bağlı değil: yayın sessiz olur.\nYine de başlatılsın mı?"),
                tr("Canlı yayın"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
        save();
        String url = LivePlatform.url(server.getText(), keyText());
        withFFmpeg(exe -> {
            note = null;
            studio.startLive(exe, settings(url, null));
        });
    }

    private void end() {
        if (JOptionPane.showConfirmDialog(this, tr("Canlı yayın bitirilsin mi?"), tr("Canlı yayın"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION) studio.stopLive();
    }

    /** Runs next on the UI thread with ffmpeg.exe; offers to download it when it is missing. */
    private void withFFmpeg(java.util.function.Consumer<File> next) {
        File exe = FFmpeg.find();
        if (exe != null) {
            next.accept(exe);
            return;
        }
        if (JOptionPane.showConfirmDialog(this,
                tr("Canlı yayın için ücretsiz FFmpeg programı gerekiyor (bir kez, yaklaşık 115 MB).\nŞu klasöre indirilsin mi?\n{0}", YouTubeImport.toolsFolder()),
                tr("Canlı yayın"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) return;
        busy(tr("FFmpeg indiriliyor..."));
        background(() -> {
            int[] last = {-1};
            File got = FFmpeg.download(f -> {
                int pct = (int) (f * 100);
                if (f >= 0 && pct != last[0]) {
                    last[0] = pct;
                    SwingUtilities.invokeLater(() -> busy(tr("FFmpeg indiriliyor: %{0}", pct)));
                }
            });
            SwingUtilities.invokeLater(() -> {
                done(null);
                next.accept(got);
            });
        });
    }

    /** Ten seconds through the same encoder into a local MP4, then opens it: nothing goes online. */
    private void runCheck(File exe) {
        save();
        File file = new File(new File(System.getProperty("java.io.tmpdir"), "GuitarStudio"), "yayin-denemesi.mp4");
        LiveStream.Settings s = settings(null, file);
        busy(tr("10 saniyelik deneme çekiliyor: çal ve kameraya bak (yayına gitmez)..."));
        background(() -> {
            java.nio.file.Files.createDirectories(file.getParentFile().toPath());
            LiveStream test = new LiveStream(exe, s, studio.engine.liveTap(), studio::camera, () -> {});
            test.start();
            long give = System.currentTimeMillis() + 40_000;
            while (test.active() && test.seconds() < 7 && System.currentTimeMillis() < give) Thread.sleep(100); // on air after 3 s
            test.stop();
            test.join(10_000);
            if (test.state() != LiveStream.State.STOPPED) throw new java.io.IOException(test.error());
            java.awt.Desktop.getDesktop().open(file);
            SwingUtilities.invokeLater(() -> done(tr("Deneme videosu açıldı. Ses görüntüden önce geliyorsa ses gecikmesini artır.")));
        });
    }

    private void busy(String text) {
        preparing = true;
        note = text;
        refresh();
    }

    private void done(String text) {
        preparing = false;
        note = text;
        refresh();
    }

    private void background(Studio.Task task) {
        Thread t = new Thread(() -> {
            try {
                task.run();
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> done(tr("Olmadı: {0}", e.getMessage())));
            }
        }, "live-prepare");
        t.setDaemon(true);
        t.start();
    }
}

package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import guitarstudio.model.Param;
import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.HFader;
import guitarstudio.ui.widgets.Meter;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Kayıt" screen: the arrange view with its toolbar, a quick level mixer underneath and a
 * rail on the right with the input level, what a recording will write (and the camera) and
 * the keyboard shortcuts.
 */
public final class RecordScreen extends JPanel {

    private static final int RAIL_W = 320;

    private final Studio studio;
    private final Timeline timeline;
    private final JPanel miniMixer = new JPanel(new GridLayout(0, 3, 12, 12));
    private final JScrollPane miniScroll;
    private final JLabel inputSub = Ui.text(" ", Theme.BODY_SM, Theme.TEXT_MUTED);
    private final JLabel inputPeak = Ui.text("-∞ dB", Theme.MONO_MD, Theme.TEXT_MUTED);
    private final JLabel armedValue = Ui.text("", Theme.font(java.awt.Font.BOLD, 12), Theme.TEXT);
    private final JLabel folderValue = Ui.text("", Theme.MONO_SM, Theme.TEXT);
    private final JLabel videoValue = Ui.text("video\\kamera-....mp4", Theme.MONO_SM, Theme.TEXT);
    private final JPanel videoRow;
    private final FlatButton deleteVideo = new FlatButton(tr("Sil"), Theme.CONTAINER_HIGH, Theme.TEXT_MUTED)
            .icon(Glyph.DELETE, 14, Theme.TEXT_MUTED).outline(Theme.LINE).height(22);
    private float peakHold;
    private long peakTime;

    public RecordScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);

        timeline = new Timeline(studio);
        JPanel main = new JPanel(new BorderLayout());
        main.setOpaque(false);
        main.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE));
        main.add(timeline, BorderLayout.CENTER);
        miniScroll = Ui.verticalScroll(miniMixer, null);
        miniScroll.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { arrangeMixer(); }
        });
        main.add(mixerDock(), BorderLayout.SOUTH);
        add(main, BorderLayout.CENTER);

        deleteVideo.setFont(Theme.LABEL_SM);
        deleteVideo.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 8));
        deleteVideo.setFocusable(false);
        deleteVideo.setToolTipText(tr("Gösterilen videoyu sil (MP4 dosyası da silinir, ses kalır)"));
        deleteVideo.addActionListener(e -> {
            guitarstudio.model.VideoTake[] vs = studio.project.videos();
            guitarstudio.model.VideoTake v = shownTake != null ? shownTake : vs.length > 0 ? vs[vs.length - 1] : null;
            if (v != null) studio.deleteVideo(v);
        });
        JPanel value = Ui.flow(6);
        value.add(videoValue);
        value.add(deleteVideo);
        videoRow = kv(tr("Video"), value);
        add(rail(), BorderLayout.EAST);

        studio.project.onChange(() -> SwingUtilities.invokeLater(this::rebuild));
        rebuild();
    }

    // ---- bottom: quick mixer ----

    private JComponent mixerDock() {
        JPanel dock = new JPanel(new BorderLayout(0, 12));
        dock.setBackground(Theme.SURFACE_LOW);
        dock.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        // header: title with its hint on the left, the tone switcher (processor display) on the
        // right with "Temizle" right under the display; the switcher shrinks with the window
        FlatButton clear = new FlatButton(tr("Temizle"), Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                .icon(Glyph.CLOSE, 14, Theme.TEXT_MUTED).outline(Theme.LINE).height(22);
        clear.setFont(Theme.LABEL_SM);
        clear.setFocusable(false);
        clear.setToolTipText(tr("Kanaldaki tonu kaldır: gitar temiz (efektsiz) çalar. Ton Tonlarım'da kalır."));
        clear.addActionListener(e -> studio.clearTone(studio.toneTrack()));
        ToneSwitcher switcher = new ToneSwitcher(studio, false, clear);
        JPanel titles = Ui.column();
        titles.add(Ui.left(Ui.text(tr("Mikser"), Theme.HEADLINE_MD, Theme.TEXT)));
        titles.add(Ui.gap(2));
        titles.add(Ui.left(Ui.text(tr("Hızlı seviye dengesi"), Theme.LABEL_SM, Theme.TEXT_MUTED)));
        JPanel head = new JPanel(null) {
            // titles on the left; the switcher on the right, at most 560 px, never under the titles
            @Override public void doLayout() {
                Dimension t = titles.getPreferredSize(), s = switcher.getPreferredSize();
                int h = getHeight();
                titles.setBounds(0, (h - t.height) / 2, t.width, t.height);
                int avail = getWidth() - t.width - 24;
                int w = Math.max(switcher.getMinimumSize().width, Math.min(560, avail));
                switcher.setBounds(getWidth() - w, (h - s.height) / 2, w, s.height);
            }
            @Override public Dimension getPreferredSize() {
                return new Dimension(400, Math.max(titles.getPreferredSize().height, switcher.getPreferredSize().height));
            }
        };
        head.setOpaque(false);
        head.add(titles);
        head.add(switcher);
        dock.add(head, BorderLayout.NORTH);
        miniMixer.setOpaque(false);
        dock.add(miniScroll, BorderLayout.CENTER);
        return dock;
    }

    private JComponent miniStrip(String name, String sub, Param volume, Color fill, boolean master, boolean selected, Track track) {
        RoundPanel card = new RoundPanel(new BorderLayout(12, 0), master ? Theme.CONTAINER_HIGH : Theme.CONTAINER,
                master ? Theme.alpha(Theme.TEAL, 0.5f) : selected ? Theme.alpha(Theme.AMBER, 0.6f) : Theme.LINE, 6, 12);
        // name on the left (at most 120 px or a quarter of the card, longer names end in "..."),
        // slider in the middle, dB on the right
        JPanel names = new JPanel(new GridLayout(2, 1)) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                int most = card.getWidth() > 0 ? Math.min(120, card.getWidth() / 4) : 120;
                return new Dimension(Math.min(d.width, most), d.height);
            }
        };
        names.setOpaque(false);
        JLabel n = Ui.text(name, Theme.TITLE_SM, master ? Theme.TEAL_LIGHT : Theme.TEXT);
        n.setToolTipText(name);
        names.add(n);
        names.add(Ui.text(sub, Theme.BODY_SM, Theme.TEXT_MUTED));
        card.add(names, BorderLayout.WEST);
        Color dbColor = master ? Theme.TEAL_LIGHT : selected ? Theme.AMBER_LIGHT : Theme.TEXT;
        JLabel db = Ui.text(Theme.db(volume.get()) + " dB", Theme.MONO_MD, dbColor);
        db.setHorizontalAlignment(JLabel.RIGHT);
        db.setPreferredSize(new Dimension(58, 20));
        HFader fader = new HFader(volume, fill, 112, () -> db.setText(Theme.db(volume.get()) + " dB"));
        JPanel faderBox = new JPanel(new java.awt.GridBagLayout());
        faderBox.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.fill = java.awt.GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        faderBox.add(fader, c);
        card.add(faderBox, BorderLayout.CENTER);
        if (track != null) {
            // tone button: load one of the saved tones on this track
            FlatButton tone = new FlatButton("", Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                    .icon(Glyph.PEDAL, 16, Studio.toneRack(track) != null ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED).height(24);
            tone.setBorder(BorderFactory.createEmptyBorder());
            tone.setPreferredSize(new Dimension(24, 24));
            tone.setFocusable(false);
            guitarstudio.plugin.builtin.ToneRack rack = Studio.toneRack(track);
            tone.setToolTipText(rack == null ? tr("Ton ekle") : tr("Ton: {0} (değiştir)", tr(rack.toneName())));
            tone.addActionListener(e -> toneMenu(track).show(tone, 0, tone.getHeight() + 2));
            JPanel east = Ui.flow(4);
            east.add(db);
            east.add(muteButton(track));
            east.add(tone);
            card.add(Ui.middle(east), BorderLayout.EAST);
        } else {
            JPanel east = Ui.flow(4);
            east.add(db);
            east.add(muteButton(null));
            card.add(Ui.middle(east), BorderLayout.EAST);
        }
        if (track != null) {
            card.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            card.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    if (studio.project.selected != track) {
                        studio.project.selected = track;
                        studio.project.changed();
                    }
                }
            });
        }
        return card;
    }

    /**
     * Speaker icon: silences the track (null = the main output), the same switch as "M" in the
     * track header and "Sustur" in the mixer.
     */
    private FlatButton muteButton(Track track) {
        Project p = studio.project;
        boolean off = track != null ? track.muted : p.masterMuted;
        FlatButton b = new FlatButton("", off ? Theme.AMBER : Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED)
                .icon(off ? Glyph.VOLUME_OFF : Glyph.VOLUME, 16, off ? Theme.ON_AMBER : Theme.TEXT_MUTED).height(24);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setPreferredSize(new Dimension(24, 24));
        if (track != null) b.setToolTipText(off ? tr("Kanalın sesini aç") : tr("Kanalın sesini kapat"));
        else b.setToolTipText(off ? tr("Ana çıkışın sesini aç") : tr("Ana çıkışın sesini kapat (canlı yayın da susar)"));
        b.addActionListener(e -> {
            if (track != null) track.muted = !track.muted;
            else p.masterMuted = !p.masterMuted;
            p.changed();
        });
        return b;
    }

    /** The saved tones, to load one on a track. */
    private javax.swing.JPopupMenu toneMenu(Track track) {
        javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
        guitarstudio.plugin.builtin.ToneRack rack = Studio.toneRack(track);
        java.util.List<guitarstudio.tone.ToneLibrary.Entry> list = studio.tones.entries();
        ToneMenus.fill(m, studio.tones, e -> tr(e.name()) + (rack != null && rack.toneName().equals(e.name()) ? "  ✓" : ""), e -> {
            studio.project.selected = track;
            studio.selectTone(track, e);
        });
        if (list.isEmpty()) {
            javax.swing.JMenuItem none = new javax.swing.JMenuItem(tr("Kayıtlı ton yok"));
            none.setEnabled(false);
            m.add(none);
        }
        m.addSeparator();
        javax.swing.JMenuItem edit = new javax.swing.JMenuItem(tr("Efektler ekranında düzenle..."));
        edit.addActionListener(a -> {
            studio.project.selected = track;
            studio.project.changed();
            studio.showScreen("effects");
        });
        m.add(edit);
        return m;
    }

    // ---- right rail ----

    private JComponent rail() {
        JPanel col = Ui.column();
        col.add(Ui.full(inputCard()));
        col.add(Ui.gap(16));
        col.add(Ui.full(filesCard()));
        col.add(Ui.gap(16));
        keys = Ui.full(keysCard());
        keys.setVisible(!preview.isVisible());
        col.add(keys);
        col.add(javax.swing.Box.createVerticalGlue());

        col.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        JScrollPane sp = Ui.verticalScroll(col, Theme.SURFACE_LOW);
        sp.setPreferredSize(new Dimension(RAIL_W, 400));
        return sp;
    }

    private JComponent inputCard() {
        RoundPanel card = RoundPanel.card(new BorderLayout(), 16);
        JPanel col = Ui.column();
        JPanel titles = Ui.column();
        titles.add(Ui.text(tr("Giriş seviyesi"), Theme.TITLE_SM, Theme.TEXT));
        titles.add(inputSub);
        JPanel head = Ui.border(8, 0);
        head.add(titles, BorderLayout.CENTER);
        head.add(inputPeak, BorderLayout.EAST);
        head.setBorder(Ui.lineBelow(8));
        col.add(Ui.full(head));
        col.add(Ui.gap(12));
        col.add(Ui.full(new Meter(this::selectedInputLevel, false, 12, 200).stepped(), 12));
        col.add(Ui.gap(6));
        col.add(Ui.full(new Scale(), 16));
        col.add(Ui.gap(8));
        col.add(Ui.left(Ui.note(tr("En yüksek vuruşta -12 ile -6 dB arası ideal. Kırmızı yanıyorsa ses kartındaki GAIN düğmesini kıs."), 240)));
        card.add(col);
        return card;
    }

    /** The "-48  -24  -12  -6  0 dB" labels under the input meter. */
    private static final class Scale extends JComponent {
        @Override
        protected void paintComponent(java.awt.Graphics g0) {
            java.awt.Graphics2D g = Theme.smooth(g0);
            g.setFont(Theme.MONO_SM);
            g.setColor(Theme.TEXT_MUTED);
            String[] marks = {"-48", "-24", "-12", "-6", "0 dB"};
            java.awt.FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < marks.length; i++) {
                int w = fm.stringWidth(marks[i]);
                int x = i == 0 ? 0 : i == marks.length - 1 ? getWidth() - w : Math.round(getWidth() * i / 4f - w / 2f);
                g.drawString(marks[i], x, fm.getAscent());
            }
            g.dispose();
        }
    }

    private JComponent filesCard() {
        RoundPanel card = new RoundPanel(new BorderLayout(), Theme.CONTAINER, Theme.alpha(Theme.TEAL, 0.4f), 6, 16);
        JPanel col = Ui.column();
        JLabel save = new JLabel(new Glyph(Glyph.SAVE, 18, Theme.TEAL_LIGHT));
        col.add(Ui.full(Ui.row(Ui.text(tr("Kayıt durunca oluşacaklar"), Theme.TITLE_SM, Theme.TEAL_LIGHT), save)));
        col.add(Ui.gap(12));
        col.add(Ui.full(kv(tr("Kayda hazır kanal"), armedValue)));
        col.add(Ui.gap(8));
        col.add(Ui.full(kv(tr("Proje dosyası"), Ui.text(guitarstudio.project.ProjectStore.FILE_NAME, Theme.MONO_SM, Theme.TEXT))));
        col.add(Ui.gap(8));
        JPanel folder = Ui.column();
        folder.setBorder(Ui.lineAbove(6));
        folder.add(Ui.text(tr("Klasör"), Theme.BODY_SM, Theme.TEXT_MUTED));
        folder.add(Ui.gap(4));
        folder.add(folderValue);
        col.add(Ui.full(folder));
        col.add(Ui.gap(10));
        col.add(Ui.full(cameraPart()));
        card.add(col);
        return card;
    }

    private JComponent keysCard() {
        RoundPanel card = RoundPanel.card(new BorderLayout(), 16);
        JPanel col = Ui.column();
        Runnable fill = () -> {
            col.removeAll();
            FlatButton edit = new FlatButton(tr("Değiştir"), Theme.alpha(Theme.CONTAINER, 0), Theme.TEXT_MUTED).height(22);
            edit.setFont(Theme.LABEL_SM);
            edit.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
            edit.setToolTipText(tr("Ayarlar ekranında kısayolları değiştir"));
            edit.addActionListener(e -> studio.showScreen("settings"));
            col.add(Ui.full(Ui.row(Ui.text(tr("Kısayollar"), Theme.TITLE_SM, Theme.TEXT), edit)));
            col.add(Ui.gap(8));
            for (Shortcuts.Action a : Shortcuts.ACTIONS) {
                col.add(Ui.full(Ui.row(Ui.text(a.label(), Theme.BODY_SM, Theme.TEXT_MUTED),
                        Ui.chip(Shortcuts.text(Shortcuts.get(a.id())), Theme.MONO_SM, Theme.TEXT))));
                col.add(Ui.gap(4));
            }
            col.add(Ui.full(Ui.row(Ui.text(tr("Yakınlaştır"), Theme.BODY_SM, Theme.TEXT_MUTED), Ui.chip(tr("Ctrl+Teker"), Theme.MONO_SM, Theme.TEXT))));
            col.revalidate();
            col.repaint();
        };
        fill.run();
        Shortcuts.onChange(fill);
        card.add(col);
        return card;
    }

    /** "Label ............ value" row of the files card. */
    private static JPanel kv(String label, JComponent value) {
        return Ui.row(Ui.text(label, Theme.BODY_SM, Theme.TEXT_MUTED), value);
    }

    // ---- camera ----

    private final FlatButton cameraButton = new FlatButton(tr("Kapalı"), Theme.CONTAINER, Theme.TEXT_MUTED).height(26);
    private final JComboBox<String> cameraChoice = new JComboBox<>();
    private final CameraPreview preview = new CameraPreview();
    private final JPanel cameraExtra = Ui.column();
    private JComponent keys; // shortcuts card, hidden while the camera preview needs the room

    private JComponent cameraPart() {
        JPanel p = Ui.column();
        p.setBorder(Ui.lineAbove(10));
        cameraButton.setFont(Theme.LABEL_SM);
        cameraButton.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        cameraButton.setToolTipText(tr("Kamera açıkken kayıtla birlikte video da çekilir. Videoyu Dışa aktar ekranından sesle birlikte alırsın."));
        cameraButton.addActionListener(e -> toggleCamera());
        JPanel head = Ui.row(Ui.text(tr("Kamera"), Theme.BODY_SM, Theme.TEXT_MUTED), cameraButton);
        p.add(Ui.full(head));
        cameraChoice.setVisible(false);
        cameraChoice.addActionListener(e -> {
            if (studio.camera() != null && !cameraChoiceUpdating) toggleCamera(true); // reopen with the other camera
        });
        // shown while the camera is on or a video was recorded: camera choice (when there are
        // several), the picture, the file name and which tracks are heard in the video
        cameraExtra.add(Ui.gap(8));
        cameraExtra.add(Ui.full(cameraChoice, 34));
        preview.setPreferredSize(new Dimension(RAIL_W - 64, (RAIL_W - 64) * 9 / 16));
        preview.setToolTipText(tr("Kayıtta canlı görüntü, çalarken kaydedilen video (sesle aynı anda)"));
        cameraExtra.add(Ui.gap(8));
        cameraExtra.add(Ui.full(preview));
        cameraExtra.add(Ui.gap(8));
        cameraExtra.add(Ui.full(videoRow));
        JPanel sound = Ui.column();
        sound.setBorder(Ui.lineAbove(8));
        sound.add(Ui.text(tr("Videoya eklenecek kanallar"), Theme.BODY_SM, Theme.TEXT_MUTED));
        sound.add(Ui.gap(4));
        videoTracks.setOpaque(false);
        videoTracks.setAlignmentX(0f);
        sound.add(videoTracks);
        cameraExtra.add(Ui.gap(8));
        cameraExtra.add(Ui.full(sound));
        p.add(Ui.full(cameraExtra));
        studio.onCameraChange(this::cameraChanged);
        cameraChanged();
        return p;
    }

    private boolean cameraChoiceUpdating;
    private int cameraCount;
    private final JPanel videoTracks = new JPanel(new guitarstudio.ui.widgets.WrapLayout(java.awt.FlowLayout.LEFT, 0, 2));

    /** The picture is shown while the camera is on or the project has a video. */
    private void updateCameraPart() {
        boolean on = studio.camera() != null || studio.isCameraOpening();
        boolean show = on || studio.project.videos().length > 0;
        cameraChoice.setVisible(on && cameraCount > 1);
        preview.setVisible(show);
        cameraExtra.setVisible(show);
        if (keys != null) keys.setVisible(!show);
    }

    /** One tick per track: is its sound part of the video (playback in step and the MP4 export)? */
    private void rebuildVideoTracks() {
        videoTracks.removeAll();
        Track[] ts = studio.project.tracks();
        for (int i = 0; i < ts.length; i++) {
            Track t = ts[i];
            javax.swing.JCheckBox b = new javax.swing.JCheckBox(t.name, t.inVideo);
            b.setFont(Theme.BODY_SM);
            b.setForeground(Theme.TEXT);
            b.setIconTextGap(6);
            b.setOpaque(false);
            b.setFocusable(false);
            b.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
            b.addActionListener(e -> {
                t.inVideo = b.isSelected();
                studio.project.changed();
                studio.saveQuietly();
            });
            videoTracks.add(b);
        }
        if (ts.length == 0) videoTracks.add(Ui.text(tr("Kanal yok"), Theme.BODY_SM, Theme.TEXT_MUTED));
        videoTracks.revalidate();
        videoTracks.repaint();
    }

    // ---- recorded video, shown in step with the sound ----

    private guitarstudio.video.VideoPlayer player;
    private guitarstudio.model.VideoTake shownTake; // the take the preview shows now, null = live camera

    /**
     * Which recorded take the preview shows, or null for the live camera:
     * while recording always live; while playing the take under what is heard;
     * when stopped live if the camera is on, otherwise the take under the playhead.
     */
    private guitarstudio.model.VideoTake takeToShow(long heard) {
        guitarstudio.model.VideoTake[] takes = studio.project.videos();
        if (takes.length == 0 || studio.engine.isRecording()) return null;
        boolean cameraOn = studio.camera() != null;
        if (cameraOn && !studio.engine.isPlaying()) return null;
        for (int i = takes.length - 1; i >= 0; i--) { // newest first
            if (heard >= takes[i].start() && heard < takes[i].end()) return takes[i];
        }
        return cameraOn ? null : takes[takes.length - 1]; // outside every take: first or last frame of the newest
    }

    /** Points the player at the frame that belongs to the sound being heard now. */
    private void updatePlayback() {
        Project p = studio.project;
        long pos = studio.engine.position();
        // the speakers play what the engine renders output-latency later: show that moment's frame
        long heard = studio.engine.isPlaying() ? Math.max(0, pos - studio.engine.outputLatency()) : pos;
        guitarstudio.model.VideoTake take = takeToShow(heard);
        shownTake = take;
        deleteVideo.setVisible(studio.project.videos().length > 0);
        deleteVideo.setEnabled(!studio.engine.isRecording());
        if (take == null) {
            if (player != null) { // let go of the file (it may be deleted)
                player.close();
                player = null;
            }
            videoValue.setText("video\\kamera-....mp4");
            videoValue.setToolTipText(tr("Sonraki kayıtta oluşacak video dosyası"));
            return;
        }
        if (player == null || !player.file().equals(take.file())) {
            if (player != null) player.close();
            player = new guitarstudio.video.VideoPlayer(take.file());
        }
        long inVideo = Math.max(0, Math.min(take.length() - 1, heard - take.start()));
        player.show(inVideo * 10_000_000L / p.sampleRate);
        videoValue.setText(take.file().getName());
        videoValue.setToolTipText(take.file().getAbsolutePath());
    }

    private void toggleCamera() { toggleCamera(studio.camera() == null && !studio.isCameraOpening()); }

    /** Lists the cameras each time (one may have been plugged in meanwhile) and opens the chosen one. */
    private void toggleCamera(boolean on) {
        if (!on) {
            studio.setCamera(false, 0, null);
            return;
        }
        java.util.List<String> names = guitarstudio.video.Camera.deviceNames();
        if (names.isEmpty()) {
            studio.message(tr("Kamera bulunamadı. Kamerayı tak (veya başka programda açıksa kapat) ve tekrar dene."));
            return;
        }
        String previous = (String) cameraChoice.getSelectedItem();
        cameraChoiceUpdating = true;
        cameraChoice.removeAllItems();
        for (String n : names) cameraChoice.addItem(n);
        if (previous != null && names.contains(previous)) cameraChoice.setSelectedItem(previous);
        cameraChoiceUpdating = false;
        cameraCount = names.size();
        cameraChoice.setVisible(cameraCount > 1);
        int i = Math.max(0, cameraChoice.getSelectedIndex());
        studio.setCamera(true, i, names.get(i));
    }

    private void cameraChanged() {
        boolean on = studio.camera() != null, opening = studio.isCameraOpening();
        cameraButton.setText(opening ? tr("Açılıyor...") : on ? tr("Açık") : tr("Kapalı"));
        cameraButton.setColors(on ? Theme.TEAL : Theme.CONTAINER, on ? Theme.ON_TEAL : Theme.TEXT_MUTED);
        cameraButton.outline(on ? null : Theme.LINE);
        cameraButton.icon(on ? Glyph.CAMERA : Glyph.CAMERA_OFF, 15, on ? Theme.ON_TEAL : Theme.TEXT_MUTED);
        updateCameraPart();
        cameraButton.revalidate();
        revalidate();
        repaint();
    }

    /** Live picture of the camera, scaled to fit with black bars. */
    private final class CameraPreview extends JComponent {
        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = Theme.smooth(g);
            g2.setColor(Theme.SURFACE_LOWEST);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            g2.setColor(Theme.LINE);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            guitarstudio.video.Camera c = studio.camera();
            guitarstudio.model.VideoTake take = shownTake;
            guitarstudio.video.VideoPlayer pl = player;
            java.awt.image.BufferedImage img = take != null && pl != null ? pl.frame() : c == null ? null : c.frame();
            if (img == null) {
                g2.setColor(Theme.TEXT_MUTED);
                g2.setFont(Theme.BODY_SM);
                String why = take != null && pl != null && pl.error() != null ? pl.error()
                        : take != null ? tr("Video açılıyor...") : studio.isCameraOpening() ? tr("Kamera açılıyor...") : tr("Görüntü bekleniyor...");
                g2.drawString(why, 12, getHeight() / 2);
                g2.dispose();
                return;
            }
            double scale = Math.min((double) (getWidth() - 2) / img.getWidth(), (double) (getHeight() - 2) / img.getHeight());
            int w = (int) (img.getWidth() * scale), h = (int) (img.getHeight() * scale);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(img, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
            if (take != null) {
                // which take is shown, and whether it is running with the sound
                String label = take.name() + (studio.engine.isPlaying() ? tr(" · oynatılıyor") : "");
                g2.setFont(Theme.monoBold(11));
                int tw = g2.getFontMetrics().stringWidth(label);
                g2.setColor(Theme.alpha(Theme.SURFACE_LOWEST, 0.75f));
                g2.fillRoundRect(8, getHeight() - 26, tw + 16, 18, 6, 6);
                g2.setColor(Theme.TEAL_LIGHT);
                g2.drawString(label, 16, getHeight() - 13);
            } else if (c != null && studio.engine.isRecording() && c.isRecording() && (System.currentTimeMillis() / 500) % 2 == 0) {
                g2.setColor(Theme.RED);
                g2.fillOval(10, 10, 10, 10);
                g2.setColor(Color.WHITE);
                g2.setFont(Theme.monoBold(12));
                g2.drawString(tr("KAYIT"), 26, 20);
            }
            g2.dispose();
        }
    }

    // ---- updates ----

    private float selectedInputLevel() {
        Track t = studio.project.selected;
        return t == null ? 0f : studio.engine.inputMeter(t.input);
    }

    /** Three cards in a row, two in a narrow window; at most two rows are shown, the rest scrolls. */
    private void arrangeMixer() {
        int columns = miniScroll.getWidth() > 0 && miniScroll.getWidth() < 860 ? 2 : 3;
        ((GridLayout) miniMixer.getLayout()).setColumns(columns);
        int rows = Math.min(2, (miniMixer.getComponentCount() + columns - 1) / columns);
        int cardH = 66;
        miniScroll.setPreferredSize(new Dimension(400, rows * cardH + (rows - 1) * 12));
        miniMixer.revalidate();
        miniMixer.repaint();
        miniScroll.revalidate();
    }

    /** Rebuild the mini mixer and the texts of the rail after project changes. */
    private void rebuild() {
        Project p = studio.project;
        miniMixer.removeAll();
        Track[] ts = p.tracks();
        for (int i = 0; i < ts.length; i++) {
            Track t = ts[i];
            String sub = t.input >= 0 ? tr("Giriş {0}", t.input + 1) : Ui.trackSource(studio, t).replace(tr(" · Dosya"), "");
            miniMixer.add(miniStrip(t.name, sub, t.volume, Theme.trackColor(i), false, t == p.selected, t));
        }
        miniMixer.add(miniStrip(tr("Ana çıkış"), tr("Master Stereo"), p.masterVolume, Theme.TEAL_LIGHT, true, false, null));
        arrangeMixer();

        StringBuilder armed = new StringBuilder();
        int count = 0;
        for (Track t : ts) {
            if (t.armed && t.input >= 0) {
                if (count++ < 2) armed.append(armed.length() > 0 ? ", " : "").append(t.name).append(tr(" (Giriş {0})", t.input + 1));
            }
        }
        if (count == 0) {
            armedValue.setText(tr("Yok: kanalda K'ye bas"));
            armedValue.setForeground(Theme.TEXT_MUTED);
        } else {
            armedValue.setText(count > 2 ? tr("{0} kanal", count) : armed.toString());
            armedValue.setForeground(Theme.TEXT);
        }
        armedValue.setToolTipText(count == 0 ? null : tr("Her kanal kendi WAV dosyasına yazılır: audio\\<kanal>-<zaman>.wav (ham ses, 32 bit); tonu olan kanalda yanında duyulan efektli ses de"));
        rebuildVideoTracks();
        updateCameraPart();
        folderValue.setText(Theme.shortPath(p.folder));
        folderValue.setToolTipText(p.folder == null ? null : p.folder.getAbsolutePath());
    }

    /** ~30 times a second. */
    public void tick() {
        timeline.tick();
        if (preview.isVisible()) {
            updatePlayback();
            preview.repaint();
        } else if (player != null) {
            player.close();
            player = null;
            shownTake = null;
        }
        Track t = studio.project.selected;
        if (t == null) {
            inputSub.setText(tr("Kanal seçili değil"));
        } else {
            inputSub.setText(t.name + " · " + (t.input >= 0 ? tr("Giriş {0}", t.input + 1) : tr("giriş yok"))
                    + (t.armed ? tr(" · K açık") + (t.monitor ? "" : tr(", dinleme kapalı")) : tr(" · K kapalı")));
        }
        float lvl = selectedInputLevel();
        long now = System.currentTimeMillis();
        if (lvl >= peakHold || now - peakTime > 2000) {
            peakHold = lvl;
            peakTime = now;
        }
        float db = Theme.toDb(peakHold);
        boolean clip = peakHold >= 0.999f;
        inputPeak.setText(clip ? tr("KIRPIYOR") : Theme.db(db) + tr(" dB"));
        inputPeak.setForeground(clip ? Theme.RED : db > -59.9f ? Theme.GREEN : Theme.TEXT_MUTED);
        repaint();
    }
}

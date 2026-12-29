package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import guitarstudio.audio.AudioEngine;
import guitarstudio.audio.Loudness;
import guitarstudio.audio.Mixdown;
import guitarstudio.audio.WavFile;
import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.RoundPanel;

/**
 * "Dışa aktar" screen: write the mix and/or each track as WAV files, and camera recordings
 * as MP4 videos with the sound of the chosen tracks.
 */
public final class ExportScreen extends JPanel {

    private final Studio studio;
    private final JCheckBox mixOn = new JCheckBox("", true);
    // sound file format for every output (mix, tracks, the video's separate sound)
    private final JComboBox<String> format = new JComboBox<>(new String[]{"MP3", "WAV"});
    private final JComboBox<String> quality = new JComboBox<>();
    private static final String[] MP3_QUALITY = {"320 kbit/s", "256 kbit/s", "192 kbit/s", "128 kbit/s"};
    /** Sub folder of the export folder for the separate tracks: "kanallar" / "tracks". */
    private static final String STEMS = tr("kanallar");
    private static final String[] WAV_QUALITY = {"24 bit", "16 bit (CD)", "32 bit float"};
    private static final java.util.prefs.Preferences PREFS = java.util.prefs.Preferences.userRoot().node("guitarstudio");
    private final JLabel mixFile = new JLabel();
    private final JCheckBox stemsOn = new JCheckBox("", false);
    private final JComboBox<String> stemsMode = new JComboBox<>(new String[]{tr("Ham (plugin, seviye, pan yok)"), tr("Pluginler ve mikser ayarlarıyla")});
    private final JLabel stemsFile = new JLabel();
    private final JComboBox<String> range = new JComboBox<>(new String[]{tr("Tüm kayıt"), tr("Seçili aralık (cetvelde sürükle)")});
    private final JTextField folder = new JTextField();
    private final JLabel duration = new JLabel("--");
    private final JLabel loudness = new JLabel("--");
    private final JLabel peak = new JLabel("--");
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final FlatButton exportButton = FlatButton.primary(tr("Dışa aktar")).icon(Glyph.DOWNLOAD, 18, Theme.ON_AMBER).height(44);
    private volatile int analysisId;

    // video: a camera recording plus the sound of the chosen tracks
    private final JCheckBox videoOn = new JCheckBox("", false);
    private final JComboBox<String> videoTake = new JComboBox<>();
    private final JLabel videoFile = new JLabel();
    private final JPanel videoTracks = new JPanel(new guitarstudio.ui.widgets.WrapLayout(java.awt.FlowLayout.LEFT, 14, 4));
    private final JLabel videoNote = new JLabel();
    // what the video row writes: any of the three, all lined up to the same start
    private final JCheckBox videoWithSound = new JCheckBox(tr("Sesli video (MP4)"), true);
    private final JCheckBox videoSoundOnly = new JCheckBox(tr("Videonun sesi ayrı"), false);
    private final JCheckBox videoSilent = new JCheckBox(tr("Sessiz video (MP4)"), false);

    // recordings made while on air: finished MP4 files with sound
    private final JCheckBox liveOn = new JCheckBox("", false);
    private final JComboBox<String> liveTake = new JComboBox<>();
    private final JLabel liveFile = new JLabel();

    public ExportScreen(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        setOpaque(false);

        JPanel main = Ui.column();
        JLabel title = Ui.text("", Theme.HEADLINE_LG, Theme.TEXT);
        JPanel head = Ui.column();
        head.add(title);
        head.add(Ui.gap(4));
        head.add(Ui.text(tr("MP3 ya da WAV miksaj, ham kanal dosyaları ya da sesli video. Dosya adlarını dışa aktarırken değiştirebilirsin."),
                Theme.BODY_MD, Theme.TEXT_MUTED));
        head.setBorder(Ui.lineBelow(12));
        main.add(Ui.full(head));
        main.add(Ui.gap(16));
        main.add(option(mixOn, tr("Karışım"), tr("Tüm kanallar, pluginler ve mikser ayarlarıyla, tek stereo dosya"), null, mixFile));
        main.add(Ui.gap(16));
        main.add(option(stemsOn, tr("Ayrı kanallar"), tr("Her kanal kendi dosyasında (başka programda karıştırmak için)"), stemsMode, stemsFile));
        main.add(Ui.gap(16));
        main.add(videoOption());
        main.add(Ui.gap(16));
        main.add(option(liveOn, tr("Canlı yayın kaydı"), tr("Yayında izleyicilerin gördüğü görüntü ve duyduğu ses (MP4)"), liveTake, liveFile));

        JPanel grid = new JPanel(new BorderLayout(24, 0));
        grid.setOpaque(false);
        grid.add(Ui.verticalScroll(main, null), BorderLayout.CENTER); // scrolls in a small window
        grid.add(checkPanel(), BorderLayout.EAST);
        // at most 1280 px wide and centred, both columns start at the top
        JPanel centre = new JPanel(null) {
            @Override public void doLayout() {
                java.awt.Insets in = getInsets();
                int avail = getWidth() - in.left - in.right;
                int w = Math.min(avail, 1280);
                int h = Math.min(getHeight() - in.top - in.bottom, grid.getPreferredSize().height);
                grid.setBounds(in.left + (avail - w) / 2, in.top, w, h);
            }
        };
        centre.setOpaque(false);
        centre.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        centre.add(grid);
        add(centre, BorderLayout.CENTER);

        Runnable names = () -> {
            Project p = studio.project;
            title.setText(tr("{0} için çıktılar", p.name));
            mixFile.setText(p.name + ext());
            stemsFile.setText(STEMS + "\\01-" + (p.tracks().length > 0 ? AudioEngine.safeName(p.tracks()[0].name) : tr("kanal")) + ext());
            stemsFile.setToolTipText(tr("Her kanal için bir dosya: {0}\\01-..., 02-..., ...", STEMS));
            folder.setText(new File(p.folder, "export").getAbsolutePath());
            refreshVideo();
        };
        studio.project.onChange(() -> SwingUtilities.invokeLater(names));
        names.run();
        // format and quality, remembered for the next time
        format.setSelectedIndex(PREFS.get("exportFormat", "MP3").equals("WAV") ? 1 : 0);
        fillQuality();
        quality.setSelectedIndex(Math.min(quality.getItemCount() - 1, Math.max(0, PREFS.getInt("exportQuality." + ext(), 0))));
        format.addActionListener(e -> {
            PREFS.put("exportFormat", format.getSelectedIndex() == 1 ? "WAV" : "MP3");
            fillQuality();
            quality.setSelectedIndex(Math.min(quality.getItemCount() - 1, Math.max(0, PREFS.getInt("exportQuality." + ext(), 0))));
            names.run();
        });
        quality.addActionListener(e -> { if (quality.getSelectedIndex() >= 0) PREFS.putInt("exportQuality." + ext(), quality.getSelectedIndex()); });
        mixOn.addActionListener(e -> refreshCount());
        stemsOn.addActionListener(e -> refreshCount());
        videoOn.addActionListener(e -> refreshCount());
        liveOn.addActionListener(e -> refreshCount());
        liveTake.addActionListener(e -> liveFile.setText(liveFileName()));
        videoTake.addActionListener(e -> videoFile.setText(videoFileName()));
        range.addActionListener(e -> analyse());
        refreshCount();
    }

    private JComponent option(JCheckBox box, String name, String desc, JComboBox<String> format, JLabel file) {
        RoundPanel row = RoundPanel.card(new BorderLayout(16, 0), 16);
        row.add(optionHead(box, name, desc, format, file), BorderLayout.CENTER);
        Ui.full(row);
        Runnable look = () -> {
            row.setLine(box.isSelected() ? Theme.alpha(Theme.AMBER, 0.6f) : Theme.LINE);
            file.setForeground(box.isSelected() ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
        };
        box.addActionListener(e -> look.run());
        look.run();
        return row;
    }

    /** Check box with name and description on the left, format choice and file name on the right. */
    private static JComponent optionHead(JCheckBox box, String name, String desc, JComboBox<String> format, JLabel file) {
        box.setOpaque(false);
        box.setFocusable(false);
        box.setText("");
        box.setVerticalAlignment(JCheckBox.TOP);
        box.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        JPanel texts = Ui.column();
        texts.add(Ui.text(name, Theme.TITLE_SM, Theme.TEXT));
        texts.add(Ui.gap(2));
        texts.add(Ui.text(desc, Theme.BODY_SM, Theme.TEXT_MUTED));
        JPanel left = Ui.border(12, 0);
        left.add(box, BorderLayout.WEST);
        left.add(texts, BorderLayout.CENTER);
        if (format != null) format.setPreferredSize(new Dimension(220, 36));
        file.setFont(Theme.MONO_SM);
        RoundPanel chip = new RoundPanel(new BorderLayout(), Theme.SURFACE_LOWEST, Theme.LINE, 4, 0);
        chip.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        chip.add(file);
        JPanel right = new JPanel(new java.awt.GridBagLayout());
        right.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.insets = new java.awt.Insets(0, 0, 0, 16);
        if (format != null) right.add(format, c);
        c.insets = new java.awt.Insets(0, 0, 0, 0);
        right.add(chip, c);
        JPanel row = Ui.border(16, 0);
        row.add(left, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    /** The video row: which camera recording, and which tracks go into its sound. */
    private JComponent videoOption() {
        RoundPanel row = RoundPanel.card(new BorderLayout(0, 12), 16);
        row.add(optionHead(videoOn, tr("Video (MP4)"), tr("Kamera kaydı ve seçtiğin kanalların sesi, senkron (H.264 + AAC)"),
                videoTake, videoFile), BorderLayout.NORTH);
        JPanel bottom = Ui.column();
        bottom.add(Ui.left(Ui.text(tr("Videoya eklenecek kanallar"), Theme.LABEL_SM, Theme.TEXT_MUTED)));
        bottom.add(Ui.gap(4));
        videoTracks.setOpaque(false);
        videoTracks.setAlignmentX(0f);
        bottom.add(videoTracks);
        bottom.add(Ui.gap(10));
        bottom.add(Ui.left(Ui.text(tr("Video çıktıları"), Theme.LABEL_SM, Theme.TEXT_MUTED)));
        bottom.add(Ui.gap(4));
        JPanel outs = new JPanel(new guitarstudio.ui.widgets.WrapLayout(java.awt.FlowLayout.LEFT, 14, 4));
        outs.setOpaque(false);
        outs.setAlignmentX(0f);
        for (JCheckBox b : new JCheckBox[]{videoWithSound, videoSoundOnly, videoSilent}) {
            b.setFont(Theme.BODY_MD);
            b.setIconTextGap(6);
            b.setOpaque(false);
            b.setFocusable(false);
            b.addActionListener(e -> { videoFile.setText(videoFileName()); refreshCount(); });
            outs.add(b);
        }
        videoWithSound.setToolTipText(tr("Görüntü ve seçili kanalların sesi tek dosyada, senkron"));
        videoSoundOnly.setToolTipText(tr("Seçili kanalların sesi, videonun ilk karesiyle aynı anda başlar: başka programda videoyla yan yana koyunca kayma olmaz"));
        videoSilent.setToolTipText(tr("Kameranın görüntüsü, sessiz (kaydedilen dosyanın kopyası)"));
        bottom.add(outs);
        bottom.add(Ui.gap(8));
        videoNote.setFont(Theme.BODY_SM);
        videoNote.setForeground(Theme.TEXT_MUTED);
        bottom.add(Ui.left(videoNote));
        bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(0, 28, 0, 0), Ui.lineAbove(10)));
        row.add(bottom, BorderLayout.CENTER);
        Ui.full(row);
        Runnable look = () -> {
            row.setLine(videoOn.isSelected() ? Theme.alpha(Theme.AMBER, 0.6f) : Theme.LINE);
            videoFile.setForeground(videoOn.isSelected() ? Theme.AMBER_LIGHT : Theme.TEXT_MUTED);
        };
        videoOn.addActionListener(e -> look.run());
        look.run();
        return row;
    }

    /** Rebuilds the take list and the track ticks after project changes. */
    private void refreshVideo() {
        Project p = studio.project;
        guitarstudio.model.VideoTake[] takes = p.videos();
        fillTakes(videoTake, takes, tr("Henüz video yok"));
        videoFile.setText(videoFileName());
        fillTakes(liveTake, p.liveTakes(), tr("Henüz canlı yayın kaydı yok"));
        liveFile.setText(liveFileName());
        boolean anyLive = p.liveTakes().length > 0;
        liveOn.setEnabled(anyLive);
        liveOn.setToolTipText(anyLive ? null : tr("Canlı yayındayken Kaydet'e basınca burada oluşur"));
        if (!anyLive && liveOn.isSelected()) liveOn.doClick(0);

        videoTracks.removeAll();
        for (Track t : p.tracks()) {
            // the same ticks as "Videoya eklenecek kanallar" on the record screen (Track.inVideo)
            JCheckBox b = new JCheckBox(t.name, t.inVideo);
            b.addActionListener(e -> {
                t.inVideo = b.isSelected();
                studio.project.changed();
                studio.saveQuietly();
            });
            b.setFont(Theme.BODY_MD);
            b.setIconTextGap(6);
            b.setOpaque(false);
            b.setFocusable(false);
            videoTracks.add(b);
        }
        videoNote.setText(takes.length == 0
                ? tr("Kayıt ekranında kamerayı aç ve kaydet: kayıtla birlikte video çekilir.")
                : tr("Üç çıktı da videonun ilk karesinden başlar, aynı uzunluktadır. Ses pluginler ve mikser ayarlarıyla; Aralık seçimi videoya uygulanmaz."));
        videoTracks.revalidate();
        videoTracks.repaint();
        refreshCount();
    }

    /** Lists recordings, newest first, and keeps the chosen row. */
    private void fillTakes(JComboBox<String> box, guitarstudio.model.VideoTake[] takes, String none) {
        int rate = studio.project.sampleRate, sel = box.getSelectedIndex();
        box.removeAllItems();
        for (int i = takes.length - 1; i >= 0; i--) {
            guitarstudio.model.VideoTake v = takes[i];
            box.addItem(v.name() + "  ·  " + Theme.time(Math.max(0, v.start()), rate).replaceFirst("\\.\\d+$", "")
                    + tr(", {0} sn", Math.round(v.length() / (double) rate)));
        }
        if (takes.length == 0) box.addItem(none);
        box.setSelectedIndex(sel >= 0 && sel < box.getItemCount() && takes.length > 0 ? sel : 0);
        box.setEnabled(takes.length > 0);
    }

    private guitarstudio.model.VideoTake selectedTake() { return chosen(videoTake, studio.project.videos()); }

    private guitarstudio.model.VideoTake selectedLive() { return chosen(liveTake, studio.project.liveTakes()); }

    private String liveFileName() {
        guitarstudio.model.VideoTake v = selectedLive();
        return v == null ? "-" : videoBaseName(v) + ".mp4";
    }

    /** The chosen take, or null. The combo lists the newest first. */
    private static guitarstudio.model.VideoTake chosen(JComboBox<String> box, guitarstudio.model.VideoTake[] takes) {
        int i = box.getSelectedIndex();
        return i < 0 || i >= takes.length ? null : takes[takes.length - 1 - i];
    }

    private String videoFileName() {
        guitarstudio.model.VideoTake v = selectedTake();
        if (v == null) return "-";
        String base = videoBaseName(v);
        return videoWithSound.isSelected() ? base + ".mp4" : videoSoundOnly.isSelected() ? base + tr("-ses") + ext()
                : videoSilent.isSelected() ? base + tr("-sessiz") + ".mp4" : "-";
    }

    private String videoBaseName(guitarstudio.model.VideoTake v) {
        return AudioEngine.safeName(studio.project.name) + "-" + AudioEngine.safeName(v.name());
    }

    private boolean anyVideoOutput() {
        return videoWithSound.isSelected() || videoSoundOnly.isSelected() || videoSilent.isSelected();
    }

    private JComponent checkPanel() {
        RoundPanel p = new RoundPanel(null, Theme.CONTAINER, Theme.alpha(Theme.TEAL, 0.5f), 6, 24) {
            @Override public Dimension getPreferredSize() { return new Dimension(340, super.getPreferredSize().height); }
        };
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        JLabel icon = new JLabel(new Glyph(Glyph.CHECKLIST, 20, Theme.TEAL_LIGHT));
        JPanel head = Ui.row(Ui.text(tr("Son kontrol"), Theme.HEADLINE_LG, Theme.TEAL_LIGHT), icon);
        head.setBorder(Ui.lineBelow(12));
        p.add(Ui.full(head));
        p.add(Ui.gap(16));
        p.add(stat(tr("Süre"), duration));
        p.add(Ui.gap(8));
        p.add(stat(tr("Ses yüksekliği"), loudness));
        p.add(Ui.gap(8));
        p.add(stat(tr("En yüksek tepe"), peak));
        p.add(Ui.gap(16));

        JPanel settings = Ui.column();
        settings.setBorder(Ui.lineAbove(12));
        settings.add(Ui.field(tr("Aralık"), range));
        settings.add(Ui.gap(12));
        format.setToolTipText(tr("MP3: küçük, her yerde çalar · WAV: kayıpsız, başka programda işlemek için"));
        quality.setToolTipText(tr("MP3: 320 en iyi ses, 128 en küçük dosya · WAV: 24 bit stüdyo, 16 bit CD"));
        JPanel fq = new JPanel(new BorderLayout(8, 0));
        fq.setOpaque(false);
        format.setPreferredSize(new Dimension(96, 34));
        fq.add(format, BorderLayout.WEST);
        fq.add(quality, BorderLayout.CENTER);
        settings.add(Ui.field(tr("Ses biçimi ve kalitesi"), fq));
        settings.add(Ui.gap(12));
        folder.setFont(Theme.MONO_SM);
        folder.setBorder(Theme.field(6, 8));
        JPanel f = Ui.border(4, 0);
        f.add(folder, BorderLayout.CENTER);
        FlatButton pick = FlatButton.secondary("...");
        pick.setFont(Theme.MONO_SM);
        pick.setToolTipText(tr("Klasör seç"));
        pick.addActionListener(e -> {
            File dir = FileDialogs.pickFolder(this, tr("Dışa aktarma klasörünü seç"), new File(folder.getText()), tr("Klasörü seç"));
            if (dir != null) folder.setText(dir.getAbsolutePath());
        });
        f.add(pick, BorderLayout.EAST);
        settings.add(Ui.field(tr("Klasör"), f));
        p.add(Ui.full(settings));
        p.add(Ui.gap(16));
        progress.setBorderPainted(false);
        p.add(Ui.full(progress, 6));
        p.add(Ui.gap(10));
        exportButton.addActionListener(e -> export());
        p.add(Ui.full(exportButton, 44));
        progress.setVisible(false);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(p, BorderLayout.NORTH);
        return holder;
    }

    private void refreshCount() {
        int n = (mixOn.isSelected() ? 1 : 0) + (stemsOn.isSelected() ? 1 : 0) + (videoOn.isSelected() && anyVideoOutput() ? 1 : 0)
                + (liveOn.isSelected() ? 1 : 0);
        exportButton.setEnabled(n > 0);
        exportButton.setText(n == 0 ? tr("Bir çıktı seç") : tr("Dışa aktar"));
    }

    private long[] rangeSamples() {
        Project p = studio.project;
        if (range.getSelectedIndex() == 1 && p.regionStart >= 0 && p.regionEnd > p.regionStart) {
            return new long[]{p.regionStart, p.regionEnd};
        }
        return new long[]{0, p.end()};
    }

    /** Called when the screen becomes visible: measures length, loudness and peak of the mix. */
    public void analyse() {
        int id = ++analysisId;
        long[] r = rangeSamples();
        Project p = studio.project;
        duration.setText(Theme.time(r[1] - r[0], p.sampleRate).replaceFirst("\\.\\d+$", ""));
        loudness.setText(tr("ölçülüyor..."));
        peak.setText(tr("ölçülüyor..."));
        Thread t = new Thread(() -> {
            float[][] mix = Mixdown.mix(p, r[0], r[1], studio.engine);
            double lufs = Loudness.integratedLufs(mix, p.sampleRate);
            float pk = Mixdown.peakDb(mix);
            SwingUtilities.invokeLater(() -> {
                if (id != analysisId) return;
                loudness.setText(Double.isInfinite(lufs) ? tr("sessiz") : String.format(java.util.Locale.ROOT, "%.1f LUFS", lufs).replace('.', guitarstudio.i18n.Lang.decimalMark()));
                peak.setText(String.format(java.util.Locale.ROOT, "%.1f dBFS", pk).replace('.', guitarstudio.i18n.Lang.decimalMark()) + (pk > -0.1f ? tr("  (kırpıyor!)") : ""));
                peak.setForeground(pk > -0.1f ? Theme.RED : pk > -60f ? Theme.GREEN : Theme.TEXT);
            });
        }, "analyse");
        t.setDaemon(true);
        t.start();
    }

    private boolean mp3() { return format.getSelectedIndex() == 0; }

    private String ext() { return mp3() ? ".mp3" : ".wav"; }

    private void fillQuality() {
        quality.removeAllItems();
        for (String q : mp3() ? MP3_QUALITY : WAV_QUALITY) quality.addItem(q);
    }

    /** One file the export will write; the user can rename it before anything is written. */
    private static final class Output {
        final String label;   // what it is, e.g. "Kanal 2 · Bas"
        final String folder;  // sub folder inside the export folder, "" or "kanallar"
        String base;          // file name without extension (editable)
        final String ext;

        Output(String label, String folder, String base, String ext) {
            this.label = label;
            this.folder = folder;
            this.base = base;
            this.ext = ext;
        }

        File file(File dir) { return new File(folder.isEmpty() ? dir : new File(dir, folder), base + ext); }
    }

    private void export() {
        Project p = studio.project;
        long[] r = rangeSamples();
        File dir = new File(folder.getText().trim());
        boolean asMp3 = mp3();
        int q = Math.max(0, quality.getSelectedIndex());
        int kbps = guitarstudio.audio.Mp3File.BITRATES[Math.min(q, guitarstudio.audio.Mp3File.BITRATES.length - 1)];
        int bits = new int[]{24, 16, 32}[Math.min(q, 2)];
        String ext = ext();
        boolean doMix = mixOn.isSelected(), doStems = stemsOn.isSelected(), raw = stemsMode.getSelectedIndex() == 0;
        guitarstudio.model.VideoTake take = videoOn.isSelected() ? selectedTake() : null;
        guitarstudio.model.VideoTake onAir = liveOn.isSelected() ? selectedLive() : null;
        java.util.Set<Track> videoSound = new java.util.HashSet<>();
        for (Track t : p.tracks()) if (t.inVideo) videoSound.add(t);
        boolean withSound = videoWithSound.isSelected(), soundOnly = videoSoundOnly.isSelected(), silent = videoSilent.isSelected();
        if (videoOn.isSelected() && take == null) {
            studio.message(tr("Dışa aktarılacak video yok. Kayıt ekranında kamerayı açıp kaydet."));
            return;
        }
        if ((doMix || doStems) && r[1] <= r[0]) {
            studio.message(tr("Dışa aktarılacak kayıt yok."));
            return;
        }

        // every file that will be written, with its suggested name
        Track[] tracks = p.tracks();
        Output mixOut = doMix ? new Output(tr("Karışım"), "", AudioEngine.safeName(p.name), ext) : null;
        Output[] stemOuts = new Output[doStems ? tracks.length : 0];
        for (int i = 0; i < stemOuts.length; i++) {
            stemOuts[i] = new Output(tr("Kanal {0} · {1}", i + 1, tracks[i].name), STEMS,
                    String.format("%02d-%s", i + 1, AudioEngine.safeName(tracks[i].name)), ext);
        }
        String videoBase = take == null ? "" : videoBaseName(take);
        Output withOut = take != null && withSound ? new Output(tr("Sesli video"), "", videoBase, ".mp4") : null;
        Output soundOut = take != null && soundOnly ? new Output(tr("Videonun sesi"), "", videoBase + tr("-ses"), ext) : null;
        Output silentOut = take != null && silent ? new Output(tr("Sessiz video"), "", videoBase + tr("-sessiz"), ".mp4") : null;
        Output liveOut = onAir != null ? new Output(tr("Canlı yayın kaydı"), "", videoBaseName(onAir), ".mp4") : null;
        List<Output> all = new ArrayList<>();
        if (mixOut != null) all.add(mixOut);
        all.addAll(java.util.Arrays.asList(stemOuts));
        for (Output o : new Output[]{withOut, soundOut, silentOut, liveOut}) if (o != null) all.add(o);
        if (!askNames(all, dir)) return;

        exportButton.setEnabled(false);
        progress.setVisible(true);
        progress.setValue(0);
        studio.runInBackground(tr("Dışa aktarılıyor..."), () -> {
            List<String> written = new ArrayList<>();
            int steps = all.size(), done = 0;
            try {
                if (mixOut != null) {
                    float[][] mix = Mixdown.mix(p, r[0], r[1], studio.engine);
                    writeSound(mixOut.file(dir), mix, p.sampleRate, asMp3, kbps, bits);
                    written.add(mixOut.base + ext);
                    setProgress(++done, steps);
                }
                for (int i = 0; i < stemOuts.length; i++) {
                    float[][] data = Mixdown.track(tracks[i], r[0], r[1], raw, p.sampleRate, studio.engine);
                    writeSound(stemOuts[i].file(dir), data, p.sampleRate, asMp3, kbps, bits);
                    written.add(STEMS + "\\" + stemOuts[i].base + ext);
                    setProgress(++done, steps);
                }
                if (take != null) {
                    // the sound of the chosen tracks over exactly the video's span (same start, same length)
                    float[][] sound = withSound || soundOnly ? Mixdown.mix(p, take.start(), take.end(), studio.engine, videoSound) : null;
                    if (withOut != null) {
                        File f = withOut.file(dir);
                        int before = done, total = steps;
                        guitarstudio.video.VideoExport.export(take.file(), sound, p.sampleRate, f,
                                x -> setProgress((int) Math.round((before + x) * 100), total * 100));
                        written.add(f.getName());
                        setProgress(++done, steps);
                    }
                    if (soundOut != null) {
                        File f = soundOut.file(dir);
                        writeSound(f, sound, p.sampleRate, asMp3, kbps, bits);
                        written.add(f.getName());
                        setProgress(++done, steps);
                    }
                    if (silentOut != null) {
                        // the camera file has no sound already: a copy is the silent video
                        File f = silentOut.file(dir);
                        java.nio.file.Files.createDirectories(dir.toPath());
                        java.nio.file.Files.copy(take.file().toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        written.add(f.getName());
                        setProgress(++done, steps);
                    }
                }
                if (liveOut != null) {
                    // recorded with its sound: the file is ready as it is
                    File f = liveOut.file(dir);
                    java.nio.file.Files.createDirectories(dir.toPath());
                    java.nio.file.Files.copy(onAir.file().toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    written.add(f.getName());
                    setProgress(++done, steps);
                }
                studio.message(tr("Yazıldı ({0}): {1}", dir.getAbsolutePath(), String.join(", ", written)));
                try { java.awt.Desktop.getDesktop().open(dir); } catch (Exception ignored) { /* no file manager */ }
            } finally {
                SwingUtilities.invokeLater(() -> { exportButton.setEnabled(true); progress.setVisible(false); refreshCount(); });
            }
        });
    }

    private static void writeSound(File f, float[][] data, int rate, boolean mp3, int kbps, int bits) throws java.io.IOException {
        if (mp3) guitarstudio.audio.Mp3File.write(f, data, rate, kbps);
        else WavFile.write(f, data, 0, data[0].length, rate, bits);
    }

    /**
     * "Dosya adları" window: one editable name per output, the extension shown after it,
     * a warning when a file with that name already exists. Returns false when cancelled.
     */
    private boolean askNames(List<Output> outs, File dir) {
        JPanel form = new JPanel(new java.awt.GridBagLayout());
        form.setOpaque(false);
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.gridy = 0;
        c.anchor = java.awt.GridBagConstraints.WEST;
        c.insets = new java.awt.Insets(0, 0, 4, 12);
        JLabel hint = Ui.text(tr("Dosya adlarını değiştirebilirsin. Klasör: {0}", Theme.shortPath(dir)), Theme.BODY_SM, Theme.TEXT_MUTED);
        c.gridwidth = 4;
        form.add(hint, c);
        c.gridwidth = 1;
        List<JTextField> fields = new ArrayList<>();
        for (Output o : outs) {
            c.gridy++;
            c.insets = new java.awt.Insets(8, 0, 0, 12);
            c.fill = java.awt.GridBagConstraints.NONE;
            c.weightx = 0;
            c.gridx = 0;
            form.add(Ui.text(o.label, Theme.LABEL_LG, Theme.TEXT), c);
            c.gridx = 1;
            c.insets = new java.awt.Insets(8, 0, 0, 4);
            form.add(Ui.text(o.folder.isEmpty() ? "" : o.folder + "\\", Theme.MONO_SM, Theme.TEXT_MUTED), c);
            JTextField f = new JTextField(o.base, 26);
            f.setFont(Theme.MONO_MD);
            f.setBorder(Theme.field(5, 8));
            c.gridx = 2;
            c.weightx = 1;
            c.fill = java.awt.GridBagConstraints.HORIZONTAL;
            form.add(f, c);
            c.gridx = 3;
            c.weightx = 0;
            c.fill = java.awt.GridBagConstraints.NONE;
            JLabel extLabel = Ui.text(o.ext, Theme.MONO_MD, Theme.AMBER_LIGHT);
            form.add(extLabel, c);
            // warning line under the field
            c.gridy++;
            c.gridx = 2;
            c.gridwidth = 2;
            c.insets = new java.awt.Insets(2, 0, 0, 0);
            JLabel warn = Ui.text(" ", Theme.LABEL_SM, Theme.AMBER_LIGHT);
            form.add(warn, c);
            c.gridwidth = 1;
            Runnable check = () -> {
                String n = cleanFileName(f.getText());
                File target = new Output(o.label, o.folder, n.isEmpty() ? "x" : n, o.ext).file(dir);
                warn.setText(n.isEmpty() ? tr("Ad boş olamaz") : target.exists() ? tr("Bu adda bir dosya var: üzerine yazılır") : tr(" "));
                warn.setForeground(n.isEmpty() ? Theme.ERROR_TEXT : Theme.AMBER_LIGHT);
            };
            f.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { check.run(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { check.run(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { check.run(); }
            });
            check.run();
            fields.add(f);
        }
        javax.swing.JComponent body = form;
        if (outs.size() > 6) {
            javax.swing.JScrollPane sp = Ui.verticalScroll(form, null);
            sp.setPreferredSize(new Dimension(640, 420));
            body = sp;
        }
        if (!fields.isEmpty()) SwingUtilities.invokeLater(() -> { fields.get(0).requestFocusInWindow(); fields.get(0).selectAll(); });
        while (true) {
            Object[] options = {tr("Dışa aktar"), tr("Vazgeç")};
            int a = javax.swing.JOptionPane.showOptionDialog(this, body, tr("Dosya adları"), javax.swing.JOptionPane.OK_CANCEL_OPTION,
                    javax.swing.JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
            if (a != 0) return false;
            java.util.Set<String> seen = new java.util.HashSet<>();
            String problem = null;
            for (int i = 0; i < outs.size(); i++) {
                String n = cleanFileName(fields.get(i).getText());
                if (n.isEmpty()) problem = tr("{0} için bir ad yaz.", outs.get(i).label);
                else if (!seen.add((outs.get(i).folder + "/" + n + outs.get(i).ext).toLowerCase(java.util.Locale.ROOT)))
                    problem = tr("\"{0}\" iki kez kullanılmış: her dosyaya ayrı bir ad ver.", n + outs.get(i).ext);
            }
            if (problem == null) {
                for (int i = 0; i < outs.size(); i++) outs.get(i).base = cleanFileName(fields.get(i).getText());
                return true;
            }
            javax.swing.JOptionPane.showMessageDialog(this, problem, tr("Dosya adları"), javax.swing.JOptionPane.WARNING_MESSAGE);
        }
    }

    /** Removes characters Windows does not allow in file names (\\ / : * ? " < > |) and a typed extension. */
    static String cleanFileName(String s) {
        String t = s.trim().replaceAll("[\\\\/:*?\"<>|]", "-");
        t = t.replaceAll("(?i)\\.(mp3|wav|mp4)$", "");
        t = t.replaceAll("[. ]+$", "");
        return t;
    }

    private void setProgress(int done, int total) {
        SwingUtilities.invokeLater(() -> progress.setValue(done * 100 / Math.max(1, total)));
    }

    // ---- helpers ----

    private static JComponent stat(String name, JLabel value) {
        value.setFont(Theme.MONO_MD);
        if (value.getForeground() == null || value.getForeground() instanceof javax.swing.plaf.UIResource) value.setForeground(Theme.TEXT);
        return Ui.full(Ui.row(Ui.text(name, Theme.BODY_MD, Theme.TEXT_MUTED), value));
    }
}

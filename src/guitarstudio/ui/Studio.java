package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.Component;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import guitarstudio.audio.AudioEngine;
import guitarstudio.audio.AudioImport;
import guitarstudio.audio.YouTubeImport;
import guitarstudio.model.AudioData;
import guitarstudio.model.Clip;
import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.model.VideoTake;
import guitarstudio.video.Camera;
import guitarstudio.video.LiveRecorder;
import guitarstudio.live.LiveStream;
import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.PluginLibrary;
import guitarstudio.plugin.builtin.BuiltIns;
import guitarstudio.plugin.builtin.ToneRack;
import guitarstudio.plugin.vst.PluginScanner;
import guitarstudio.plugin.vst.VstPlugin;
import guitarstudio.project.ProjectStore;

/**
 * Glue between the screens, the project and the audio engine.
 * Every user command (play, record, save, add track...) lives here so the screens stay simple.
 */
public final class Studio {

    public final Project project;
    public final AudioEngine engine;
    public volatile Clip selectedClip;
    /** The video take clicked on the timeline's video row (Del deletes it), or null. */
    public volatile VideoTake selectedVideo;
    public final PluginLibrary plugins = new PluginLibrary();
    /** The user's tones (Efektler screen), shared by all projects. */
    public final guitarstudio.tone.ToneLibrary tones = new guitarstudio.tone.ToneLibrary(guitarstudio.tone.ToneLibrary.defaultFile());
    private Component window;

    private final List<Consumer<String>> messageListeners = new CopyOnWriteArrayList<>();

    public Studio(Project project, AudioEngine engine) {
        this.project = project;
        this.engine = engine;
    }

    public void setWindow(Component window) { this.window = window; }

    private Consumer<String> screens = id -> {};

    /** MainWindow tells how to show a screen ("record", "effects", "settings"...). */
    public void setScreenSwitcher(Consumer<String> s) { screens = s; }

    public void showScreen(String id) { screens.accept(id); }

    // ---- transport ----

    public void togglePlay() {
        if (engine.isPlaying()) stop();
        else play();
    }

    public void play() {
        if (!engine.isRunning()) {
            message(tr("Önce Aygıtlar ekranından ses kartına bağlan."));
            return;
        }
        engine.play();
        warnLowQuality();
    }

    private void warnLowQuality() {
        if (engine.lowQualityDevice()) message(tr("Dikkat: ses kartı {0} Hz çalışıyor (Bluetooth kulaklık?). Aygıtlar ekranından ses kartını seç.", (int) engine.sampleRate()));
    }

    public void record() {
        if (engine.isRecording()) {
            stop();
            return;
        }
        String error = engine.record();
        if (error != null) {
            message(error);
            return;
        }
        startCameraRecording();
        startLiveRecording();
        if (engine.lowQualityDevice()) warnLowQuality();
        else message(project.countIn ? tr("Bir ölçü sayıyor, sonra kayıt başlıyor...") : tr("Kaydediliyor"));
    }

    public void stop() {
        boolean wasRecording = engine.isRecording();
        if (liveRecorder != null) liveRecorder.markEnd(); // while the timeline still runs
        List<String> problems = engine.stop();
        if (wasRecording) {
            if (!problems.isEmpty()) message(String.join("  ·  ", problems));
            else message(tr("Kayıt eklendi ve diske yazıldı: {0}", new File(project.folder, "audio")));
            saveQuietly();
            finishCameraRecording();
        }
        finishLiveRecording();
    }

    // ---- live stream ----

    private volatile LiveStream live;
    private LiveRecorder liveRecorder;  // UI thread only
    private CompletableFuture<Runnable> liveSaving; // adds the finished recording to the project (once)
    private final List<Runnable> liveListeners = new CopyOnWriteArrayList<>();

    /** The stream that is starting, on air or reconnecting; null when there is none. */
    public LiveStream live() {
        LiveStream s = live;
        return s != null && s.active() ? s : null;
    }

    /** The newest stream even when it has ended (to show why). */
    public LiveStream lastLive() { return live; }

    /** Called on the UI thread when the stream or its recording starts, changes or ends. */
    public void onLiveChange(Runnable r) { liveListeners.add(r); }

    private void fireLive() { for (Runnable r : liveListeners) r.run(); }

    public void startLive(File ffmpeg, LiveStream.Settings settings) {
        if (live() != null) return;
        live = new LiveStream(ffmpeg, settings, engine.liveTap(), this::camera, () -> SwingUtilities.invokeLater(this::liveChanged));
        live.start();
        message(tr("Canlı yayın başlatılıyor..."));
        fireLive();
    }

    public void stopLive() {
        LiveStream s = live();
        if (s != null) s.stop();
    }

    private void liveChanged() {
        LiveStream s = live;
        if (s == null) return;
        switch (s.state()) {
            case LIVE:
                message(tr("Canlı yayındasın."));
                if (engine.isRecording()) startLiveRecording(); // the take was started before the stream
                break;
            case RECONNECTING: message(tr("Yayın bağlantısı koptu, yeniden bağlanılıyor...")); break;
            case FAILED: message(tr("Canlı yayın durdu: {0}", s.error())); break;
            case STOPPED: message(tr("Canlı yayın bitti.")); break;
            default: break;
        }
        if (!s.active()) finishLiveRecording();
        fireLive();
    }

    public boolean isRecordingLive() { return liveRecorder != null; }

    /** Timeline position where the live stream recording that is running now begins. */
    public long liveRecordingStart() { return liveRecorder == null ? 0 : liveRecorder.timelineStart(); }

    /** While on air, a take also records what the viewers see and hear (its own row, an MP4 with sound). */
    private void startLiveRecording() {
        LiveStream s = live;
        if (s == null || liveRecorder != null) return;
        if (s.state() != LiveStream.State.LIVE && s.state() != LiveStream.State.RECONNECTING) return;
        String time = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").format(new java.util.Date());
        LiveStream.Settings o = s.settings();
        liveRecorder = new LiveRecorder(new File(new File(project.folder, "video"), "canli-" + time + ".mp4"),
                o.width(), o.height(), engine.liveTap(), o.audioDelayMs(), this::camera);
        fireLive();
    }

    private void finishLiveRecording() {
        LiveRecorder r = liveRecorder;
        if (r == null) return;
        r.markEnd();
        liveRecorder = null;
        String folder = String.valueOf(project.folder);
        CompletableFuture<Runnable> saving = new CompletableFuture<>();
        liveSaving = saving;
        fireLive();
        Thread t = new Thread(() -> {
            LiveRecorder.Result res;
            try {
                res = r.finish();
            } catch (IOException e) {
                saving.complete(() -> {});
                message(tr("Canlı yayın kaydı yazılamadı: {0}", e.getMessage()));
                return;
            }
            boolean[] added = {false};
            Runnable add = () -> {
                if (added[0] || res == null || !folder.equals(String.valueOf(project.folder))) return;
                added[0] = true;
                project.addLiveTake(new VideoTake(res.file(), res.start(), res.length(), tr("Canlı yayın {0}", project.liveTakes().length + 1)));
                message(tr("Canlı yayın kaydı eklendi. MP4'ü \"Dışa aktar\" ekranından alırsın."));
                saveQuietly();
            };
            saving.complete(add);
            SwingUtilities.invokeLater(add);
        }, "live-save");
        t.setDaemon(true);
        t.start();
    }

    /** Before the program closes: asks when a stream is on air. Returns false to stay. */
    public boolean confirmEndLive() {
        if (live() == null) return true;
        return JOptionPane.showConfirmDialog(window, tr("Canlı yayın sürüyor. Program kapanırsa yayın biter."),
                tr("Canlı yayın"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;
    }

    /** Program exit: ends the stream and waits until its recording is in the project. */
    public void endLive() {
        LiveStream s = live;
        if (s != null) s.stop();
        finishLiveRecording();
        if (liveSaving != null) {
            try {
                liveSaving.get(20, java.util.concurrent.TimeUnit.SECONDS).run();
            } catch (Exception e) {
                // not finished in time: the file stays in the video folder
            }
        }
        if (s != null) s.join(10_000);
    }

    // ---- camera ----

    private volatile Camera camera;
    private volatile boolean cameraOpening;
    private final List<Runnable> cameraListeners = new CopyOnWriteArrayList<>();
    private long videoAnchor;      // timeline position the camera's start-recording moment belongs to
    private int videoRate;

    /** The open camera, or null when it is off. */
    public Camera camera() { return camera; }

    public boolean isCameraOpening() { return cameraOpening; }

    /** Called on the UI thread when the camera is switched on or off. */
    public void onCameraChange(Runnable r) { cameraListeners.add(r); }

    private void fireCamera() { SwingUtilities.invokeLater(() -> { for (Runnable r : cameraListeners) r.run(); }); }

    /** Switches the camera on (device number index of Camera.deviceNames()) or off. */
    public void setCamera(boolean on, int index, String name) {
        if (engine.isRecording()) {
            message(tr("Kayıt sürerken kamera açılıp kapatılamaz."));
            fireCamera();
            return;
        }
        Camera old = camera;
        camera = null;
        if (old != null) old.close();
        if (!on) {
            fireCamera();
            return;
        }
        cameraOpening = true;
        fireCamera();
        runInBackground(tr("Kamera açılıyor: {0}", name), () -> {
            try {
                camera = Camera.open(index, name);
                message(tr("Kamera açık: {0} ({1}x{2}, {3} kare/sn)", name, camera.width(), camera.height(), camera.fps()));
            } finally {
                cameraOpening = false;
                fireCamera();
            }
        });
    }

    /**
     * The camera starts together with the count-in. Its first frame therefore belongs to the
     * timeline position before the take, minus the output latency: what you hear (and react
     * to on camera) comes out of the speakers that much later than the engine plays it.
     */
    private void startCameraRecording() {
        Camera c = camera;
        if (c == null || c.error() != null) return;
        String time = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").format(new java.util.Date());
        videoAnchor = engine.recordStart() - engine.countInSamples() - engine.outputLatency();
        videoRate = project.sampleRate;
        c.startRecording(new File(new File(project.folder, "video"), "kamera-" + time + ".mp4"));
    }

    private void finishCameraRecording() {
        Camera c = camera;
        if (c == null || !c.isRecording()) return;
        long anchor = videoAnchor;
        int rate = videoRate;
        String folder = String.valueOf(project.folder);
        runInBackground(tr("Video kaydı kapatılıyor..."), () -> {
            Camera.Result r = c.stopRecording();
            if (r == null) {
                message(c.error() != null ? tr("Video kaydedilemedi: {0}", c.error()) : tr("Video kaydedilemedi."));
                return;
            }
            long start = anchor + Math.round(r.startOffsetNanos() * rate / 1e9);
            long length = Math.round(r.durationNanos() * rate / 1e9);
            SwingUtilities.invokeLater(() -> {
                if (!folder.equals(String.valueOf(project.folder))) return; // another project was opened meanwhile
                project.addVideo(new VideoTake(r.file(), start, length, tr("Video {0}", project.videos().length + 1)));
                message(tr("Ses ve video kaydedildi. Çal'a basınca video sağ panelde sesle birlikte oynar; MP4'ü \"Dışa aktar\" ekranından alırsın."));
                saveQuietly();
            });
        });
    }

    /** Timeline position of the camera recording that is running now (its first frame, roughly). */
    public long liveVideoStart() { return videoAnchor; }

    /**
     * Deletes a camera recording: out of the project and its MP4 off the disk (the sound of
     * the take stays). Asks first.
     */
    public void deleteVideo(VideoTake v) {
        if (v == null) return;
        if (engine.isRecording()) {
            message(tr("Kayıt sürerken video silinemez."));
            return;
        }
        int r = JOptionPane.showConfirmDialog(window, tr("\"{0}\" silinsin mi?\nVideo dosyası ({1}) diskten de silinir. Ses kayıtları kalır.", v.name(), v.file().getName()),
                tr("Videoyu sil"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return;
        project.removeVideo(v);
        if (selectedVideo == v) selectedVideo = null;
        guitarstudio.video.Thumbnails.forget(v.file());
        project.changed();
        saveQuietly();
        File f = v.file();
        // the preview may still have the file open for a moment: try for two seconds
        Thread th = new Thread(() -> {
            for (int i = 0; i < 20 && f.exists(); i++) {
                if (f.delete()) break;
                try { Thread.sleep(100); } catch (InterruptedException e) { return; }
            }
            if (f.exists()) f.deleteOnExit();
            message(f.exists() ? tr("{0} projeden silindi; dosya program kapanınca silinecek.", v.name()) : tr("{0} silindi.", v.name()));
        }, "delete-video");
        th.setDaemon(true);
        th.start();
    }

    public void toStart() { engine.seek(0); }

    // ---- tracks and clips ----

    public Track addTrack() {
        Track t = new Track(tr("Kanal {0}", project.tracks().length + 1));
        t.input = 0;
        project.addTrack(t);
        project.selected = t;
        project.changed();
        return t;
    }

    public void removeTrack(Track t) {
        if (t == null) return;
        if (t.clips().length > 0) {
            int r = JOptionPane.showConfirmDialog(window, tr("\"{0}\" kanalı ve üstündeki kayıtlar projeden silinsin mi?\n(WAV dosyaları diskte kalır.)", t.name),
                    tr("Kanalı sil"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (r != JOptionPane.OK_OPTION) return;
        }
        project.removeTrack(t);
        releasePlugins(new Track[]{t});
        saveQuietly();
    }

    public void renameTrack(Track t) {
        if (t == null) return;
        String name = JOptionPane.showInputDialog(window, tr("Kanalın adı:"), t.name);
        if (name != null && !name.isBlank()) {
            t.name = name.trim();
            project.changed();
        }
    }

    /**
     * Adds audio files (backing track, drum loop...) at the start, each on a new track.
     * Any common format: WAV, MP3, M4A, FLAC... (see AudioImport). A WAV copy goes into
     * the project's audio folder.
     */
    public void importAudio() {
        File[] files = FileDialogs.openFiles(window, tr("Ses dosyası ekle (altlık)"), lastImportFolder, true,
                new FileDialogs.Filter(tr("Ses dosyaları (WAV, MP3, M4A, FLAC, OGG, WMA, AIFF...)"), AudioImport.EXTENSIONS)).toArray(new File[0]);
        if (files.length == 0) return;
        lastImportFolder = files[0].getParentFile();
        Project p = project;
        File folder = p.folder;
        File audioFolder = new File(folder, "audio");
        runInBackground(tr("Dosya okunuyor: {0}", files[0].getName()), () -> {
            int done = 0;
            for (File f : files) {
                message(tr("Dosya okunuyor: {0}", f.getName()));
                AudioData data;
                try {
                    data = AudioImport.importFile(f, p.sampleRate, audioFolder);
                } catch (IOException | RuntimeException e) {
                    message(tr("Eklenemedi: {0}", e.getMessage()));
                    continue;
                }
                done++;
                SwingUtilities.invokeLater(() -> {
                    if (!folder.equals(project.folder)) return; // another project was opened meanwhile
                    Track t = new Track(AudioImport.baseName(f));
                    t.input = -1;
                    t.addClip(new Clip(data, 0, 0, data.length(), f.getName()));
                    project.addTrack(t);
                    project.selected = t;
                    project.changed();
                    message(tr("Eklendi: {0}", f.getName()));
                    saveQuietly();
                });
            }
            if (done > 1) message(tr("{0} dosya eklendi.", done));
        });
    }

    private File lastImportFolder;

    /**
     * Asks for a YouTube link and puts the video's sound on a new track, like a backing
     * track from a file. The audio is downloaded with yt-dlp (see YouTubeImport); a WAV
     * copy goes into the project's audio folder.
     */
    public void importYouTube() {
        String link = clipboardText();
        if (!YouTubeImport.looksLikeYouTube(link)) link = "";
        Object answer = JOptionPane.showInputDialog(window,
                tr("YouTube linkini yapıştır (videonun sesi yeni bir kanala eklenir):"),
                tr("YouTube'dan ses ekle"), JOptionPane.PLAIN_MESSAGE, null, null, link);
        if (answer == null) return;
        String url = answer.toString().trim();
        if (url.isEmpty()) return;
        if (!YouTubeImport.looksLikeYouTube(url)) {
            JOptionPane.showMessageDialog(window, tr("Bu bir YouTube linki değil:\n{0}", url),
                    tr("YouTube'dan ses ekle"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        File tool = YouTubeImport.findTool();
        if (tool == null) {
            int r = JOptionPane.showConfirmDialog(window,
                    tr("YouTube'dan ses almak için ücretsiz yt-dlp aracı gerekiyor (tek dosya, yaklaşık 20 MB).\n"
                            + "Resmi sayfasından şu klasöre indirilsin mi?\n{0}", YouTubeImport.toolsFolder()),
                    tr("YouTube'dan ses ekle"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r != JOptionPane.OK_OPTION) return;
        }
        Project p = project;
        File folder = p.folder;
        File audioFolder = new File(folder, "audio");
        File downloads = new File(audioFolder, "youtube-indirme");
        runInBackground(tr("YouTube: hazırlanıyor..."), () -> {
            File exe = tool;
            if (exe == null) {
                int[] last = {-1};
                exe = YouTubeImport.downloadTool(f -> {
                    int pct = (int) (f * 100);
                    if (f >= 0 && pct != last[0]) { last[0] = pct; message(tr("yt-dlp indiriliyor: %{0}", pct)); }
                });
            }
            int[] last = {-1};
            YouTubeImport.Result res;
            try {
                res = YouTubeImport.download(exe, url, downloads, f -> {
                    int pct = (int) (f * 100);
                    if (pct != last[0]) { last[0] = pct; message(tr("YouTube sesi indiriliyor: %{0}", pct)); }
                });
            } catch (IOException e) {
                message(tr("YouTube'dan alınamadı: {0}", e.getMessage()));
                return;
            }
            message(tr("Ses okunuyor: {0}", res.title()));
            AudioData data;
            try {
                data = AudioImport.importFile(res.file(), p.sampleRate, audioFolder);
            } finally {
                // only the WAV copy is kept, like with imported files
                if (!res.file().delete()) res.file().deleteOnExit();
                downloads.delete();
            }
            String title = res.title();
            SwingUtilities.invokeLater(() -> {
                if (!folder.equals(project.folder)) return; // another project was opened meanwhile
                Track t = new Track(title.length() > 40 ? title.substring(0, 40).trim() + "…" : title);
                t.input = -1;
                t.addClip(new Clip(data, 0, 0, data.length(), title));
                project.addTrack(t);
                project.selected = t;
                project.changed();
                message(tr("Eklendi: {0}", title));
                saveQuietly();
            });
        });
    }

    /** Text on the clipboard, or "" (used to pre-fill the YouTube link). */
    private static String clipboardText() {
        try {
            Object o = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .getData(java.awt.datatransfer.DataFlavor.stringFlavor);
            return o == null ? "" : o.toString().trim();
        } catch (Exception | Error e) {
            return "";
        }
    }

    public Track trackOf(Clip c) {
        for (Track t : project.tracks()) for (Clip x : t.clips()) if (x == c) return t;
        return null;
    }

    public void deleteSelectedClip() {
        Clip c = selectedClip;
        Track t = trackOf(c);
        if (t == null) return;
        editClips(t, List.of(c), List.of());
        selectedClip = null;
        message(tr("Silindi: {0}. Geri almak için: {1}", c.name, Shortcuts.text(Shortcuts.get("undo"))));
    }

    // ---- editing clips; every edit can be undone ----

    private final ClipHistory history = new ClipHistory();

    /** Replaces a clip and selects the new one. */
    public void editClip(Track t, Clip old, Clip with) {
        if (editClips(t, List.of(old), List.of(with))) selectedClip = with;
    }

    private boolean editClips(Track t, List<Clip> before, List<Clip> after) {
        if (!t.swapClips(before, after)) return false;
        history.add(new ClipHistory.Edit(t, before, after));
        project.changed();
        saveQuietly();
        return true;
    }

    /** Takes back the last edit of a clip (not a recording). */
    public void undo() {
        ClipHistory.Edit e = history.take();
        while (e != null && !List.of(project.tracks()).contains(e.track())) e = history.take(); // its track was deleted
        if (e == null) {
            message(tr("Geri alınacak bir düzenleme yok."));
            return;
        }
        if (!e.track().swapClips(e.after(), e.before())) {
            message(tr("Son düzenleme geri alınamadı: üstüne yeni kayıt yapılmış."));
            return;
        }
        selectedClip = e.before().size() == 1 ? e.before().get(0) : null;
        project.changed();
        saveQuietly();
        message(tr("Düzenleme geri alındı."));
    }

    /** The same clip once more, right after itself. */
    public void duplicate(Track t, Clip c) {
        Clip copy = c.moveTo(c.end());
        if (editClips(t, List.of(), List.of(copy))) selectedClip = copy;
    }

    /** The volume (dB) that brings the clip's highest peak to -1 dB, or null when it is silent. */
    static Float levelFor(Clip c) {
        float peak = c.peak();
        if (peak < 1e-5f) return null;
        double db = -1 - 20 * Math.log10(peak);
        return (float) Math.max(-ClipEffectsDialog.MAX_DB, Math.min(ClipEffectsDialog.MAX_DB, db));
    }

    public void normalize(Track t, Clip c) {
        Float db = levelFor(c);
        if (db == null) {
            message(tr("Bu kayıtta ses yok."));
            return;
        }
        editClip(t, c, c.withLevels(db, c.fadeIn, c.fadeOut));
        message(tr("{0}: ses {1} dB ayarlandı.", c.name, Theme.db(db)));
    }

    /** Opens the clip's effects window; effect = the one to switch on, or null. */
    public void openClipEffects(Track t, Clip c, String effect) {
        if (engine.isRecording()) {
            message(tr("Önce kaydı durdur."));
            return;
        }
        java.awt.Window owner = window instanceof java.awt.Window ? (java.awt.Window) window : SwingUtilities.getWindowAncestor(window);
        ClipEffectsDialog.open(owner, this, t, c, effect);
    }

    /** Lets the track's current tone play a take that was recorded with another one. */
    public void removeRecordedTone(Track t, Clip c) {
        Clip clean = c.withoutWet();
        if (clean.effects.isEmpty()) {
            toneRemoved(t, c, clean);
            return;
        }
        runInBackground(tr("Efekt hazırlanıyor..."), () -> {
            Clip done = guitarstudio.audio.ClipEffects.render(clean);
            SwingUtilities.invokeLater(() -> toneRemoved(t, c, done));
        });
    }

    private void toneRemoved(Track t, Clip c, Clip clean) {
        editClip(t, c, clean);
        message(tr("{0} artık temiz kayıttan, kanalın şu anki tonuyla çalıyor.", c.name));
    }

    /** "1,50 sn" */
    static String seconds(double s) {
        return tr("{0} sn", String.format(java.util.Locale.ROOT, "%.2f", s).replace('.', guitarstudio.i18n.Lang.decimalMark()));
    }

    /** Splits the clip under the playhead on the selected track. */
    public void splitAtPlayhead() {
        Track t = project.selected;
        if (t == null) return;
        long at = engine.position();
        for (Clip c : t.clips()) {
            if (at <= c.start || at >= c.end()) continue;
            if (editClips(t, List.of(c), List.of(c.slice(c.start, at), c.slice(at, c.end())))) selectedClip = null;
            return;
        }
        message(tr("Oynatma çizgisinin altında, seçili kanalda bölünecek kayıt yok."));
    }

    // ---- plugins (5 slots per track) ----

    /** Puts one of the program's own effects into a slot and opens its window. */
    public void addBuiltIn(Track t, int slot, String id) {
        if (slot < 0 || t.plugins()[slot] != null) return;
        Plugin p = BuiltIns.create(id);
        p.prepare(engine.pluginSampleRate(), engine.pluginMaxBlock());
        t.setPlugin(slot, p);
        project.changed();
        PluginWindows.open(window, p, t.name);
        saveQuietly();
    }

    /** Loads a VST from disk (takes a few seconds for Guitar Rig / BIAS FX) and opens its window. */
    public void addVst(Track t, int slot, PluginScanner.Found f) {
        if (slot < 0 || t.plugins()[slot] != null) return;
        double rate = engine.pluginSampleRate();
        int block = engine.pluginMaxBlock();
        runInBackground(tr("{0} açılıyor...", f.name()), () -> {
            VstPlugin p;
            try {
                p = VstPlugin.load(f.file(), rate, block);
            } catch (Exception | LinkageError e) {
                message(tr("{0} açılamadı: {1}", f.name(), e.getMessage()));
                return;
            }
            SwingUtilities.invokeLater(() -> {
                boolean stillThere = java.util.Arrays.asList(project.tracks()).contains(t);
                if (!stillThere || t.plugins()[slot] != null) {
                    closeLater(p);
                    return;
                }
                t.setPlugin(slot, p);
                project.changed();
                if (toneRack(t) != null || !ToneSwitcher.externals(t).equals(p.name())) selectPlugin(t, p); // one plugin or tone at a time
                message(p.hasEditor() ? tr("{0} eklendi", p.name()) : tr("{0} eklendi (kendi penceresi yok)", p.name()));
                PluginWindows.open(window, p, t.name);
                saveQuietly();
            });
        });
    }

    public void removePlugin(Track t, int slot) {
        Plugin p = t.plugins()[slot];
        if (p == null) return;
        t.setPlugin(slot, null);
        project.changed();
        PluginWindows.close(p);
        engine.awaitBlocks(); // the audio thread may still be inside p.process()
        closeLater(p);
        saveQuietly();
    }

    /** Moves a plugin one slot up (-1) or down (+1); the order is the order the sound goes through. */
    public void movePlugin(Track t, int slot, int dir) {
        int other = slot + dir;
        if (other < 0 || other >= Track.MAX_PLUGINS) return;
        Plugin a = t.plugins()[slot], b = t.plugins()[other];
        t.setPlugin(other, a);
        t.setPlugin(slot, b);
        project.changed();
    }

    public void toggleBypass(Track t, int slot) {
        Plugin p = t.plugins()[slot];
        if (p == null) return;
        p.bypassed = !p.bypassed;
        project.changed();
    }

    public void openPlugin(Track t, int slot) {
        Plugin p = t.plugins()[slot];
        if (p == null) return;
        if (p instanceof ToneRack) { // a tone is edited on the Efektler screen
            if (project.selected != t) {
                project.selected = t;
                project.changed();
            }
            showScreen("effects");
            return;
        }
        if (p instanceof VstPlugin && !((VstPlugin) p).hasEditor()) message(tr("{0} pluginin kendi penceresi yok.", p.name()));
        PluginWindows.open(window, p, t.name);
    }

    // ---- tones (Efektler screen, tone switching like a multi-effects processor) ----

    /** The first tone in a track's slots, or null. */
    public static ToneRack toneRack(Track t) {
        if (t == null) return null;
        for (Plugin p : t.plugins()) if (p instanceof ToneRack) return (ToneRack) p;
        return null;
    }

    /**
     * The track the tone keys and the processor display work on: the selected track if it
     * has a tone or a VST plugin, else the first armed track with a tone, else any track with a tone, else
     * the selected track (it gets a tone on the first switch).
     */
    public Track toneTrack() {
        Track sel = project.selected;
        if (toneRack(sel) != null || !ToneSwitcher.externals(sel).isEmpty()) return sel; // a tone or a VST of its own
        for (Track t : project.tracks()) if (t.armed && toneRack(t) != null) return t;
        for (Track t : project.tracks()) if (toneRack(t) != null) return t;
        if (sel != null) return sel;
        Track[] ts = project.tracks();
        return ts.length > 0 ? ts[0] : null;
    }

    /** Plays a tone on a track: into its tone slot, or a new one in the first free slot (or the given slot). */
    public ToneRack loadTone(Track t, guitarstudio.tone.Tone tone, int slot) {
        if (t == null || tone == null) return null;
        ToneRack rack = toneRack(t);
        if (rack == null) {
            int free = slot >= 0 && t.plugins()[slot] == null ? slot : t.firstFreeSlot();
            if (free < 0) {
                message(tr("{0} kanalında boş plugin slotu yok (en fazla {1}). Bir slotu boşalt.", t.name, Track.MAX_PLUGINS));
                return null;
            }
            rack = (ToneRack) BuiltIns.create("tone");
            rack.prepare(engine.pluginSampleRate(), engine.pluginMaxBlock());
            rack.load(tone);
            t.setPlugin(free, rack);
        } else {
            rack.load(tone);
        }
        project.changed();
        saveQuietly();
        return rack;
    }

    public ToneRack loadTone(Track t, guitarstudio.tone.Tone tone) { return loadTone(t, tone, -1); }

    /**
     * Takes the tone off a track: the guitar is heard clean again (other plugins stay).
     * The tone itself stays in Tonlarım.
     */
    public void clearTone(Track t) {
        ToneRack rack = toneRack(t);
        if (rack == null) {
            message(t == null ? tr("Kanal yok.") : tr("{0} kanalında ton yok, ses zaten temiz.", t.name));
            return;
        }
        Plugin[] ps = t.plugins();
        for (int i = 0; i < ps.length; i++) {
            if (ps[i] == rack) {
                removePlugin(t, i);
                break;
            }
        }
        message(tr("Ton temizlendi: {0} artık temiz (efektsiz) çalıyor.", t.name));
        project.changed();
        saveQuietly();
    }

    /** Every Looper pedal in the tones of the tracks, the tone track's first. */
    public java.util.List<guitarstudio.plugin.builtin.Looper> loopers() {
        java.util.List<guitarstudio.plugin.builtin.Looper> out = new java.util.ArrayList<>();
        java.util.List<Track> order = new java.util.ArrayList<>(List.of(project.tracks()));
        Track first = toneTrack();
        if (first != null && order.remove(first)) order.add(0, first);
        for (Track t : order) {
            ToneRack rack = toneRack(t);
            if (rack == null) continue;
            for (Plugin p : rack.chain()) if (p instanceof guitarstudio.plugin.builtin.Looper l) out.add(l);
        }
        return out;
    }

    /** The looper footswitch from the keyboard: tap (record / play / overdub) or stop. */
    public void looperKey(boolean stop) {
        java.util.List<guitarstudio.plugin.builtin.Looper> list = loopers();
        if (list.isEmpty()) {
            message(tr("Tonda Looper pedalı yok: Efektler'de \"Pedal ekle\" ile Looper ekle."));
            return;
        }
        guitarstudio.plugin.builtin.Looper l = list.get(0);
        guitarstudio.plugin.builtin.Looper.State before = l.state();
        if (stop) l.stop(); else l.tap();
        String next;
        if (stop) next = before == guitarstudio.plugin.builtin.Looper.State.EMPTY ? tr("döngü yok") : tr("durdu");
        else switch (before) {
            case EMPTY: next = tr("kayıt başladı (bitirmek için tekrar bas)"); break;
            case RECORDING: next = tr("döngü çalıyor"); break;
            case PLAYING: next = tr("üstüne kayıt"); break;
            case OVERDUB: next = tr("döngü çalıyor"); break;
            default: next = tr("baştan çalıyor"); break;
        }
        message(tr("Looper: {0}", next));
    }

    /**
     * Puts the looper's loop on a new track at the playhead, four times in a row, so it can be
     * edited, mixed and exported as a track of its own. (A take recorded while the loop plays
     * already holds it in its wet sound, see Clip.wet.)
     */
    public void loopToTrack(guitarstudio.plugin.builtin.Looper l) {
        float[][] loop = l.copyLoop();
        if (loop == null) {
            message(tr("Looper'da kaydedilmiş bir döngü yok."));
            return;
        }
        int sr = (int) Math.round(l.sampleRate());
        if (sr != project.sampleRate) {
            loop = guitarstudio.audio.Resampler.resample(loop, sr, project.sampleRate);
            sr = project.sampleRate;
        }
        File file = new File(new File(project.folder, "audio"), "looper-" + System.currentTimeMillis() + ".wav");
        try {
            guitarstudio.audio.WavFile.write(file, loop, 0, loop[0].length, sr, 32);
        } catch (IOException e) {
            message(tr("Döngü kaydedilemedi: {0}", e.getMessage()));
            return;
        }
        AudioData data = new AudioData(loop, sr, file);
        Track t = new Track("Looper");
        t.input = -1;
        long at = engine.position();
        for (int i = 0; i < 4; i++) t.addClip(new Clip(data, at + (long) i * data.length(), 0, data.length(), tr("Döngü {0}", i + 1)));
        project.addTrack(t);
        project.changed();
        saveQuietly();
        message(tr("Döngü yeni kanala eklendi ({0} sn, 4 kez arka arkaya). Kanaldaki ses efektsiz: tonu kayıtta zaten var.",
                guitarstudio.i18n.Lang.decimal(String.format(java.util.Locale.ROOT, "%.1f", data.length() / (double) sr))));
    }

    // ---- tone switching: the tones on Pedalım and the VST plugins of the track, as one list ----

    /**
     * What the tone switcher steps through on a track: the tones on Pedalım (Ayarlar > Ton
     * geçişleri), then the VST plugins on that track (Guitar Rig, BIAS FX...). A VST counts as
     * one tone of its own: only one of them plays at a time, never "tone + plugin".
     */
    public java.util.List<Object> switchItems(Track t) {
        java.util.List<Object> out = new java.util.ArrayList<>(tones.switchList());
        if (t != null) for (Plugin p : t.plugins()) if (p instanceof VstPlugin) out.add(p);
        return out;
    }

    /** What plays on a track now: its tone (library entry, or the rack when not in the library), the VST that is on, or null. */
    public Object currentItem(Track t) {
        ToneRack r = toneRack(t);
        if (r != null) {
            guitarstudio.tone.ToneLibrary.Entry e = tones.find(r.toneName());
            return e != null ? e : r;
        }
        if (t != null) for (Plugin p : t.plugins()) if (p instanceof VstPlugin && !p.bypassed) return p;
        return null;
    }

    /** Next (+1) or previous (-1) item of switchItems() on toneTrack(). */
    public void stepTone(int dir) {
        Track t = toneTrack();
        if (t == null) {
            message(tr("Önce bir kanal ekle."));
            return;
        }
        java.util.List<Object> list = switchItems(t);
        if (list.isEmpty()) {
            message(tr("Pedalım boş: Ayarlar > Ton geçişleri'nden Pedalım'a ton ekle."));
            return;
        }
        int i = list.indexOf(currentItem(t));
        int next = i < 0 ? (dir > 0 ? 0 : list.size() - 1) : Math.floorMod(i + dir, list.size());
        Object item = list.get(next);
        if (item instanceof guitarstudio.tone.ToneLibrary.Entry e) selectTone(t, e);
        else selectPlugin(t, (Plugin) item);
    }

    /** Switches a track to a library tone (its own key, a click in a list); its VST plugins are bypassed. */
    public void selectTone(Track t, guitarstudio.tone.ToneLibrary.Entry e) {
        if (t == null || e == null) return;
        if (loadTone(t, e.tone) != null) {
            for (Plugin p : t.plugins()) if (p instanceof VstPlugin) p.bypassed = true;
            project.changed();
            int n = tones.pedalNumber(e.name());
            message(tr("Ton: {0} {1}  ({2})", String.format("%02d", n > 0 ? n : tones.number(e.name())), tr(e.name()), t.name));
        }
    }

    /**
     * Plays one VST plugin of a track as its tone: the tone comes off the track and its other
     * VST plugins are bypassed. They all stay loaded, so switching back is instant and keeps
     * the plugin's own settings.
     */
    public void selectPlugin(Track t, Plugin vst) {
        if (t == null || vst == null) return;
        ToneRack r = toneRack(t);
        Plugin[] ps = t.plugins();
        for (int i = 0; i < ps.length; i++) if (r != null && ps[i] == r) removePlugin(t, i);
        for (Plugin p : t.plugins()) if (p instanceof VstPlugin) p.bypassed = p != vst;
        project.changed();
        saveQuietly();
        message(tr("Plugin: {0}  ({1})", vst.name(), t.name));
    }

    /** Takes every plugin out of these tracks and closes them (project closed, track deleted). */
    private void releasePlugins(Track[] tracks) {
        java.util.List<Plugin> list = new java.util.ArrayList<>();
        for (Track t : tracks) {
            for (int i = 0; i < Track.MAX_PLUGINS; i++) {
                Plugin p = t.plugins()[i];
                if (p == null) continue;
                list.add(p);
                t.setPlugin(i, null);
                PluginWindows.close(p);
            }
        }
        if (list.isEmpty()) return;
        engine.awaitBlocks();
        for (Plugin p : list) closeLater(p);
    }

    private static void closeLater(Plugin p) {
        Thread th = new Thread(p::close, "plugin-close");
        th.setDaemon(true);
        th.start();
    }

    /** Program exit: stop the sound card first, then close the plugins. */
    public void shutdown() {
        LiveStream s = live;
        if (s != null) {
            s.stop();
            s.join(10_000);
        }
        Camera c = camera;
        camera = null;
        if (c != null) c.close(); // also finishes an MP4 that is still being written
        engine.shutdown();
        for (Track t : project.tracks()) for (Plugin p : t.plugins()) if (p != null) p.close();
    }

    // ---- project files ----

    /** Asks for the name and settings of a new project, then opens it. */
    public void newProject() {
        java.awt.Window owner = window instanceof java.awt.Window ? (java.awt.Window) window : SwingUtilities.getWindowAncestor(window);
        ProjectStore.NewProject n = NewProjectDialog.ask(owner);
        if (n != null) newProject(n);
    }

    private void newProject(ProjectStore.NewProject n) {
        if (!leaveScratch()) return;
        if (engine.isPlaying()) stop();
        saveQuietly();
        releasePlugins(project.tracks());
        ProjectStore.createNew(project, n);
        selectedClip = null;
        selectedVideo = null;
        history.clear();
        engine.seek(0);
        message(tr("Yeni proje: {0}", project.folder));
        saveQuietly();
    }

    /** Opens the start screen again (Proje menu) and does what the user picks there. */
    public void showStartScreen() {
        java.awt.Window owner = window instanceof java.awt.Window ? (java.awt.Window) window : SwingUtilities.getWindowAncestor(window);
        StartScreen.Choice c = StartScreen.show(owner, project.scratch ? null : new java.io.File(project.folder, ProjectStore.FILE_NAME));
        switch (c.action) {
            case NEW: newProject(c.project); break;
            case OPEN: openProject(c.file); break;
            case FREE_PLAY: freePlay(); break;
            default: break;
        }
    }

    /** "Projesiz çal": an empty session in a temporary folder that is not remembered. */
    public void freePlay() {
        if (project.scratch && project.end() == 0) return; // already playing freely, nothing recorded
        if (!leaveScratch()) return;
        if (engine.isPlaying()) stop();
        saveQuietly();
        releasePlugins(project.tracks());
        ProjectStore.createScratch(project);
        selectedClip = null;
        selectedVideo = null;
        history.clear();
        engine.seek(0);
        message(tr("Projesiz çalıyorsun: kayıtlar saklanmaz. Beğendiğin bir kayıt olursa Ctrl+S ile projeye çevir."));
    }

    public void openProject() {
        File f = FileDialogs.openFile(window, tr("Proje aç"), ProjectStore.defaultRoot(),
                new FileDialogs.Filter(tr("GuitarStudio projesi ({0})", ProjectStore.FILE_NAME), "gstudio"));
        if (f == null) return;
        if (f.isDirectory()) f = new File(f, ProjectStore.FILE_NAME);
        openProject(f);
    }

    /** Opens the given project.gstudio (start screen, "Proje aç..."). */
    public void openProject(File file) {
        if (!file.isFile()) {
            message(tr("Proje bulunamadı: {0}", file));
            return;
        }
        if (!leaveScratch()) return;
        if (engine.isPlaying()) stop();
        saveQuietly();
        releasePlugins(project.tracks());
        double rate = engine.pluginSampleRate();
        int block = engine.pluginMaxBlock();
        runInBackground(tr("Proje açılıyor..."), () -> {
            List<String> problems = ProjectStore.load(project, file, rate, block);
            SwingUtilities.invokeLater(() -> {
                selectedClip = null;
                selectedVideo = null;
                history.clear();
                engine.seek(0);
                project.changed();
                message(problems.isEmpty() ? tr("Açıldı: {0}", project.name) : tr("Açıldı, eksik dosyalar: {0}", String.join(", ", problems)));
            });
        });
    }

    /**
     * Before leaving a "Projesiz çal" session that has recordings: they would be lost,
     * so ask first. Returns false when the user wants to stay.
     */
    public boolean leaveScratch() {
        if (!project.scratch || (project.end() == 0 && project.videos().length == 0 && project.liveTakes().length == 0)) return true;
        Object[] options = {tr("Projeye kaydet"), tr("Kaydetme"), tr("Vazgeç")};
        int r = JOptionPane.showOptionDialog(window,
                tr("Projesiz çalarken yaptığın kayıtlar saklanmıyor.\nBunları yeni bir proje olarak kaydetmek ister misin?"),
                tr("Kayıtlar silinecek"), JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        if (r == 0) return keepScratch(false);
        return r == 1;
    }

    public void save() {
        if (project.scratch) {
            keepScratch(true);
            return;
        }
        try {
            ProjectStore.save(project);
            message(tr("Kaydedildi: {0}", new File(project.folder, ProjectStore.FILE_NAME)));
        } catch (IOException e) {
            message(tr("Proje kaydedilemedi: {0}", e.getMessage()));
        }
    }

    /**
     * Turns the "Projesiz çal" session into a real project: copies the temporary folder
     * (recordings, videos, plugin settings) to Documents\GuitarStudio\project-NN.
     * With reopen the copy is opened right away, so the work goes on in the new folder.
     */
    private boolean keepScratch(boolean reopen) {
        if (engine.isRecording()) {
            message(tr("Önce kaydı durdur."));
            return false;
        }
        if (engine.isPlaying()) stop();
        File from = project.folder;
        File to = ProjectStore.freshFolder();
        String oldName = project.name;
        try {
            project.name = to.getName();
            ProjectStore.save(project);
            ProjectStore.copyTree(from, to);
        } catch (IOException e) {
            project.name = oldName;
            message(tr("Proje kaydedilemedi: {0}", e.getMessage()));
            return false;
        }
        if (reopen) {
            project.scratch = false; // the copy is a real project: no question on the way out
            openProject(new File(to, ProjectStore.FILE_NAME));
        }
        message(tr("Proje olarak kaydedildi: {0}", to));
        return true;
    }

    public void saveQuietly() {
        try {
            if (project.folder != null) ProjectStore.save(project);
        } catch (IOException e) {
            message(tr("Proje kaydedilemedi: {0}", e.getMessage()));
        }
    }

    // ---- messages and background work ----

    public void onMessage(Consumer<String> l) { messageListeners.add(l); }

    public void message(String text) {
        SwingUtilities.invokeLater(() -> { for (Consumer<String> l : messageListeners) l.accept(text); });
    }

    public interface Task { void run() throws Exception; }

    public void runInBackground(String startMessage, Task task) {
        message(startMessage);
        Thread t = new Thread(() -> {
            try {
                task.run();
            } catch (Exception e) {
                message(tr("Hata: {0}", e.getMessage()));
            }
        }, "background");
        t.setDaemon(true);
        t.start();
    }

    /** Input channel name for display, e.g. "Giriş 1 · Realtek ...". */
    public String inputLabel(int ch) {
        if (ch < 0) return tr("Giriş yok");
        String[] names = engine.inputNames();
        if (ch < names.length) return tr("Giriş {0} · {1}", ch + 1, names[ch]);
        return tr("Giriş {0}", ch + 1);
    }

    /** Choices for input combo boxes: "Giriş yok", then every ASIO input. */
    public String[] inputChoices() {
        String[] names = engine.inputNames();
        int n = Math.max(names.length, 2);
        String[] out = new String[n + 1];
        out[0] = tr("Giriş yok");
        for (int i = 0; i < n; i++) out[i + 1] = inputLabel(i);
        return out;
    }
}

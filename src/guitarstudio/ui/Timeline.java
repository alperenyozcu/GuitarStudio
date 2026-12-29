package guitarstudio.ui;

import static guitarstudio.i18n.Lang.tr;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;

import guitarstudio.model.AudioData;
import guitarstudio.model.Clip;
import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.model.VideoTake;
import guitarstudio.video.Thumbnails;
import guitarstudio.ui.widgets.FlatButton;
import guitarstudio.ui.widgets.Glyph;
import guitarstudio.ui.widgets.Meter;

/**
 * The arrange view: track headers on the left, a bar ruler on top and the clips in the middle,
 * with the edit toolbar under it.
 *
 * Mouse: click empty space = move playhead, drag a clip = move it (snaps to beats, hold Alt
 * for free), double-click a clip = rename, right-click = menu, drag on the ruler = select a
 * range for export, Ctrl + wheel = zoom.
 *
 * While the camera is on (or the project has videos) a "Video" row under the tracks shows
 * the camera recordings as film strips, in step with the sound. A "Canlı yayın" row below it
 * holds the recordings made while on air.
 */
public final class Timeline extends JPanel {

    public static final int ROW_H = 104, RULER_H = 34, HEADER_W = 240;
    private static final int CLIP_H = 80, CLIP_HEAD = 22;

    private final Studio studio;
    private final Project project;
    private final Lanes lanes = new Lanes();
    private final Ruler ruler = new Ruler();
    private final JPanel headers = new JPanel();
    private final JScrollPane scroll;
    private final JCheckBox snap = new JCheckBox(tr("Vuruşa yapıştır"), true);
    private final JLabel trackCount = Ui.text("", Theme.MONO_SM, Theme.TEXT_MUTED);

    private double pxPerSecond = 40;

    public Timeline(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        this.project = studio.project;
        setOpaque(true);
        setBackground(Theme.SURFACE_LOWEST);

        headers.setLayout(new BoxLayout(headers, BoxLayout.Y_AXIS));
        headers.setBackground(Theme.SURFACE_LOW);

        scroll = new JScrollPane(lanes, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_ALWAYS);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setRowHeaderView(headers);
        scroll.setColumnHeaderView(ruler);
        scroll.getRowHeader().setBackground(Theme.SURFACE_LOW);
        JPanel corner = new JPanel(new BorderLayout());
        corner.setBackground(Theme.SURFACE_LOW);
        corner.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 1, Theme.LINE),
                BorderFactory.createEmptyBorder(0, 12, 0, 12)));
        corner.add(Ui.text(tr("Kanallar"), Theme.TITLE_SM, Theme.TEXT), BorderLayout.WEST);
        corner.add(trackCount, BorderLayout.EAST);
        scroll.setCorner(ScrollPaneConstants.UPPER_LEFT_CORNER, corner);
        scroll.getViewport().setBackground(Theme.SURFACE_LOWEST);
        scroll.getHorizontalScrollBar().setUnitIncrement(24);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        JPanel lowerLeft = new JPanel();
        lowerLeft.setBackground(Theme.SURFACE_LOW);
        scroll.setCorner(ScrollPaneConstants.LOWER_LEFT_CORNER, lowerLeft);

        add(scroll, BorderLayout.CENTER);
        add(toolbar(), BorderLayout.SOUTH);

        project.onChange(() -> SwingUtilities.invokeLater(this::rebuild));
        studio.onCameraChange(this::rebuild);
        studio.onLiveChange(this::rebuild);
        rebuild();
    }

    /** The video row is there while the camera is on or the project has a video. */
    private boolean hasVideoRow() {
        return studio.camera() != null || studio.isCameraOpening() || project.videos().length > 0;
    }

    /** The live row opens with the first take that is recorded while on air. */
    private boolean hasLiveRow() { return studio.isRecordingLive() || project.liveTakes().length > 0; }

    /** Number of rows: the tracks, plus the video and live rows. */
    private int rows() { return project.tracks().length + (hasVideoRow() ? 1 : 0) + (hasLiveRow() ? 1 : 0); }

    private final FlatButton liveButton = FlatButton.secondary(tr("Canlı yayın")).icon(Glyph.LIVE, 16, new Color(0xff5252));

    /** "Canlı yayın", or a red "YAYINDA 12:34" while on air. */
    private void updateLiveButton() {
        guitarstudio.live.LiveStream s = studio.live();
        String text = tr("Canlı yayın");
        if (s != null) {
            switch (s.state()) {
                case LIVE: text = tr("YAYINDA {0}", LiveDialog.clock(s.seconds())); break;
                case RECONNECTING: text = tr("Yeniden bağlanıyor"); break;
                default: text = tr("Bağlanıyor"); break;
            }
        }
        if (text.equals(liveButton.getText())) return;
        liveButton.setText(text);
        liveButton.setColors(s != null ? Theme.RED : Theme.CONTAINER_HIGH, s != null ? Color.WHITE : Theme.TEXT);
        liveButton.icon(Glyph.LIVE, 16, s != null ? Color.WHITE : new Color(0xff5252));
        liveButton.revalidate();
    }

    private JComponent toolbar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBackground(Theme.SURFACE_LOW);
        bar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(8, 16, 8, 16)));
        // a second line of buttons in a narrow window, instead of hidden ones
        JPanel left = new JPanel(new guitarstudio.ui.widgets.WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        left.setOpaque(false);
        FlatButton add = FlatButton.primary(tr("Kanal ekle")).icon(Glyph.ADD, 16, Theme.ON_AMBER);
        add.addActionListener(e -> studio.addTrack());
        FlatButton wav = FlatButton.secondary(tr("Ses dosyası ekle (altlık)")).icon(Glyph.AUDIO_FILE, 16, Theme.TEAL_LIGHT);
        wav.setToolTipText(tr("WAV, MP3, M4A, FLAC, OGG... yeni kanala eklenir"));
        wav.addActionListener(e -> studio.importAudio());
        FlatButton yt = FlatButton.secondary(tr("YouTube")).icon(Glyph.YOUTUBE, 16, new java.awt.Color(0xff5252));
        yt.setToolTipText(tr("YouTube linkindeki videonun sesini yeni kanala ekler"));
        yt.addActionListener(e -> studio.importYouTube());
        FlatButton split = FlatButton.secondary(tr("Böl (B)")).icon(Glyph.CUT, 16, Theme.TEXT);
        split.addActionListener(e -> studio.splitAtPlayhead());
        FlatButton del = FlatButton.secondary(tr("Seçili kaydı sil (Del)")).icon(Glyph.DELETE, 16, Theme.TEXT_MUTED);
        del.setColors(Theme.CONTAINER_HIGH, Theme.TEXT_MUTED);
        del.addActionListener(e -> studio.deleteSelectedClip());
        left.add(add);
        left.add(wav);
        left.add(yt);
        liveButton.setToolTipText(tr("YouTube, Twitch, Kick, Instagram ya da TikTok'ta kamera ve tüm kanalların sesiyle canlı yayın"));
        liveButton.addActionListener(e -> LiveDialog.open(this, studio));
        left.add(liveButton);
        left.add(split);
        left.add(del);
        bar.add(left, BorderLayout.CENTER);

        JPanel right = Ui.flow(4);
        right.add(Ui.text(tr("Yakınlık"), Theme.LABEL_SM, Theme.TEXT_MUTED));
        FlatButton zoomOut = FlatButton.secondary("-").height(28);
        zoomOut.setBorder(BorderFactory.createEmptyBorder());
        zoomOut.setPreferredSize(new Dimension(28, 28));
        zoomOut.setToolTipText(tr("Uzaklaştır (Ctrl + teker)"));
        zoomOut.addActionListener(e -> zoom(1 / 1.5, -1));
        FlatButton zoomIn = FlatButton.secondary("+").height(28);
        zoomIn.setBorder(BorderFactory.createEmptyBorder());
        zoomIn.setPreferredSize(new Dimension(28, 28));
        zoomIn.setToolTipText(tr("Yakınlaştır (Ctrl + teker)"));
        zoomIn.addActionListener(e -> zoom(1.5, -1));
        right.add(zoomOut);
        right.add(zoomIn);
        right.add(Ui.hgap(12));
        snap.setOpaque(false);
        snap.setFocusable(false);
        snap.setFont(Theme.LABEL_SM);
        snap.setIconTextGap(6);
        right.add(snap);
        JPanel rightBox = new JPanel(new java.awt.GridBagLayout());
        rightBox.setOpaque(false);
        rightBox.add(right);
        bar.add(rightBox, BorderLayout.EAST);
        return bar;
    }

    /** Rebuilds the track header list after tracks were added, removed or renamed. */
    public void rebuild() {
        headers.removeAll();
        Track[] ts = project.tracks();
        for (int i = 0; i < ts.length; i++) headers.add(new TrackHeader(studio, ts[i], i));
        if (hasVideoRow()) headers.add(new VideoHeader(false));
        if (hasLiveRow()) headers.add(new VideoHeader(true));
        headers.add(javax.swing.Box.createVerticalGlue());
        headers.revalidate();
        trackCount.setText(tr("{0} kanal", ts.length));
        updateSize();
        repaint();
    }

    private void updateSize() {
        int rows = rows();
        long endSamples = Math.max(project.end(), studio.engine.position()) + (long) project.sampleRate * 60;
        int w = Math.max(scroll.getViewport().getWidth(), toX(endSamples) + 1);
        int h = Math.max(rows * ROW_H, 1);
        lanes.setPreferredSize(new Dimension(w, h));
        ruler.setPreferredSize(new Dimension(w, RULER_H));
        headers.setPreferredSize(new Dimension(HEADER_W, h));
        lanes.revalidate();
        ruler.revalidate();
    }

    /** Called ~30 times a second by the main window: playhead, meters, auto-scroll. */
    public void tick() {
        grabLiveThumbnail();
        updateLiveButton();
        if (studio.engine.isPlaying()) {
            int x = toX(studio.engine.position());
            JViewport vp = scroll.getViewport();
            Rectangle view = vp.getViewRect();
            if (x > view.x + view.width - 40 || x < view.x) {
                updateSize();
                int nx = Math.max(0, x - view.width / 5);
                vp.setViewPosition(new java.awt.Point(nx, view.y));
            }
            if (lanes.getPreferredSize().width < x + 200) updateSize();
        }
        lanes.repaint();
        ruler.repaint();
        for (java.awt.Component c : headers.getComponents()) c.repaint();
    }

    // ---- pictures of the camera while it records (the file can only be read afterwards) ----

    private static final int LIVE_THUMB_EVERY_MS = 1000;
    private final java.util.List<long[]> liveThumbTimes = new java.util.ArrayList<>();
    private final java.util.List<java.awt.image.BufferedImage> liveThumbs = new java.util.ArrayList<>();
    private boolean wasRecordingVideo;
    private long lastLiveThumb;

    private boolean recordingVideo() {
        guitarstudio.video.Camera c = studio.camera();
        return c != null && c.isRecording() && studio.engine.isRecording();
    }

    private void grabLiveThumbnail() {
        boolean rec = recordingVideo();
        if (rec && !wasRecordingVideo) {
            liveThumbTimes.clear();
            liveThumbs.clear();
            lastLiveThumb = 0;
        }
        wasRecordingVideo = rec;
        if (!rec) return;
        long now = System.currentTimeMillis();
        if (now - lastLiveThumb < LIVE_THUMB_EVERY_MS) return;
        java.awt.image.BufferedImage f = studio.camera().frame();
        if (f == null) return;
        lastLiveThumb = now;
        liveThumbTimes.add(new long[]{studio.engine.position()});
        liveThumbs.add(Thumbnails.scaled(f));
    }

    // ---- coordinate helpers ----

    int toX(long samples) { return (int) Math.round(samples / (double) project.sampleRate * pxPerSecond); }

    long toSamples(int x) { return Math.max(0, Math.round(x / pxPerSecond * project.sampleRate)); }

    long snapToBeat(long samples) {
        double spb = project.samplesPerBeat();
        return Math.max(0, Math.round(Math.round(samples / spb) * spb));
    }

    private void zoom(double factor, int anchorX) {
        JViewport vp = scroll.getViewport();
        Rectangle view = vp.getViewRect();
        if (anchorX < 0) anchorX = view.x + view.width / 2;
        long anchorSamples = toSamples(anchorX);
        int screenOffset = anchorX - view.x;
        pxPerSecond = Math.max(4, Math.min(800, pxPerSecond * factor));
        updateSize();
        int nx = Math.max(0, toX(anchorSamples) - screenOffset);
        SwingUtilities.invokeLater(() -> vp.setViewPosition(new java.awt.Point(nx, vp.getViewRect().y)));
        repaint();
    }

    private static final Color BAR_LINE = new Color(0x1E2228);
    private static final Color BEAT_LINE = new Color(0x14181D);

    /** Draws bar and beat lines, shared by ruler (with bar numbers) and lanes. */
    private void paintGrid(Graphics2D g, Rectangle clip, int height, boolean labels) {
        double spb = project.samplesPerBeat();
        int bpb = project.beatsPerBar;
        double pxPerBeat = spb / project.sampleRate * pxPerSecond;
        // show fewer labels when zoomed out
        int barStep = 1;
        while (pxPerBeat * bpb * barStep < 56) barStep *= 2;
        long firstBeat = (long) Math.floor(toSamples(clip.x) / spb);
        long lastBeat = (long) Math.ceil(toSamples(clip.x + clip.width) / spb) + 1;
        FontMetrics fm = g.getFontMetrics();
        for (long b = Math.max(0, firstBeat); b <= lastBeat; b++) {
            int x = toX(Math.round(b * spb));
            boolean bar = b % bpb == 0;
            long barIndex = b / bpb;
            if (bar && barIndex % barStep == 0) {
                if (labels) {
                    g.setColor(Theme.TEXT_MUTED);
                    g.drawString(String.valueOf(barIndex + 1), x + 6, (height + fm.getAscent()) / 2 - 1);
                } else {
                    g.setColor(BAR_LINE);
                    g.drawLine(x, 0, x, height);
                }
            } else if (!labels && pxPerBeat > 14) {
                g.setColor(BEAT_LINE);
                g.drawLine(x, 0, x, height);
            }
        }
    }

    // =====================================================================

    /** The ruler above the lanes: bar numbers, playhead marker, export range. */
    private final class Ruler extends JComponent {
        private int pressX = -1;

        Ruler() {
            setOpaque(true);
            setToolTipText(tr("Tıkla: oynatma çizgisini taşı  ·  Sürükle: dışa aktarma aralığı seç  ·  Sağ tık: aralığı kaldır"));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isRightMouseButton(e)) {
                        project.regionStart = project.regionEnd = -1;
                        repaint();
                        lanes.repaint();
                        return;
                    }
                    pressX = e.getX();
                }

                @Override public void mouseDragged(MouseEvent e) {
                    if (pressX < 0 || Math.abs(e.getX() - pressX) < 5) return;
                    long a = toSamples(Math.min(pressX, e.getX())), b = toSamples(Math.max(pressX, e.getX()));
                    if (snap.isSelected() && !e.isAltDown()) { a = snapToBeat(a); b = snapToBeat(b); }
                    project.regionStart = a;
                    project.regionEnd = b;
                    repaint();
                    lanes.repaint();
                }

                @Override public void mouseReleased(MouseEvent e) {
                    if (pressX >= 0 && Math.abs(e.getX() - pressX) < 5) studio.engine.seek(toSamples(e.getX()));
                    pressX = -1;
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            Rectangle clip = g.getClipBounds();
            g.setColor(Theme.SURFACE_LOW);
            g.fillRect(clip.x, 0, clip.width, getHeight());
            g.setColor(Theme.LINE);
            g.drawLine(clip.x, getHeight() - 1, clip.x + clip.width, getHeight() - 1);
            g.setFont(Theme.MONO_SM);
            if (project.regionStart >= 0) {
                int a = toX(project.regionStart), b = toX(project.regionEnd);
                g.setColor(Theme.alpha(Theme.TEAL, 0.25f));
                g.fillRect(a, 0, b - a, getHeight() - 1);
            }
            paintGrid(g, clip, getHeight(), true);
            int x = toX(studio.engine.position());
            g.setColor(Theme.RED);
            g.fillRoundRect(x - 6, 0, 12, 10, 4, 4);
            g.fillRect(x - 1, 8, 2, getHeight());
            g.dispose();
        }
    }

    // =====================================================================

    /** The part of a clip that is being dragged; NONE = the clip itself. */
    private enum Grip {
        NONE(Cursor.DEFAULT_CURSOR), START(Cursor.W_RESIZE_CURSOR), END(Cursor.E_RESIZE_CURSOR),
        FADE_IN(Cursor.HAND_CURSOR), FADE_OUT(Cursor.HAND_CURSOR);

        final int cursor;

        Grip(int cursor) { this.cursor = cursor; }
    }

    /** The clip area. */
    private final class Lanes extends JComponent {
        private Clip dragClip;
        private Track dragTrack;
        private int dragFromX;
        private Grip grip = Grip.NONE;
        private Clip dragNow;       // the clip as it would be if the mouse was released now, or null
        private Clip hover;         // its handles are shown

        Lanes() {
            setOpaque(true);
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { press(e); }
                @Override public void mouseDragged(MouseEvent e) { drag(e); }
                @Override public void mouseReleased(MouseEvent e) { release(); }
                @Override public void mouseMoved(MouseEvent e) { hover(e); }
                @Override public void mouseExited(MouseEvent e) { if (dragClip == null) hover = null; }
                @Override public void mouseWheelMoved(MouseWheelEvent e) {
                    if (e.isControlDown()) zoom(e.getPreciseWheelRotation() < 0 ? 1.25 : 0.8, e.getX());
                    else scroll.dispatchEvent(SwingUtilities.convertMouseEvent(Lanes.this, e, scroll));
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addMouseWheelListener(m);
        }

        private Track trackAt(int y) {
            Track[] ts = project.tracks();
            int row = y / ROW_H;
            return row >= 0 && row < ts.length ? ts[row] : null;
        }

        private Clip clipAt(Track t, int x) {
            if (t == null) return null;
            long s = toSamples(x);
            Clip[] cs = t.clips();
            for (int i = cs.length - 1; i >= 0; i--) if (s >= cs[i].start && s < cs[i].end()) return cs[i];
            return null;
        }

        private VideoTake videoAt(VideoTake[] vs, int x) {
            long s = toSamples(x);
            for (int i = vs.length - 1; i >= 0; i--) if (s >= vs[i].start() && s < vs[i].end()) return vs[i];
            return null;
        }

        /** The recordings of the video or live row at this height, or null outside those rows. */
        private VideoTake[] videoRowAt(int y) {
            int row = y / ROW_H - project.tracks().length;
            if (row < 0) return null;
            if (hasVideoRow() && row-- == 0) return project.videos();
            return hasLiveRow() && row == 0 ? project.liveTakes() : null;
        }

        private void press(MouseEvent e) {
            VideoTake[] videoRow = videoRowAt(e.getY());
            if (videoRow != null) {
                VideoTake v = videoAt(videoRow, e.getX());
                studio.selectedVideo = v;
                studio.selectedClip = null;
                if (v != null && SwingUtilities.isRightMouseButton(e)) {
                    JPopupMenu menu = new JPopupMenu();
                    JMenuItem play = new JMenuItem(tr("Videonun başına git"));
                    play.addActionListener(a -> studio.engine.seek(Math.max(0, v.start())));
                    JMenuItem del = new JMenuItem(tr("Videoyu sil"));
                    del.addActionListener(a -> studio.deleteVideo(v));
                    menu.add(play);
                    if (videoRow == project.liveTakes()) {
                        JMenuItem watch = new JMenuItem(tr("Kaydı izle"));
                        watch.addActionListener(a -> watch(v));
                        menu.add(watch);
                    }
                    menu.addSeparator();
                    menu.add(del);
                    menu.show(this, e.getX(), e.getY());
                } else if (v != null && e.getClickCount() == 2 && videoRow == project.liveTakes()) {
                    watch(v);
                } else if (SwingUtilities.isLeftMouseButton(e)) {
                    studio.engine.seek(toSamples(e.getX()));
                }
                repaint();
                return;
            }
            studio.selectedVideo = null;
            Track t = trackAt(e.getY());
            if (t != null && project.selected != t) {
                project.selected = t;
                project.changed();
            }
            Grip g = gripAt(t, e.getX(), e.getY());
            Clip c = clipAt(t, e.getX());
            studio.selectedClip = c;
            if (c == null) {
                if (SwingUtilities.isLeftMouseButton(e)) studio.engine.seek(toSamples(e.getX()));
                repaint();
                return;
            }
            if (SwingUtilities.isRightMouseButton(e)) {
                clipMenu(t, c, e);
                return;
            }
            if (e.getClickCount() == 2) {
                renameClip(t, c);
                return;
            }
            dragClip = c;
            dragTrack = t;
            dragFromX = e.getX();
            dragNow = null;
            grip = g;
            setCursor(Cursor.getPredefinedCursor(g == Grip.NONE ? Cursor.MOVE_CURSOR : g.cursor));
            repaint();
        }

        /** Opens a live stream recording in Windows' video player. */
        private void watch(VideoTake v) {
            try {
                java.awt.Desktop.getDesktop().open(v.file());
            } catch (java.io.IOException | RuntimeException ex) {
                studio.message(tr("Açılamadı: {0}", ex.getMessage()));
            }
        }

        private void drag(MouseEvent e) {
            if (dragClip == null || (dragNow == null && Math.abs(e.getX() - dragFromX) < 3)) return;
            Clip c = dragClip;
            long by = toSamples(Math.abs(e.getX() - dragFromX)) * (e.getX() > dragFromX ? 1 : -1);
            boolean beat = snap.isSelected() && !e.isAltDown();
            int shortest = project.sampleRate / 20;
            switch (grip) {
                case START: dragNow = c.trimStart(beat ? snapToBeat(c.start + by) : c.start + by, shortest); break;
                case END: dragNow = c.trimEnd(beat ? snapToBeat(c.end() + by) : c.end() + by, shortest); break;
                case FADE_IN: dragNow = c.withLevels(c.gainDb, (int) Math.max(0, Math.min(c.length - c.fadeOut, c.fadeIn + by)), c.fadeOut); break;
                case FADE_OUT: dragNow = c.withLevels(c.gainDb, c.fadeIn, (int) Math.max(0, Math.min(c.length - c.fadeIn, c.fadeOut - by))); break;
                default: dragNow = c.moveTo(Math.max(0, beat ? snapToBeat(c.start + by) : c.start + by)); break;
            }
            if (grip == Grip.FADE_IN) setToolTipText(tr("Fade in: {0}", Studio.seconds(dragNow.fadeIn / (double) project.sampleRate)));
            if (grip == Grip.FADE_OUT) setToolTipText(tr("Fade out: {0}", Studio.seconds(dragNow.fadeOut / (double) project.sampleRate)));
            repaint();
        }

        private void release() {
            Clip a = dragClip, b = dragNow;
            dragClip = null;
            dragNow = null;
            grip = Grip.NONE;
            if (a != null && b != null && (a.start != b.start || a.length != b.length || a.fadeIn != b.fadeIn || a.fadeOut != b.fadeOut)) {
                studio.editClip(dragTrack, a, b);
            }
            setCursor(Cursor.getDefaultCursor());
            repaint();
        }

        // ---- handles of a clip: its edges (trim) and the two dots under its header (fades) ----

        private int clipTop(int row) { return row * ROW_H + (ROW_H - CLIP_H) / 2; }

        private int fadeInX(Clip c) { return Math.max(toX(c.start) + 9, toX(c.start + c.fadeIn)); }

        private int fadeOutX(Clip c) { return Math.min(toX(c.end()) - 9, toX(c.end() - c.fadeOut)); }

        /** Narrow clips have no handles: there would be nothing left to drag them by. */
        private boolean hasHandles(Clip c) { return toX(c.end()) - toX(c.start) >= 48; }

        private Grip gripAt(Track t, int x, int y) {
            Clip c = clipAt(t, x);
            if (c == null || !hasHandles(c)) return Grip.NONE;
            int dy = Math.abs(y - (clipTop(y / ROW_H) + CLIP_HEAD + 8));
            if (dy <= 8) {
                if (Math.abs(x - fadeInX(c)) <= 7) return Grip.FADE_IN;
                if (Math.abs(x - fadeOutX(c)) <= 7) return Grip.FADE_OUT;
            }
            if (x - toX(c.start) <= 5) return Grip.START;
            return toX(c.end()) - x <= 5 ? Grip.END : Grip.NONE;
        }

        private void hover(MouseEvent e) {
            Track t = trackAt(e.getY());
            hover = clipAt(t, e.getX());
            Grip g = gripAt(t, e.getX(), e.getY());
            setCursor(Cursor.getPredefinedCursor(g.cursor));
            setToolTipText(g == Grip.FADE_IN ? tr("Fade in: sürükle, ses yavaşça açılsın")
                    : g == Grip.FADE_OUT ? tr("Fade out: sürükle, ses yavaşça kısılsın")
                    : g != Grip.NONE ? tr("Sürükle: kaydı buradan kırp (ses silinmez, geri çekebilirsin)")
                    : null);
        }

        private JMenuItem item(String text, Runnable action) {
            JMenuItem i = new JMenuItem(text);
            i.addActionListener(a -> action.run());
            return i;
        }

        /** "Efektler": every entry opens the clip's effects window; the ones in use are ticked. */
        private javax.swing.JMenu effectsMenu(Track t, Clip c) {
            javax.swing.JMenu m = new javax.swing.JMenu(tr("Efektler"));
            m.add(item(tr("Fade in / fade out...") + (c.fadeIn > 0 || c.fadeOut > 0 ? "  ✓" : ""), () -> studio.openClipEffects(t, c, null)));
            m.add(item(tr("Kaydın sesi...") + (c.gainDb != 0 ? "  ✓" : ""), () -> studio.openClipEffects(t, c, null)));
            m.add(item(tr("Sesi eşitle"), () -> studio.normalize(t, c)));
            m.addSeparator();
            for (String id : guitarstudio.audio.ClipEffects.IDS) {
                boolean on = c.effects.stream().anyMatch(x -> x.id().equals(id));
                JMenuItem i = item(guitarstudio.plugin.builtin.BuiltIns.pedal(id).name() + "..." + (on ? "  ✓" : ""), () -> studio.openClipEffects(t, c, id));
                i.setToolTipText(guitarstudio.plugin.builtin.BuiltIns.pedal(id).description());
                m.add(i);
            }
            if (c.shaped() || !c.effects.isEmpty()) {
                m.addSeparator();
                m.add(item(tr("Tüm efektleri kaldır"), () -> studio.editClip(t, c, c.withEffects(java.util.List.of(), null).withLevels(0, 0, 0))));
            }
            return m;
        }

        private void clipMenu(Track t, Clip c, MouseEvent e) {
            JPopupMenu menu = new JPopupMenu();
            JMenuItem rename = new JMenuItem(tr("Yeniden adlandır"));
            rename.addActionListener(a -> renameClip(t, c));
            JMenuItem split = new JMenuItem(tr("Oynatma çizgisinden böl"));
            split.addActionListener(a -> studio.splitAtPlayhead());
            JMenuItem del = new JMenuItem(tr("Sil"));
            del.addActionListener(a -> studio.deleteSelectedClip());
            menu.add(effectsMenu(t, c));
            menu.addSeparator();
            menu.add(rename);
            menu.add(split);
            menu.add(item(tr("Çoğalt (arkasına ekle)"), () -> studio.duplicate(t, c)));
            if (c.wet != null) {
                // the take plays as it was recorded (with its tone); this lets the current tone play it instead
                JMenuItem retone = new JMenuItem(tr("Kayıttaki efekti kaldır (kanalın tonuyla çal)"));
                retone.addActionListener(a -> studio.removeRecordedTone(t, c));
                menu.add(retone);
            }
            menu.addSeparator();
            menu.add(item(tr("Düzenlemeyi geri al") + "  (" + Shortcuts.text(Shortcuts.get("undo")) + ")", studio::undo));
            menu.add(del);
            menu.show(this, e.getX(), e.getY());
        }

        private void renameClip(Track t, Clip c) {
            String name = javax.swing.JOptionPane.showInputDialog(this, tr("Kaydın adı:"), c.name);
            if (name == null || name.isBlank()) return;
            studio.editClip(t, c, c.rename(name.trim()));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            Rectangle clip = g.getClipBounds();
            g.setColor(Theme.SURFACE_LOWEST);
            g.fillRect(clip.x, clip.y, clip.width, clip.height);

            Track[] ts = project.tracks();
            for (int r = 0; r < ts.length; r++) {
                if (ts[r] == project.selected) {
                    g.setColor(new Color(255, 255, 255, 6));
                    g.fillRect(clip.x, r * ROW_H, clip.width, ROW_H);
                }
            }
            paintGrid(g, clip, getHeight(), false);
            g.setColor(Theme.LINE);
            for (int r = 0; r < ts.length; r++) g.drawLine(clip.x, r * ROW_H + ROW_H - 1, clip.x + clip.width, r * ROW_H + ROW_H - 1);

            if (project.regionStart >= 0) {
                int a = toX(project.regionStart), b = toX(project.regionEnd);
                g.setColor(Theme.alpha(Theme.TEAL, 0.10f));
                g.fillRect(a, 0, b - a, getHeight());
            }

            for (int r = 0; r < ts.length; r++) {
                for (Clip c : ts[r].clips()) {
                    Clip now = c == dragClip && dragNow != null ? dragNow : c;
                    paintClip(g, now, r * ROW_H, r, clip, c == studio.selectedClip, c == studio.selectedClip || c == hover);
                }
            }
            paintLiveTakes(g, ts, clip);
            int top = ts.length * ROW_H;
            if (hasVideoRow()) {
                paintVideoRow(g, top, clip, false);
                top += ROW_H;
            }
            if (hasLiveRow()) paintVideoRow(g, top, clip, true);

            int x = toX(studio.engine.position());
            g.setColor(Theme.RED);
            g.fillRect(x - 1, 0, 2, getHeight());
            g.dispose();
        }

        /** The takes being recorded: a red clip that grows, with the waveform of what is played. */
        private void paintLiveTakes(Graphics2D g, Track[] ts, Rectangle visible) {
            if (!studio.engine.isRecording() || studio.engine.isCountingIn()) return;
            guitarstudio.audio.RecordWriter[] ws = studio.engine.recordWriters();
            long recStart = studio.engine.recordStart();
            int latency = studio.engine.recordingLatency();
            double samplesPerPx = project.sampleRate / pxPerSecond;
            for (int r = 0; r < ts.length; r++) {
                if (!ts[r].armed || ts[r].input < 0) continue;
                int a = toX(recStart), b = toX(studio.engine.position());
                int y = r * ROW_H + (ROW_H - CLIP_H) / 2, w = Math.max(2, b - a);
                g.setColor(Theme.alpha(Theme.RED, 0.22f));
                g.fillRoundRect(a, y, w, CLIP_H, 8, 8);
                Graphics2D head = (Graphics2D) g.create(a, y, w, CLIP_H);
                head.setColor(Theme.RED);
                head.fillRoundRect(0, 0, w, CLIP_HEAD, 8, 8);
                head.fillRect(0, CLIP_HEAD - 8, w, 8);
                head.dispose();
                g.setColor(Theme.alpha(Theme.RED, 0.85f));
                g.drawRoundRect(a, y, w - 1, CLIP_H - 1, 8, 8);

                // waveform: the peaks the recorder has written so far
                guitarstudio.audio.RecordWriter wr = null;
                for (guitarstudio.audio.RecordWriter x : ws) if (x.track == ts[r]) wr = x;
                if (wr != null) {
                    int count = wr.livePeakCount();
                    float[] peaks = wr.livePeaks();
                    int bodyTop = y + CLIP_HEAD, bodyH = CLIP_H - CLIP_HEAD;
                    int mid = bodyTop + bodyH / 2, amp = bodyH / 2 - 6;
                    int step = 5, barW = 3;
                    g.setColor(new Color(0xFFB4AB));
                    int from = Math.max(a + 4, visible.x - step), to = Math.min(b - 1, visible.x + visible.width + step);
                    from = a + 4 + Math.max(0, (from - a - 4) / step) * step;
                    for (int px = from; px + barW <= to; px += step) {
                        // the clip will start latency samples into the file (see AudioEngine.finishTakes)
                        long s0 = latency + (long) ((px - a) * samplesPerPx), s1 = latency + (long) ((px - a + step) * samplesPerPx);
                        int b0 = (int) (s0 / AudioData.PEAK_BLOCK), b1 = (int) Math.max(b0 + 1, s1 / AudioData.PEAK_BLOCK);
                        if (b0 >= count) break;
                        float hi = 0;
                        for (int k = b0; k < b1 && k < count; k++) hi = Math.max(hi, peaks[k]);
                        int half = Math.max(1, Math.round(Math.min(1f, hi) * amp));
                        g.fillRoundRect(px, mid - half, barW, half * 2, 2, 2);
                    }
                }
                Graphics2D gt = (Graphics2D) g.create(a, y, w, CLIP_H);
                gt.setColor(Color.WHITE);
                gt.setFont(Theme.LABEL_LG);
                gt.drawString(tr("Kaydediliyor"), 8, 16);
                gt.dispose();
            }
        }

        /** The video (or live stream) row: every recording as a film strip, and the one being recorded. */
        private void paintVideoRow(Graphics2D g, int top, Rectangle visible, boolean onAir) {
            Color color = onAir ? LIVE : VIDEO;
            VideoTake[] takes = onAir ? project.liveTakes() : project.videos();
            g.setColor(Theme.alpha(color, 0.04f));
            g.fillRect(visible.x, top, visible.width, ROW_H);
            g.setColor(Theme.LINE);
            g.drawLine(visible.x, top + ROW_H - 1, visible.x + visible.width, top + ROW_H - 1);
            for (VideoTake v : takes) {
                double seconds = v.length() / (double) project.sampleRate;
                Thumbnails.Strip strip = Thumbnails.of(v.file(), seconds, () -> SwingUtilities.invokeLater(this::repaint));
                paintFilm(g, top, visible, v.start(), v.end(), v.name(), clipLength(v.length()), v == studio.selectedVideo, false, color,
                        (sec) -> strip.at(sec));
            }
            if (onAir ? studio.isRecordingLive() : recordingVideo()) {
                long start = Math.max(onAir ? studio.liveRecordingStart() : studio.liveVideoStart(), 0);
                long end = studio.engine.position();
                paintFilm(g, top, visible, start, Math.max(start + 1, end), onAir ? tr("Canlı yayın kaydediliyor") : tr("Video kaydediliyor"), clipLength(end - start), false, true, color,
                        (sec) -> {
                            long at = start + (long) (sec * project.sampleRate);
                            java.awt.image.BufferedImage best = null;
                            if (!recordingVideo()) return null; // on air without a camera
                            for (int i = 0; i < liveThumbTimes.size() && liveThumbTimes.get(i)[0] <= at + project.sampleRate; i++) best = liveThumbs.get(i);
                            return best;
                        });
            } else if (takes.length == 0) {
                g.setFont(Theme.BODY_SM);
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(tr("Kamera açık: kayda basınca video burada oluşur"), visible.x + 16, top + ROW_H / 2 + 4);
            }
        }

        /** One video as a strip of pictures with sprocket holes, like film. */
        private void paintFilm(Graphics2D g, int top, Rectangle visible, long start, long end, String name, String len,
                               boolean selected, boolean live, Color color, java.util.function.DoubleFunction<java.awt.image.BufferedImage> picture) {
            int x0 = toX(start), x1 = toX(end);
            if (x1 < visible.x || x0 > visible.x + visible.width) return;
            int y = top + (ROW_H - CLIP_H) / 2, w = Math.max(2, x1 - x0);
            Color strong = live ? Theme.RED : color;
            g.setColor(new Color(0x0B0B10));
            g.fillRoundRect(x0, y, w, CLIP_H, 8, 8);
            Graphics2D body = (Graphics2D) g.create(x0, y, w, CLIP_H);
            body.setColor(strong);
            body.fillRoundRect(0, 0, w, CLIP_HEAD + 8, 8, 8);
            body.setColor(new Color(0x0B0B10));
            body.fillRect(0, CLIP_HEAD, w, 8);
            // pictures
            int picTop = CLIP_HEAD + 7, picH = CLIP_H - CLIP_HEAD - 14;
            body.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int picW = picH * 16 / 9;
            int firstPic = Math.max(0, (visible.x - x0) / (picW + 2) - 1);
            for (int px = firstPic * (picW + 2) + 2; px < w && x0 + px < visible.x + visible.width; px += picW + 2) {
                double sec = px / pxPerSecond;
                java.awt.image.BufferedImage img = picture.apply(sec);
                int pw = Math.min(picW, w - px - 2);
                if (pw <= 0) break;
                if (img != null) {
                    int iw = img.getWidth() * picH / img.getHeight();
                    Graphics2D gi = (Graphics2D) body.create(px, picTop, pw, picH);
                    gi.drawImage(img, (picW - iw) / 2, 0, iw, picH, null);
                    gi.dispose();
                } else {
                    body.setColor(new Color(0x1C1C26));
                    body.fillRect(px, picTop, pw, picH);
                }
            }
            // sprocket holes above and below the pictures
            body.setColor(new Color(0x2A2A36));
            for (int hx = 4; hx < w - 4; hx += 9) {
                body.fillRect(hx, CLIP_HEAD + 2, 4, 3);
                body.fillRect(hx, CLIP_H - 5, 4, 3);
            }
            body.setColor(Color.WHITE);
            body.setFont(Theme.font(java.awt.Font.BOLD, 12));
            String label = (live && (System.currentTimeMillis() / 500) % 2 == 0 ? "● " : "") + name;
            body.drawString(label, 8, 15);
            body.setFont(Theme.MONO_SM);
            int lw = body.getFontMetrics().stringWidth(len);
            if (w > lw + body.getFontMetrics().stringWidth(label) + 40) body.drawString(len, w - lw - 8, 16);
            body.dispose();
            g.setColor(selected ? Theme.TEXT : Theme.alpha(strong, 0.7f));
            g.setStroke(new BasicStroke(selected ? 2f : 1f));
            g.drawRoundRect(x0, y, w - 1, CLIP_H - 1, 8, 8);
            g.setStroke(new BasicStroke(1f));
        }

        private void paintClip(Graphics2D g, Clip c, int top, int trackIndex, Rectangle visible, boolean selected, boolean handles) {
            int x0 = toX(c.start), x1 = toX(c.end());
            if (x1 < visible.x || x0 > visible.x + visible.width) return;
            int y = top + (ROW_H - CLIP_H) / 2, w = Math.max(2, x1 - x0);
            Color strong = Theme.trackColor(trackIndex), light = Theme.trackLight(trackIndex);

            // body and header band
            g.setColor(Theme.CONTAINER);
            g.fillRoundRect(x0, y, w, CLIP_H, 8, 8);
            Graphics2D head = (Graphics2D) g.create(x0, y, w, CLIP_H);
            head.setColor(strong);
            head.fillRoundRect(0, 0, w, CLIP_HEAD + 8, 8, 8);
            head.setColor(Theme.CONTAINER);
            head.fillRect(0, CLIP_HEAD, w, 8);
            head.dispose();

            // waveform as short rounded bars, like the design
            float[] peaks = (c.processed != null ? c.processed : c.data).peaks();
            boolean shaped = c.shaped();
            double samplesPerPx = project.sampleRate / pxPerSecond;
            int bodyTop = y + CLIP_HEAD, bodyH = CLIP_H - CLIP_HEAD;
            int mid = bodyTop + bodyH / 2, amp = bodyH / 2 - 8;
            int step = 5, barW = 3;
            g.setColor(light);
            int from = Math.max(x0 + 6, visible.x - step), to = Math.min(x1 - 6, visible.x + visible.width + step);
            from = x0 + 6 + ((from - x0 - 6) / step) * step;
            for (int px = from; px + barW <= to; px += step) {
                long s0 = c.offset + (long) ((px - x0) * samplesPerPx);
                long s1 = c.offset + (long) ((px - x0 + step) * samplesPerPx);
                int b0 = (int) (s0 / AudioData.PEAK_BLOCK), b1 = (int) Math.max(b0 + 1, s1 / AudioData.PEAK_BLOCK);
                float lo = 0, hi = 0;
                for (int b = b0; b < b1 && b * 2 + 1 < peaks.length; b++) {
                    lo = Math.min(lo, peaks[b * 2]);
                    hi = Math.max(hi, peaks[b * 2 + 1]);
                }
                float loud = Math.max(hi, -lo);
                if (shaped) loud *= c.gainAt((int) Math.min(c.length - 1, Math.max(0, (s0 + s1) / 2 - c.offset)));
                float a = Math.min(1f, loud);
                int half = Math.max(1, Math.round(a * amp));
                g.fillRoundRect(px, mid - half, barW, half * 2, 2, 2);
            }

            paintFade(g, c, x0, toX(c.start + c.fadeIn), bodyTop, bodyH, true, light);
            paintFade(g, c, x1, toX(c.end() - c.fadeOut), bodyTop, bodyH, false, light);

            g.setColor(selected ? Theme.TEXT : Theme.alpha(strong, 0.6f));
            g.setStroke(new BasicStroke(selected ? 2f : 1f));
            g.drawRoundRect(x0, y, w - 1, CLIP_H - 1, 8, 8);
            g.setStroke(new BasicStroke(1f));
            if (handles && hasHandles(c)) {
                for (int hx : new int[]{fadeInX(c), fadeOutX(c)}) {
                    g.setColor(Theme.SURFACE_LOWEST);
                    g.fillOval(hx - 6, bodyTop + 2, 12, 12);
                    g.setColor(Theme.TEXT);
                    g.fillOval(hx - 4, bodyTop + 4, 8, 8);
                }
            }

            // name and length in the header band
            Graphics2D gt = (Graphics2D) g.create(x0, y, w, CLIP_HEAD);
            gt.setColor(Theme.trackColor(trackIndex) == Theme.TEAL ? Theme.ON_TEAL : Theme.ON_AMBER);
            gt.setFont(Theme.font(java.awt.Font.BOLD, 12));
            FontMetrics fm = gt.getFontMetrics();
            String len = (c.effects.isEmpty() ? "" : "FX  ") + clipLength(c.length);
            gt.setFont(Theme.MONO_SM);
            int lenW = gt.getFontMetrics().stringWidth(len);
            boolean roomForLength = w > fm.stringWidth(c.name) + lenW + 30;
            if (roomForLength) gt.drawString(len, w - lenW - 8, 16);
            gt.setFont(Theme.font(java.awt.Font.BOLD, 12));
            gt.drawString(c.name, 8, 15);
            gt.dispose();
        }

        /** The fade's curve, with the part of the clip it takes away darkened. edge = the silent end, inner = full volume. */
        private void paintFade(Graphics2D g, Clip c, int edge, int inner, int top, int h, boolean in, Color color) {
            if ((in ? c.fadeIn : c.fadeOut) == 0 || edge == inner) return;
            java.awt.geom.Path2D line = new java.awt.geom.Path2D.Float();
            line.moveTo(edge, top + h);
            for (int k = 1; k <= 24; k++) {
                float x = k / 24f;
                line.lineTo(edge + (inner - edge) * x, top + h - h * x * x * (3 - 2 * x));
            }
            java.awt.geom.Path2D shade = new java.awt.geom.Path2D.Float(line);
            shade.lineTo(edge, top);
            shade.closePath();
            g.setColor(new Color(0, 0, 0, 120));
            g.fill(shade);
            g.setColor(color);
            g.setStroke(new BasicStroke(1.5f));
            g.draw(line);
            g.setStroke(new BasicStroke(1f));
        }

    }

    /** "00:08.4" */
    private String clipLength(long samples) {
        double s = Math.max(0, samples) / (double) project.sampleRate;
        int m = (int) (s / 60);
        return String.format(java.util.Locale.ROOT, "%02d:%04.1f", m, s - m * 60);
    }

    static final Color VIDEO = new Color(0x8B7CF6);
    static final Color LIVE = new Color(0xE0527A);

    /** Header of the video or live stream row: its state and how many recordings there are. */
    private final class VideoHeader extends JPanel {
        private final boolean onAir;

        VideoHeader(boolean onAir) {
            super(null);
            this.onAir = onAir;
            Dimension d = new Dimension(HEADER_W, ROW_H);
            setPreferredSize(d);
            setMaximumSize(d);
            setMinimumSize(d);
            setOpaque(true);
            setToolTipText(onAir ? tr("Canlı yayın kayıtları. Çift tıkla izle, Del ile ya da sağ tıkla sil.")
                    : tr("Kamera kayıtları. Videoya tıkla, Del ile ya da sağ tıkla sil."));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            g.setColor(Theme.SURFACE_LOW);
            g.fillRect(0, 0, getWidth(), getHeight());
            Color color = onAir ? LIVE : VIDEO;
            VideoTake[] takes = onAir ? project.liveTakes() : project.videos();
            g.setColor(color);
            g.fillRect(0, 0, 2, getHeight() - 1);
            new Glyph(onAir ? Glyph.LIVE : Glyph.CAMERA, 18, color).paintIcon(this, g, 10, 9);
            g.setFont(Theme.TITLE_SM);
            g.setColor(Theme.TEXT);
            g.drawString(onAir ? tr("Canlı yayın") : tr("Video"), 34, 24);
            int n = takes.length;
            boolean cam = studio.camera() != null;
            g.setFont(Theme.BODY_SM);
            g.setColor(Theme.TEXT_MUTED);
            String state = onAir ? (studio.live() != null ? tr("Yayında") : tr("Yayın kapalı")) : cam ? tr("Kamera açık") : tr("Kamera kapalı");
            g.drawString(state + " · " + (onAir ? tr("{0} kayıt", n) : n == 0 ? tr("video yok") : tr("{0} video", n)), 12, 46);
            if ((onAir ? studio.isRecordingLive() : recordingVideo()) && (System.currentTimeMillis() / 500) % 2 == 0) {
                g.setColor(Theme.RED);
                g.fillOval(12, ROW_H - 30, 10, 10);
                g.setFont(Theme.monoBold(12));
                g.drawString(tr("KAYIT"), 28, ROW_H - 21);
            } else if (java.util.Arrays.asList(takes).contains(studio.selectedVideo)) {
                g.setFont(Theme.LABEL_SM);
                g.setColor(Theme.TEXT_MUTED);
                g.drawString(tr("{0} seçili · Del: sil", studio.selectedVideo.name()), 12, ROW_H - 21);
            }
            g.setColor(Theme.LINE);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            g.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            g.dispose();
        }
    }

    // =====================================================================

    /** The header of one track: colour dot, name, source, level, record-arm (K), solo (S), mute (M). */
    static final class TrackHeader extends JPanel {
        private final Studio studio;
        private final Track track;
        private final FlatButton arm = small(tr("K"), tr("kayda hazırla"));
        private final FlatButton solo = small(tr("S"), tr("solo (yalnız bu kanal)"));
        private final FlatButton mute = small(tr("M"), tr("sustur"));

        TrackHeader(Studio studio, Track track, int index) {
            super(null);
            this.studio = studio;
            this.track = track;
            Dimension d = new Dimension(HEADER_W, ROW_H);
            setPreferredSize(d);
            setMaximumSize(d);
            setMinimumSize(d);
            setOpaque(true);

            Ui.Dot dot = new Ui.Dot(Theme.trackColor(index), 8);
            dot.setBounds(12, 16, 8, 8);
            add(dot);
            JLabel name = Ui.text(track.name, Theme.TITLE_SM, Theme.TEXT);
            name.setBounds(26, 10, HEADER_W - 26 - 28, 20);
            JLabel source = Ui.text(Ui.trackSource(studio, track), Theme.BODY_SM, Theme.TEXT_MUTED);
            source.setToolTipText(studio.inputLabel(track.input));
            source.setBounds(12, 32, HEADER_W - 12 - 28, 18);
            add(name);
            add(source);

            Meter meter = new Meter(() -> track.armed && track.input >= 0 ? track.meterInput : Math.max(track.meterL, track.meterR), true, 6, 40)
                    .color(track.input >= 0 ? Theme.GREEN : Theme.trackLight(index));
            meter.setBounds(HEADER_W - 12 - 6, 12, 6, 40);
            add(meter);

            arm.setToolTipText(tr("{0}: kayda hazırla (K)", track.name));
            arm.setBounds(12, ROW_H - 12 - 24, 28, 24);
            arm.addActionListener(e -> { track.armed = !track.armed; refreshButtons(); studio.project.changed(); });
            solo.setToolTipText(tr("{0}: solo", track.name));
            solo.setBounds(44, ROW_H - 12 - 24, 28, 24);
            solo.addActionListener(e -> { track.solo = !track.solo; refreshButtons(); studio.project.changed(); });
            mute.setToolTipText(tr("{0}: sustur", track.name));
            mute.setBounds(76, ROW_H - 12 - 24, 28, 24);
            mute.addActionListener(e -> { track.muted = !track.muted; refreshButtons(); studio.project.changed(); });
            add(arm);
            add(solo);
            add(mute);
            refreshButtons();

            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (studio.project.selected != track) {
                        studio.project.selected = track;
                        studio.project.changed();
                    }
                    if (SwingUtilities.isRightMouseButton(e)) menu(e);
                    else if (e.getClickCount() == 2) studio.renameTrack(track);
                }
            };
            addMouseListener(m);
            name.addMouseListener(m);
            source.addMouseListener(m);
        }

        private static FlatButton small(String text, String tip) {
            FlatButton b = new FlatButton(text, Theme.CONTAINER_HIGH, Theme.TEXT_MUTED).radius(2).height(24);
            b.setFont(Theme.monoBold(12));
            b.setBorder(BorderFactory.createEmptyBorder());
            b.setToolTipText(tip);
            return b;
        }

        private void refreshButtons() {
            style(arm, track.armed, Theme.RED, Color.WHITE);
            style(solo, track.solo, Theme.TEAL, Theme.ON_TEAL);
            style(mute, track.muted, Theme.AMBER, Theme.ON_AMBER);
        }

        private static void style(FlatButton b, boolean on, Color fill, Color text) {
            b.setColors(on ? fill : Theme.CONTAINER_HIGH, on ? text : Theme.TEXT_MUTED);
            b.outline(on ? null : Theme.LINE);
        }

        private void menu(MouseEvent e) {
            JPopupMenu menu = new JPopupMenu();
            JMenuItem rename = new JMenuItem(tr("Yeniden adlandır"));
            rename.addActionListener(a -> studio.renameTrack(track));
            menu.add(rename);
            javax.swing.JMenu input = new javax.swing.JMenu(tr("Giriş"));
            String[] choices = studio.inputChoices();
            for (int i = 0; i < choices.length; i++) {
                int ch = i - 1;
                JMenuItem it = new javax.swing.JCheckBoxMenuItem(choices[i], track.input == ch);
                it.addActionListener(a -> { track.input = ch; studio.project.changed(); });
                input.add(it);
            }
            menu.add(input);
            menu.addSeparator();
            JMenuItem del = new JMenuItem(tr("Kanalı sil"));
            del.addActionListener(a -> studio.removeTrack(track));
            menu.add(del);
            menu.show(this, e.getX(), e.getY());
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Theme.smooth(g0);
            boolean selected = track == studio.project.selected;
            g.setColor(selected ? Theme.CONTAINER : Theme.SURFACE_LOW);
            g.fillRect(0, 0, getWidth(), getHeight());
            if (selected) {
                g.setColor(Theme.AMBER);
                g.fillRect(0, 0, 2, getHeight() - 1);
            }
            g.setColor(Theme.LINE);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            g.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            // level of the track's fader, right-aligned next to the buttons
            String db = Theme.db(track.volume.get()) + " dB";
            g.setFont(Theme.MONO_SM);
            g.setColor(Theme.TEXT_MUTED);
            g.drawString(db, getWidth() - 12 - g.getFontMetrics().stringWidth(db), ROW_H - 12 - 7);
            g.dispose();
        }
    }
}

package guitarstudio.video;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small pictures of a recorded video for its row on the timeline (a film strip).
 *
 * The pictures are made once per file in the background, one every {@link Strip#step}
 * seconds, with a VideoPlayer. The timeline paints whatever is ready and asks to be
 * repainted as more pictures arrive.
 */
public final class Thumbnails {

    /** Height of one picture in pixels (the width follows the video's shape). */
    public static final int HEIGHT = 52;

    private static final Map<File, Strip> CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "video-thumbnails");
        t.setDaemon(true);
        return t;
    });

    private Thumbnails() {}

    /** The pictures of one file. frames[i] shows the moment i * step seconds. */
    public static final class Strip {
        public final double step;
        private final BufferedImage[] frames;
        private volatile int count;
        private volatile boolean cancelled;

        Strip(double seconds) {
            step = Math.max(1.0, seconds / 400.0); // at most ~400 pictures per video
            frames = new BufferedImage[(int) Math.ceil(seconds / step) + 1];
        }

        /** The picture closest to this time that is ready, or null when none is ready yet. */
        public BufferedImage at(double seconds) {
            int n = count;
            if (n == 0) return null;
            int i = (int) Math.round(seconds / step);
            return frames[Math.max(0, Math.min(n - 1, i))];
        }
    }

    /** The strip of a file (started in the background the first time it is asked for). */
    public static Strip of(File file, double seconds, Runnable onProgress) {
        return CACHE.computeIfAbsent(file, f -> {
            Strip s = new Strip(seconds);
            WORKER.execute(() -> make(f, s, onProgress));
            return s;
        });
    }

    /** Stops making pictures of the file and lets go of it (before it is deleted). */
    public static void forget(File file) {
        Strip s = CACHE.remove(file);
        if (s != null) s.cancelled = true;
    }

    private static void make(File file, Strip s, Runnable onProgress) {
        if (s.cancelled) return;
        VideoPlayer player = new VideoPlayer(file);
        try {
            for (int i = 0; i < s.frames.length && !s.cancelled; i++) {
                long time = Math.round(i * s.step * 10_000_000L);
                player.show(time);
                long waitUntil = System.currentTimeMillis() + 3000;
                while (!player.isShowing(time) && System.currentTimeMillis() < waitUntil && !s.cancelled) Thread.sleep(2);
                if (player.error() != null) return;
                BufferedImage f = player.frame();
                if (f == null) continue;
                s.frames[i] = scaled(f);
                s.count = i + 1;
                if (i % 4 == 0 || i == s.frames.length - 1) onProgress.run();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            player.close();
        }
    }

    /** A copy at HEIGHT pixels high. */
    public static BufferedImage scaled(BufferedImage f) {
        int h = HEIGHT, w = Math.max(1, Math.round(f.getWidth() * (float) h / f.getHeight()));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(f, 0, 0, w, h, null);
        g.dispose();
        return out;
    }
}

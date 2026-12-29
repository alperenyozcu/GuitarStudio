package guitarstudio.video;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import guitarstudio.live.LiveAudio;
import guitarstudio.live.LivePicture;
import guitarstudio.live.LiveTap;

/**
 * Records what goes on air (camera picture + master sound) into an MP4 while a take is being
 * recorded. It reads the sound and draws the picture on its own, so a slow internet
 * connection cannot leave gaps in the recording.
 */
public final class LiveRecorder {

    /** start: timeline position of the first sample; length in samples of the sound card's rate. */
    public record Result(File file, long start, long length) {}

    private static final int CHUNK = 1024, FPS = 30;

    private final File file;
    private final int width, height;
    private final LiveTap tap;
    private final LiveAudio audio;
    private final LivePicture picture;
    private final long first;
    private final double rate;
    private final Thread thread;
    private volatile long end = Long.MAX_VALUE; // tap index where the recording ends
    private volatile long offset;
    private volatile IOException error;
    private long samples;

    // the encoder needs a moment to open: until it has caught up, a second thread takes the
    // pictures at the right time (EMPTY = none kept, the one before stays on screen)
    private static final int[] EMPTY = {};
    private static final int MAX_WAITING = 60; // about 220 MB at 1280x720, for a second or two
    private final BlockingQueue<int[]> waiting = new LinkedBlockingQueue<>();
    private volatile boolean caughtUp;

    public LiveRecorder(File file, int width, int height, LiveTap tap, int audioDelayMs, Supplier<Camera> camera) {
        this.file = file;
        this.width = width;
        this.height = height;
        this.tap = tap;
        audio = new LiveAudio(tap, audioDelayMs, true);
        first = audio.position();
        rate = tap.rate();
        picture = new LivePicture(width, height, camera);
        Thread early = new Thread(() -> takeEarly(new LivePicture(width, height, camera)), "live-record-early");
        early.setDaemon(true);
        early.start();
        thread = new Thread(this::run, "live-record");
        thread.setDaemon(true);
        thread.start();
    }

    /** Timeline position of the first sample (known once the transport runs). */
    public long timelineStart() { return first + tap.timelineOffset(); }

    /** The recording ends at this moment. Call it while the transport still runs. */
    public void markEnd() {
        if (end != Long.MAX_VALUE) return;
        offset = tap.timelineOffset();
        end = tap.written();
    }

    /** Waits for the MP4 to be complete. Null when there is nothing to keep. */
    public Result finish() throws IOException {
        markEnd();
        try {
            thread.join(20_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (error != null) throw error;
        if (thread.isAlive() || samples < LiveAudio.RATE / 5) return null;
        return new Result(file, first + offset, Math.round(samples * rate / LiveAudio.RATE));
    }

    private void takeEarly(LivePicture p) {
        long start = System.nanoTime();
        try {
            for (long k = 0; !caughtUp; k++) {
                long wait = start + k * 1_000_000_000L / FPS - System.nanoTime();
                if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                waiting.add(waiting.size() < MAX_WAITING ? p.render().clone() : EMPTY);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The next picture: one that was taken early, or the picture of this moment. */
    private int[] nextPicture() throws InterruptedException {
        if (!caughtUp) {
            int[] p = waiting.poll(200, TimeUnit.MILLISECONDS);
            if (waiting.isEmpty()) caughtUp = true;
            if (p != null) return p;
        }
        // late (busy PC): a picture of now would belong to a later moment, so leave it out
        return audio.backlog() > 0.1 && tap.written() < end ? EMPTY : picture.render();
    }

    private void run() {
        VideoWriter writer = null;
        try {
            writer = new VideoWriter(file, width, height, FPS, LiveAudio.RATE, 2);
            float[] chunk = new float[CHUNK * 2];
            short[] pcm = new short[CHUNK * 2];
            long frame = 0;
            while (audio.position() + audio.inputFor(CHUNK) <= end) {
                audio.read(chunk, CHUNK);
                for (int i = 0; i < pcm.length; i++) pcm[i] = (short) Math.round(chunk[i] * 32767f);
                writer.writeAudio(pcm, CHUNK, samples * 10_000_000L / LiveAudio.RATE);
                samples += CHUNK;
                while (frame * LiveAudio.RATE / FPS < samples) {
                    int[] p = nextPicture();
                    if (p != EMPTY) writer.writeFrame(p, frame * 10_000_000L / FPS, 10_000_000L / FPS);
                    frame++;
                }
            }
        } catch (IOException e) {
            error = e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            caughtUp = true;
            waiting.clear();
            if (writer != null) try {
                writer.finish();
            } catch (IOException e) {
                if (error == null) error = e;
            }
        }
    }
}

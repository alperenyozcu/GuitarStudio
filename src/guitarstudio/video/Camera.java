package guitarstudio.video;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * A webcam, read through Windows Media Foundation (no extra library).
 *
 * One thread ("camera") does everything: opens the device, reads frames as 32-bit RGB,
 * keeps the newest frame for the preview and, while recording, hands every frame to a
 * {@link VideoWriter} that encodes H.264 into an MP4 file (video only: the sound is
 * recorded by the audio engine and joined on export).
 *
 * Frame times come from System.nanoTime() when the frame arrives, counted from the moment
 * recording was requested, so the video can be lined up with the audio take afterwards.
 */
public final class Camera {

    /**
     * What a finished recording produced. The file's first frame was taken startOffsetNanos
     * after startRecording() was called; durationNanos runs from that first frame.
     */
    public record Result(File file, long startOffsetNanos, long durationNanos, int frames) {}

    private final int index;
    private final String name;
    private final Thread thread;
    private volatile boolean stop;
    private volatile String error;
    private final CompletableFuture<Void> opened = new CompletableFuture<>();

    private int width, height, fps;
    private boolean bottomUp;

    // preview: two images, the capture thread fills one while the UI may paint the other
    private BufferedImage front, back;

    // recording requests, handled by the camera thread at the next frame
    private volatile File startRequest;
    private volatile long startNanos;
    private volatile CompletableFuture<Result> stopRequest;
    private VideoWriter writer;
    private File writerFile;
    private int writtenFrames;
    private long firstFrameNanos, lastFrameTime;

    private Camera(int index, String name) {
        this.index = index;
        this.name = name;
        thread = new Thread(this::run, "camera");
        thread.setDaemon(true);
    }

    /** Names of the cameras Windows knows, in Windows' order. Empty when there are none. */
    public static List<String> deviceNames() {
        List<String> names = new ArrayList<>();
        Pointer[] devices = null;
        try {
            startup();
            devices = enumerate();
            for (Pointer d : devices) {
                String n = getString(d, DEVSOURCE_FRIENDLY_NAME);
                names.add(n == null ? tr("Kamera {0}", names.size() + 1) : n);
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            // no Media Foundation (Windows N edition) or no camera: just an empty list
        } finally {
            if (devices != null) for (Pointer d : devices) release(d);
        }
        return names;
    }

    /** Opens camera number index (see deviceNames). Waits until the first frame format is known. */
    public static Camera open(int index, String name) throws IOException {
        Camera c = new Camera(index, name);
        c.thread.start();
        try {
            c.opened.get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            c.close();
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IOException(cause instanceof IOException ? cause.getMessage() : tr("Kamera açılamadı: {0}", cause), cause);
        }
        return c;
    }

    public String name() { return name; }
    public int width() { return width; }
    public int height() { return height; }
    public int fps() { return fps; }
    public boolean isRecording() { return writer != null || startRequest != null; }
    /** Set when the camera stopped by itself (unplugged, used by another program...). */
    public String error() { return error; }

    /** Newest frame, or null before the first one. Do not keep it: it is reused. */
    public BufferedImage frame() { return front; }

    /** Starts writing frames to file (an .mp4). Frame times count from now. */
    public void startRecording(File file) {
        startNanos = System.nanoTime();
        startRequest = file;
    }

    /** Stops writing and finishes the MP4. Returns null when nothing was recorded. */
    public Result stopRecording() {
        if (startRequest == null && writer == null) return null;
        if (!thread.isAlive()) return null; // the camera stopped by itself; run() already finished the file
        CompletableFuture<Result> done = new CompletableFuture<>();
        stopRequest = done;
        try {
            return done.get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    public void close() {
        stop = true;
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------
    // camera thread
    // ---------------------------------------------------------------

    private void run() {
        Pointer[] devices = null;
        Pointer source = null, reader = null;
        try {
            startup();
            devices = enumerate();
            if (index >= devices.length) throw new IOException(tr("Kamera bulunamadı"));
            PointerByReference ref = new PointerByReference();
            check(call(devices[index], ACTIVATE_OBJECT, IID_IMFMediaSource, ref), tr("Kamera açılamadı (başka bir program kullanıyor olabilir)"));
            source = ref.getValue();
            Pointer attrs = newAttributes();
            setInt(attrs, SOURCE_READER_ENABLE_ADVANCED_VIDEO_PROCESSING, 1); // lets Windows convert to RGB
            try {
                check(Mfreadwrite.INSTANCE.MFCreateSourceReaderFromMediaSource(source, attrs, ref), tr("Kamera okunamadı"));
            } finally {
                release(attrs);
            }
            reader = ref.getValue();
            chooseFormat(reader);
            opened.complete(null);
            loop(reader);
        } catch (Throwable e) {
            error = e.getMessage();
            opened.completeExceptionally(e);
        } finally {
            finishRecording();
            CompletableFuture<Result> s = stopRequest;
            if (s != null) s.complete(null);
            release(reader);
            if (devices != null && index < devices.length) call(devices[index], ACTIVATE_SHUTDOWN);
            release(source);
            if (devices != null) for (Pointer d : devices) release(d);
        }
    }

    /**
     * Picks the best native format up to 1280x720 (bigger costs a lot of CPU for a small
     * preview), preferring 30 frames per second, then asks for RGB32 output.
     */
    private void chooseFormat(Pointer reader) throws IOException {
        PointerByReference ref = new PointerByReference();
        Pointer best = null;
        long bestScore = -1;
        for (int i = 0; ; i++) {
            int hr = call(reader, READER_GET_NATIVE_TYPE, FIRST_VIDEO_STREAM, i, ref);
            if (hr < 0) break;
            Pointer t = ref.getValue();
            int[] size = getPair(t, MT_FRAME_SIZE), rate = getPair(t, MT_FRAME_RATE);
            long score = -1;
            if (size != null && size[0] <= 1280 && size[1] <= 720) {
                double f = rate == null || rate[1] == 0 ? 15 : (double) rate[0] / rate[1];
                score = (long) size[0] * size[1] * Math.min(30, Math.round(f));
            }
            if (score > bestScore) {
                release(best);
                best = t;
                bestScore = score;
            } else {
                release(t);
            }
        }
        if (best != null) {
            call(reader, READER_SET_CURRENT_TYPE, FIRST_VIDEO_STREAM, Pointer.NULL, best);
            release(best);
        }
        Pointer rgb = newMediaType();
        try {
            setGuid(rgb, MT_MAJOR_TYPE, MEDIA_TYPE_VIDEO);
            setGuid(rgb, MT_SUBTYPE, VIDEO_FORMAT_RGB32);
            check(call(reader, READER_SET_CURRENT_TYPE, FIRST_VIDEO_STREAM, Pointer.NULL, rgb), tr("Kamera görüntüsü RGB'ye çevrilemiyor"));
        } finally {
            release(rgb);
        }
        check(call(reader, READER_GET_CURRENT_TYPE, FIRST_VIDEO_STREAM, ref), "GetCurrentMediaType");
        Pointer cur = ref.getValue();
        try {
            int[] size = getPair(cur, MT_FRAME_SIZE), rate = getPair(cur, MT_FRAME_RATE);
            if (size == null) throw new IOException(tr("Kamera görüntü boyutunu bildirmedi"));
            width = size[0];
            height = size[1];
            fps = rate == null || rate[1] == 0 ? 30 : Math.max(1, Math.round((float) rate[0] / rate[1]));
            bottomUp = getInt(cur, MT_DEFAULT_STRIDE, width * 4) < 0;
        } finally {
            release(cur);
        }
        front = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        back = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    }

    private void loop(Pointer reader) throws IOException {
        IntByReference stream = new IntByReference(), flags = new IntByReference(), len = new IntByReference();
        LongByReference time = new LongByReference();
        PointerByReference sampleRef = new PointerByReference(), bufferRef = new PointerByReference(), data = new PointerByReference();
        int[] row = new int[width];
        while (!stop) {
            check(call(reader, READER_READ_SAMPLE, FIRST_VIDEO_STREAM, 0, stream, flags, time, sampleRef), tr("Kamera okunamadı"));
            long arrived = System.nanoTime();
            if ((flags.getValue() & (READ_ERROR | READ_END_OF_STREAM)) != 0) throw new IOException(tr("Kamera bağlantısı kesildi"));
            handleRequests();
            Pointer sample = sampleRef.getValue();
            if (sample == null) continue;
            try {
                check(call(sample, SAMPLE_TO_CONTIGUOUS_BUFFER, bufferRef), "ConvertToContiguousBuffer");
                Pointer buffer = bufferRef.getValue();
                try {
                    check(call(buffer, BUFFER_LOCK, data, Pointer.NULL, len), "Lock");
                    try {
                        // RGB32 in memory is B,G,R,X: read as little-endian ints it is exactly 0xXXRRGGBB
                        int[] px = ((DataBufferInt) back.getRaster().getDataBuffer()).getData();
                        if (len.getValue() >= width * height * 4) {
                            Pointer p = data.getValue();
                            if (!bottomUp) {
                                p.read(0, px, 0, width * height);
                            } else {
                                for (int y = 0; y < height; y++) {
                                    p.read((long) (height - 1 - y) * width * 4, row, 0, width);
                                    System.arraycopy(row, 0, px, y * width, width);
                                }
                            }
                        }
                    } finally {
                        call(buffer, BUFFER_UNLOCK);
                    }
                } finally {
                    release(buffer);
                }
            } finally {
                release(sample);
            }
            BufferedImage done = back;
            back = front;
            front = done;
            if (writer != null) {
                // MP4 files start at time 0, so times count from the first frame (in 100 ns units)
                if (writtenFrames == 0) firstFrameNanos = arrived;
                long t = (arrived - firstFrameNanos) / 100;
                if (t <= lastFrameTime && writtenFrames > 0) t = lastFrameTime + 1;
                writer.writeFrame(((DataBufferInt) done.getRaster().getDataBuffer()).getData(), t, 10_000_000L / fps);
                lastFrameTime = t;
                writtenFrames++;
            }
        }
    }

    private void handleRequests() {
        File start = startRequest;
        if (start != null && writer == null) {
            try {
                writer = new VideoWriter(start, width, height, fps, 0, 0);
                writerFile = start;
                writtenFrames = 0;
                lastFrameTime = 0;
            } catch (IOException e) {
                error = tr("Video dosyası açılamadı: {0}", e.getMessage());
            }
        }
        CompletableFuture<Result> s = stopRequest;
        if (s != null) {
            stopRequest = null;
            startRequest = null;
            s.complete(finishRecording());
        }
    }

    private Result finishRecording() {
        if (writer == null) return null;
        Result r = null;
        try {
            writer.finish();
            if (writtenFrames > 0) {
                r = new Result(writerFile, firstFrameNanos - startNanos, lastFrameTime * 100 + 1_000_000_000L / fps, writtenFrames);
            }
        } catch (IOException e) {
            error = tr("Video dosyası kapatılamadı: {0}", e.getMessage());
        }
        writer = null;
        return r;
    }

    private static Pointer[] enumerate() throws IOException {
        Pointer attrs = newAttributes();
        try {
            setGuid(attrs, DEVSOURCE_SOURCE_TYPE, DEVSOURCE_SOURCE_TYPE_VIDCAP);
            PointerByReference list = new PointerByReference();
            IntByReference count = new IntByReference();
            check(Mf.INSTANCE.MFEnumDeviceSources(attrs, list, count), tr("Kameralar listelenemedi"));
            if (count.getValue() == 0 || list.getValue() == null) return new Pointer[0];
            Pointer[] out = list.getValue().getPointerArray(0, count.getValue());
            com.sun.jna.platform.win32.Ole32.INSTANCE.CoTaskMemFree(list.getValue());
            return out;
        } finally {
            release(attrs);
        }
    }
}

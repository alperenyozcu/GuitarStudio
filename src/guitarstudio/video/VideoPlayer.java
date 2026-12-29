package guitarstudio.video;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.io.IOException;

import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Shows a recorded MP4 in step with the timeline (Windows Media Foundation, no extra library).
 *
 * It is not a player with its own clock: the audio engine is the clock. The UI calls
 * {@link #show} with the time the listener is hearing right now, and a background thread
 * ("video-player") decodes up to the frame for that time. Going backwards, or jumping more
 * than a second ahead, seeks first. So pressing play, stopping, or dragging the playhead
 * always shows the picture that belongs to the sound.
 */
public final class VideoPlayer {

    /** Jumps further ahead than this seek instead of decoding every frame in between. */
    private static final long SEEK_AHEAD = 10_000_000L; // 1 s in 100 ns units

    private final File file;
    private final Thread thread;
    private volatile boolean stop;
    private volatile long target = -1;  // wanted time in 100 ns units, -1 = nothing asked yet
    private volatile String error;

    private int width, height;
    private boolean bottomUp;
    private BufferedImage front, back;  // the thread fills back, then swaps; the UI paints front
    private volatile boolean hasFrame;
    private volatile long shownFor = -1; // the show() time the front frame was decoded for

    public VideoPlayer(File file) {
        this.file = file;
        thread = new Thread(this::run, "video-player");
        thread.setDaemon(true);
        thread.start();
    }

    public File file() { return file; }

    /** Why the video cannot be shown, or null. */
    public String error() { return error; }

    /** Asks for the frame at time (100 ns units from the video's start). Returns at once. */
    public void show(long time) {
        target = Math.max(0, time);
        synchronized (this) { notifyAll(); }
    }

    /** The frame for the last show() time (or the closest one decoded so far), or null. Do not keep it. */
    public BufferedImage frame() { return hasFrame ? front : null; }

    /** True once the frame for show(time) is decoded (or the file ended / failed). */
    public boolean isShowing(long time) { return shownFor == Math.max(0, time) || error != null; }

    public void close() {
        stop = true;
        synchronized (this) { notifyAll(); }
    }

    // ---------------------------------------------------------------
    // decoding thread
    // ---------------------------------------------------------------

    private void run() {
        Pointer reader = null;
        try {
            startup();
            reader = openReader();
            loop(reader);
        } catch (Throwable e) {
            error = e.getMessage();
        } finally {
            release(reader);
        }
    }

    private Pointer openReader() throws IOException {
        PointerByReference ref = new PointerByReference();
        Pointer attrs = newAttributes();
        try {
            setInt(attrs, SOURCE_READER_ENABLE_ADVANCED_VIDEO_PROCESSING, 1); // lets Windows convert to RGB
            check(Mfreadwrite.INSTANCE.MFCreateSourceReaderFromURL(new WString(file.getAbsolutePath()), attrs, ref),
                    tr("Video açılamadı: {0}", file.getName()));
        } finally {
            release(attrs);
        }
        Pointer reader = ref.getValue();
        call(reader, READER_SET_STREAM_SELECTION, ALL_STREAMS, 0);
        check(call(reader, READER_SET_STREAM_SELECTION, FIRST_VIDEO_STREAM, 1), tr("Videoda görüntü yok"));
        Pointer rgb = newMediaType();
        try {
            setGuid(rgb, MT_MAJOR_TYPE, MEDIA_TYPE_VIDEO);
            setGuid(rgb, MT_SUBTYPE, VIDEO_FORMAT_RGB32);
            check(call(reader, READER_SET_CURRENT_TYPE, FIRST_VIDEO_STREAM, Pointer.NULL, rgb), tr("Video çözülemiyor"));
        } finally {
            release(rgb);
        }
        check(call(reader, READER_GET_CURRENT_TYPE, FIRST_VIDEO_STREAM, ref), "GetCurrentMediaType");
        Pointer cur = ref.getValue();
        try {
            int[] size = getPair(cur, MT_FRAME_SIZE);
            if (size == null) throw new IOException(tr("Video boyutu okunamadı"));
            width = size[0];
            height = size[1];
            bottomUp = getInt(cur, MT_DEFAULT_STRIDE, width * 4) < 0;
        } finally {
            release(cur);
        }
        front = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        back = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        return reader;
    }

    private void loop(Pointer reader) throws IOException, InterruptedException {
        IntByReference stream = new IntByReference(), flags = new IntByReference(), len = new IntByReference();
        LongByReference time = new LongByReference();
        PointerByReference sampleRef = new PointerByReference(), bufferRef = new PointerByReference(), data = new PointerByReference();
        int[] row = new int[width];
        long readTime = -1;           // start time of the last frame read from the file
        long frameEnd = -1;           // end time of that frame
        boolean atEnd = false;

        while (!stop) {
            long want = target;
            if (want < 0 || want == shownFor) {
                synchronized (this) {
                    if (!stop && target == want) wait(20);
                }
                continue;
            }
            // already showing the frame that covers want
            if (hasFrame && want >= readTime && (want < frameEnd || atEnd)) {
                shownFor = want;
                continue;
            }
            if (!hasFrame || want < readTime || want > frameEnd + SEEK_AHEAD) {
                if (!seek(reader, want)) { // past the end of the file: keep the last frame
                    shownFor = want;
                    continue;
                }
                atEnd = false;
            }
            // read forward until the frame whose time span contains want (or the last frame)
            while (!stop) {
                check(call(reader, READER_READ_SAMPLE, FIRST_VIDEO_STREAM, 0, stream, flags, time, sampleRef), tr("Video okunamadı"));
                if ((flags.getValue() & READ_ERROR) != 0) throw new IOException(tr("Video okunurken hata"));
                Pointer sample = sampleRef.getValue();
                if (sample != null) {
                    long t = time.getValue();
                    LongByReference dur = new LongByReference();
                    long d = call(sample, SAMPLE_GET_DURATION, dur) >= 0 && dur.getValue() > 0 ? dur.getValue() : 333_333L;
                    try {
                        copyPixels(sample, bufferRef, data, len, row);
                    } finally {
                        release(sample);
                    }
                    readTime = t;
                    frameEnd = t + d;
                    BufferedImage done = back;
                    back = front;
                    front = done;
                    hasFrame = true;
                    if (frameEnd > want) break;
                    if (target != want && target < readTime) break; // the playhead jumped back: start over
                }
                if ((flags.getValue() & READ_END_OF_STREAM) != 0) {
                    atEnd = true;
                    break;
                }
            }
            shownFor = want;
        }
    }

    private void copyPixels(Pointer sample, PointerByReference bufferRef, PointerByReference data, IntByReference len, int[] row) throws IOException {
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
    }

    /**
     * IMFSourceReader::SetCurrentPosition(GUID_NULL, PROPVARIANT{VT_I8, time}).
     * It lands on the key frame before time; the loop then reads forward to time.
     * Returns false when the file cannot go there (time is past its end).
     */
    private static boolean seek(Pointer reader, long time) {
        Memory guidNull = new Memory(16);
        guidNull.clear();
        Memory var = new Memory(24);  // PROPVARIANT: vt (2 bytes), 6 reserved bytes, then the value
        var.clear();
        var.setShort(0, (short) 20);  // VT_I8
        var.setLong(8, time);
        return call(reader, READER_SET_CURRENT_POSITION, guidNull, var) >= 0;
    }
}

package guitarstudio.video;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.*;

import java.io.File;
import java.io.IOException;
import java.util.function.DoubleConsumer;

import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

import guitarstudio.audio.Resampler;

/**
 * Joins a camera recording with sound into one MP4 (H.264 + AAC) that plays anywhere:
 * phone, WhatsApp, YouTube, Instagram...
 *
 * The camera file is decoded frame by frame and encoded again together with the mix,
 * because the sound must be part of the same file. Frames keep their original times.
 */
public final class VideoExport {

    private VideoExport() {}

    /**
     * mix: stereo samples at mixRate that start exactly where the video starts.
     * progress receives 0..1.
     */
    public static synchronized void export(File video, float[][] mix, int mixRate, File out, DoubleConsumer progress) throws IOException {
        startup();
        // AAC only takes 44.1 or 48 kHz
        int rate = mixRate == 44100 ? 44100 : 48000;
        float[][] audio = Resampler.resample(mix, mixRate, rate);
        long totalTime = audio[0].length * 10_000_000L / rate;

        PointerByReference ref = new PointerByReference();
        Pointer attrs = newAttributes();
        try {
            setInt(attrs, SOURCE_READER_ENABLE_ADVANCED_VIDEO_PROCESSING, 1);
            check(Mfreadwrite.INSTANCE.MFCreateSourceReaderFromURL(new WString(video.getAbsolutePath()), attrs, ref), tr("Video açılamadı: {0}", video.getName()));
        } finally {
            release(attrs);
        }
        Pointer reader = ref.getValue();
        VideoWriter writer = null;
        try {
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
            int w, h, fps;
            boolean bottomUp;
            try {
                int[] size = getPair(cur, MT_FRAME_SIZE), fr = getPair(cur, MT_FRAME_RATE);
                if (size == null) throw new IOException(tr("Video boyutu okunamadı"));
                w = size[0];
                h = size[1];
                fps = fr == null || fr[1] == 0 ? 30 : Math.max(1, Math.round((float) fr[0] / fr[1]));
                bottomUp = getInt(cur, MT_DEFAULT_STRIDE, w * 4) < 0;
            } finally {
                release(cur);
            }

            writer = new VideoWriter(out, w, h, fps, rate, 2);
            int[] pixels = new int[w * h], row = new int[w];
            IntByReference stream = new IntByReference(), flags = new IntByReference(), len = new IntByReference();
            LongByReference time = new LongByReference();
            PointerByReference sampleRef = new PointerByReference(), bufferRef = new PointerByReference(), data = new PointerByReference();
            AudioFeed feed = new AudioFeed(audio, rate, writer);
            long frameDuration = 10_000_000L / fps;
            while (true) {
                check(call(reader, READER_READ_SAMPLE, FIRST_VIDEO_STREAM, 0, stream, flags, time, sampleRef), tr("Video okunamadı"));
                if ((flags.getValue() & READ_ERROR) != 0) throw new IOException(tr("Video okunurken hata"));
                Pointer sample = sampleRef.getValue();
                if (sample != null) {
                    long t = time.getValue();
                    try {
                        check(call(sample, SAMPLE_TO_CONTIGUOUS_BUFFER, bufferRef), "ConvertToContiguousBuffer");
                        Pointer buffer = bufferRef.getValue();
                        try {
                            check(call(buffer, BUFFER_LOCK, data, Pointer.NULL, len), "Lock");
                            try {
                                Pointer p = data.getValue();
                                if (len.getValue() >= w * h * 4) {
                                    if (!bottomUp) {
                                        p.read(0, pixels, 0, w * h);
                                    } else {
                                        for (int y = 0; y < h; y++) {
                                            p.read((long) (h - 1 - y) * w * 4, row, 0, w);
                                            System.arraycopy(row, 0, pixels, y * w, w);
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
                    if (t < totalTime) {
                        feed.upTo(t + frameDuration);    // sound and picture go in side by side
                        writer.writeFrame(pixels, t, frameDuration);
                    }
                    progress.accept(Math.min(1.0, (double) t / Math.max(1, totalTime)));
                }
                if ((flags.getValue() & READ_END_OF_STREAM) != 0) break;
            }
            feed.upTo(Long.MAX_VALUE);
            writer.finish();
            progress.accept(1.0);
        } finally {
            if (writer != null) {
                try { writer.finish(); } catch (IOException ignored) { /* already reporting another error */ }
            }
            release(reader);
        }
    }

    /** Hands the sound to the writer in 1024-sample pieces, as far as asked. */
    private static final class AudioFeed {
        private final float[][] audio;
        private final int rate;
        private final VideoWriter writer;
        private final short[] chunk = new short[1024 * 2];
        private int pos;

        AudioFeed(float[][] audio, int rate, VideoWriter writer) {
            this.audio = audio;
            this.rate = rate;
            this.writer = writer;
        }

        void upTo(long time) throws IOException {
            float[] l = audio[0], r = audio.length > 1 ? audio[1] : audio[0];
            while (pos < l.length && (long) pos * 10_000_000L / rate < time) {
                int n = Math.min(1024, l.length - pos);
                for (int i = 0; i < n; i++) {
                    chunk[2 * i] = toShort(l[pos + i]);
                    chunk[2 * i + 1] = toShort(r[pos + i]);
                }
                writer.writeAudio(chunk, n, (long) pos * 10_000_000L / rate);
                pos += n;
            }
        }

        private static short toShort(float v) {
            return (short) Math.round(Math.max(-1f, Math.min(1f, v)) * 32767f);
        }
    }
}

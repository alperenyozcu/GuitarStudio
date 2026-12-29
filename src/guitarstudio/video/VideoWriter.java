package guitarstudio.video;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Writes an MP4 file with Windows' own encoders (Media Foundation "sink writer"):
 * H.264 video from 32-bit RGB frames and, optionally, AAC sound from 16-bit samples.
 * Hardware encoders (Intel/NVIDIA/AMD) are used when the PC has them.
 *
 * Times are in 100-nanosecond units, Media Foundation's clock.
 * Not thread-safe: use one writer from one thread.
 */
final class VideoWriter {

    private final int width, height;
    private Pointer writer;
    private final int videoStream;
    private int audioStream = -1;
    private final int audioRate, audioChannels;
    private boolean finished;

    /** audioRate 0 = video only. AAC needs audioRate 44100 or 48000 and 1 or 2 channels. */
    VideoWriter(File file, int width, int height, int fps, int audioRate, int audioChannels) throws IOException {
        this.width = width;
        this.height = height;
        this.audioRate = audioRate;
        this.audioChannels = audioChannels;
        startup();
        File parent = file.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());

        Pointer attrs = newAttributes();
        PointerByReference ref = new PointerByReference();
        try {
            setInt(attrs, READWRITE_ENABLE_HARDWARE_TRANSFORMS, 1);
            check(Mfreadwrite.INSTANCE.MFCreateSinkWriterFromURL(new WString(file.getAbsolutePath()), null, attrs, ref), tr("MP4 dosyası oluşturulamadı"));
        } finally {
            release(attrs);
        }
        writer = ref.getValue();
        try {
            videoStream = addVideo(fps);
            if (audioRate > 0) audioStream = addAudio();
            check(call(writer, WRITER_BEGIN), tr("Kodlayıcı başlatılamadı"));
        } catch (IOException | RuntimeException e) {
            release(writer);
            writer = null;
            throw e;
        }
    }

    private int addVideo(int fps) throws IOException {
        IntByReference index = new IntByReference();
        Pointer out = newMediaType(), in = newMediaType();
        try {
            setGuid(out, MT_MAJOR_TYPE, MEDIA_TYPE_VIDEO);
            setGuid(out, MT_SUBTYPE, VIDEO_FORMAT_H264);
            setInt(out, MT_AVG_BITRATE, Math.max(2_000_000, (int) Math.min(12_000_000L, (long) width * height * fps / 8)));
            setInt(out, MT_INTERLACE_MODE, 2); // progressive
            setPair(out, MT_FRAME_SIZE, width, height);
            setPair(out, MT_FRAME_RATE, fps, 1);
            setPair(out, MT_PIXEL_ASPECT_RATIO, 1, 1);
            check(call(writer, WRITER_ADD_STREAM, out, index), tr("H.264 kodlayıcı bulunamadı"));

            setGuid(in, MT_MAJOR_TYPE, MEDIA_TYPE_VIDEO);
            setGuid(in, MT_SUBTYPE, VIDEO_FORMAT_RGB32);
            setInt(in, MT_INTERLACE_MODE, 2);
            setPair(in, MT_FRAME_SIZE, width, height);
            setPair(in, MT_FRAME_RATE, fps, 1);
            setPair(in, MT_PIXEL_ASPECT_RATIO, 1, 1);
            setInt(in, MT_DEFAULT_STRIDE, width * 4); // positive: first row is the top of the picture
            check(call(writer, WRITER_SET_INPUT_TYPE, index.getValue(), in, Pointer.NULL), tr("Görüntü biçimi kodlayıcıya uymadı"));
            return index.getValue();
        } finally {
            release(out);
            release(in);
        }
    }

    private int addAudio() throws IOException {
        IntByReference index = new IntByReference();
        Pointer out = newMediaType(), in = newMediaType();
        try {
            setGuid(out, MT_MAJOR_TYPE, MEDIA_TYPE_AUDIO);
            setGuid(out, MT_SUBTYPE, AUDIO_FORMAT_AAC);
            setInt(out, MT_AUDIO_BITS_PER_SAMPLE, 16);
            setInt(out, MT_AUDIO_SAMPLES_PER_SECOND, audioRate);
            setInt(out, MT_AUDIO_NUM_CHANNELS, audioChannels);
            setInt(out, MT_AUDIO_AVG_BYTES_PER_SECOND, 24000); // 192 kbit/s
            check(call(writer, WRITER_ADD_STREAM, out, index), tr("AAC kodlayıcı bulunamadı"));

            setGuid(in, MT_MAJOR_TYPE, MEDIA_TYPE_AUDIO);
            setGuid(in, MT_SUBTYPE, AUDIO_FORMAT_PCM);
            setInt(in, MT_AUDIO_BITS_PER_SAMPLE, 16);
            setInt(in, MT_AUDIO_SAMPLES_PER_SECOND, audioRate);
            setInt(in, MT_AUDIO_NUM_CHANNELS, audioChannels);
            setInt(in, MT_AUDIO_BLOCK_ALIGNMENT, 2 * audioChannels);
            setInt(in, MT_AUDIO_AVG_BYTES_PER_SECOND, 2 * audioChannels * audioRate);
            check(call(writer, WRITER_SET_INPUT_TYPE, index.getValue(), in, Pointer.NULL), tr("Ses biçimi kodlayıcıya uymadı"));
            return index.getValue();
        } finally {
            release(out);
            release(in);
        }
    }

    /** One picture: width*height pixels as 0x00RRGGBB, top row first. */
    void writeFrame(int[] pixels, long time, long duration) throws IOException {
        int bytes = width * height * 4;
        Pointer buffer = newBuffer(bytes);
        try {
            PointerByReference data = new PointerByReference();
            check(call(buffer, BUFFER_LOCK, data, Pointer.NULL, Pointer.NULL), "Lock");
            data.getValue().write(0, pixels, 0, width * height);
            call(buffer, BUFFER_UNLOCK);
            check(call(buffer, BUFFER_SET_CURRENT_LENGTH, bytes), "SetCurrentLength");
            writeSample(videoStream, buffer, time, duration);
        } finally {
            release(buffer);
        }
    }

    /** frames samples of interleaved 16-bit sound. */
    void writeAudio(short[] interleaved, int frames, long time) throws IOException {
        int bytes = frames * audioChannels * 2;
        Pointer buffer = newBuffer(bytes);
        try {
            PointerByReference data = new PointerByReference();
            check(call(buffer, BUFFER_LOCK, data, Pointer.NULL, Pointer.NULL), "Lock");
            data.getValue().write(0, interleaved, 0, frames * audioChannels);
            call(buffer, BUFFER_UNLOCK);
            check(call(buffer, BUFFER_SET_CURRENT_LENGTH, bytes), "SetCurrentLength");
            writeSample(audioStream, buffer, time, frames * 10_000_000L / audioRate);
        } finally {
            release(buffer);
        }
    }

    private void writeSample(int stream, Pointer buffer, long time, long duration) throws IOException {
        PointerByReference ref = new PointerByReference();
        check(Mfplat.INSTANCE.MFCreateSample(ref), "MFCreateSample");
        Pointer sample = ref.getValue();
        try {
            check(call(sample, SAMPLE_ADD_BUFFER, buffer), "AddBuffer");
            check(call(sample, SAMPLE_SET_TIME, time), "SetSampleTime");
            check(call(sample, SAMPLE_SET_DURATION, duration), "SetSampleDuration");
            check(call(writer, WRITER_WRITE_SAMPLE, stream, sample), tr("Kare yazılamadı"));
        } finally {
            release(sample);
        }
    }

    private static Pointer newBuffer(int bytes) throws IOException {
        PointerByReference ref = new PointerByReference();
        check(Mfplat.INSTANCE.MFCreateMemoryBuffer(bytes, ref), "MFCreateMemoryBuffer");
        return ref.getValue();
    }

    /** Finishes the MP4 (writes its index). The file is unusable until this is called. */
    void finish() throws IOException {
        if (finished || writer == null) return;
        finished = true;
        try {
            check(call(writer, WRITER_FINALIZE), tr("MP4 dosyası tamamlanamadı"));
        } finally {
            release(writer);
            writer = null;
        }
    }
}

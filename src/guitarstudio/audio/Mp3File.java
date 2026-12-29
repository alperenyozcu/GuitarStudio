package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Writes MP3 files with the MP3 encoder that comes with Windows (8 and newer), through the
 * Media Foundation "sink writer": the same route as the MP4 export (video.VideoWriter).
 * The file name ending in .mp3 makes Windows pick its MP3 file container.
 *
 * The encoder takes 16-bit stereo samples at 32, 44.1 or 48 kHz; other rates are converted
 * first, and mono is sent as two equal channels.
 * Bit rate is the quality: 128 kbit/s small, 192 good, 256 very good, 320 the best MP3 can do.
 */
public final class Mp3File {

    /** MFAudioFormat_MP3 */
    private static final GUID AUDIO_FORMAT_MP3 = new GUID("{00000055-0000-0010-8000-00AA00389B71}");

    /** The bit rates offered on the "Dışa aktar" screen, kbit/s. */
    public static final int[] BITRATES = {320, 256, 192, 128};

    private Mp3File() {}

    public static synchronized void write(File file, float[][] channels, int sampleRate, int kbps) throws IOException {
        startup();
        int rate = sampleRate == 44100 || sampleRate == 48000 || sampleRate == 32000 ? sampleRate : 48000;
        float[][] audio = Resampler.resample(channels, sampleRate, rate);
        // Windows' encoder refuses mono input: a mono track goes in as two equal sides
        // (joint stereo stores that at almost no extra size)
        if (audio.length == 1) audio = new float[][]{audio[0], audio[0]};
        // nothing to encode: a tenth of a second of silence, so the file is still a valid MP3
        if (audio[0].length == 0) audio = new float[][]{new float[rate / 10], new float[rate / 10]};
        int nc = 2;
        File parent = file.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        Files.deleteIfExists(file.toPath()); // the sink writer does not overwrite

        PointerByReference ref = new PointerByReference();
        check(Mfreadwrite.INSTANCE.MFCreateSinkWriterFromURL(new WString(file.getAbsolutePath()), null, null, ref), tr("MP3 dosyası oluşturulamadı"));
        Pointer writer = ref.getValue();
        boolean done = false;
        try {
            IntByReference index = new IntByReference();
            Pointer out = newMediaType(), in = newMediaType();
            try {
                setGuid(out, MT_MAJOR_TYPE, MEDIA_TYPE_AUDIO);
                setGuid(out, MT_SUBTYPE, AUDIO_FORMAT_MP3);
                setInt(out, MT_AUDIO_SAMPLES_PER_SECOND, rate);
                setInt(out, MT_AUDIO_NUM_CHANNELS, nc);
                setInt(out, MT_AUDIO_AVG_BYTES_PER_SECOND, kbps * 1000 / 8);
                setInt(out, MT_AUDIO_BLOCK_ALIGNMENT, 1);
                check(call(writer, WRITER_ADD_STREAM, out, index), tr("MP3 kodlayıcı bulunamadı (Windows 8 veya yenisi gerekir)"));

                setGuid(in, MT_MAJOR_TYPE, MEDIA_TYPE_AUDIO);
                setGuid(in, MT_SUBTYPE, AUDIO_FORMAT_PCM);
                setInt(in, MT_AUDIO_BITS_PER_SAMPLE, 16);
                setInt(in, MT_AUDIO_SAMPLES_PER_SECOND, rate);
                setInt(in, MT_AUDIO_NUM_CHANNELS, nc);
                setInt(in, MT_AUDIO_BLOCK_ALIGNMENT, 2 * nc);
                setInt(in, MT_AUDIO_AVG_BYTES_PER_SECOND, 2 * nc * rate);
                check(call(writer, WRITER_SET_INPUT_TYPE, index.getValue(), in, Pointer.NULL), tr("Ses biçimi MP3 kodlayıcıya uymadı"));
            } finally {
                release(out);
                release(in);
            }
            check(call(writer, WRITER_BEGIN), tr("MP3 kodlayıcı başlatılamadı"));

            int frames = audio[0].length, chunk = 4096;
            short[] buf = new short[chunk * nc];
            for (int pos = 0; pos < frames; pos += chunk) {
                int n = Math.min(chunk, frames - pos);
                for (int i = 0; i < n; i++) {
                    for (int c = 0; c < nc; c++) buf[i * nc + c] = toShort(audio[c][pos + i]);
                }
                writeSample(writer, buf, n, nc, pos * 10_000_000L / rate, n * 10_000_000L / rate);
            }
            check(call(writer, WRITER_FINALIZE), tr("MP3 dosyası tamamlanamadı"));
            done = true;
        } finally {
            release(writer);
            if (!done) Files.deleteIfExists(file.toPath());
        }
    }

    private static void writeSample(Pointer writer, short[] data, int frames, int nc, long time, long duration) throws IOException {
        int bytes = frames * nc * 2;
        PointerByReference ref = new PointerByReference();
        check(Mfplat.INSTANCE.MFCreateMemoryBuffer(bytes, ref), "MFCreateMemoryBuffer");
        Pointer buffer = ref.getValue();
        try {
            PointerByReference p = new PointerByReference();
            check(call(buffer, BUFFER_LOCK, p, Pointer.NULL, Pointer.NULL), "Lock");
            p.getValue().write(0, data, 0, frames * nc);
            call(buffer, BUFFER_UNLOCK);
            check(call(buffer, BUFFER_SET_CURRENT_LENGTH, bytes), "SetCurrentLength");
            check(Mfplat.INSTANCE.MFCreateSample(ref), "MFCreateSample");
            Pointer sample = ref.getValue();
            try {
                check(call(sample, SAMPLE_ADD_BUFFER, buffer), "AddBuffer");
                check(call(sample, SAMPLE_SET_TIME, time), "SetSampleTime");
                check(call(sample, SAMPLE_SET_DURATION, duration), "SetSampleDuration");
                check(call(writer, WRITER_WRITE_SAMPLE, 0, sample), tr("MP3 yazılamadı"));
            } finally {
                release(sample);
            }
        } finally {
            release(buffer);
        }
    }

    /** Dither-free conversion with clipping; the mix is already limited to -1..1. */
    private static short toShort(float v) {
        return (short) Math.round(Math.max(-1f, Math.min(1f, v)) * 32767f);
    }
}

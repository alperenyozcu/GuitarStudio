package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.*;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Decodes compressed audio files (MP3, M4A/AAC, WMA, FLAC, ALAC, the sound of MP4 videos...)
 * with Windows' own decoders, through the Media Foundation "source reader" (see media.Com).
 * Ogg/Opus work when the free "Web Media Extensions" from the Microsoft Store are installed.
 *
 *   1. MFCreateSourceReaderFromURL opens the file and finds the right decoder.
 *   2. We ask for 32-bit float output (SetCurrentMediaType); Windows converts for us.
 *   3. ReadSample returns the decoded audio piece by piece until the end of the file.
 */
final class MediaFoundation {

    private MediaFoundation() {}

    private static final int MF_E_UNSUPPORTED_BYTESTREAM_TYPE = 0xC00D36C4, MF_E_INVALIDMEDIATYPE = 0xC00D36B4;
    private static final int MF_E_INVALIDSTREAMNUMBER = 0xC00D36B3; // the file has no sound

    /** Decoded samples at the file's own rate. */
    record Decoded(float[][] channels, int sampleRate) {}

    static synchronized Decoded decode(File file) throws IOException {
        startup();
        PointerByReference ref = new PointerByReference();
        int hr = Mfreadwrite.INSTANCE.MFCreateSourceReaderFromURL(new WString(file.getAbsolutePath()), null, ref);
        if (hr == MF_E_UNSUPPORTED_BYTESTREAM_TYPE) throw new IOException(tr("Bu dosya biçimi açılamıyor: {0}", file.getName()));
        check(hr, tr("Dosya açılamadı: {0}", file.getName()));
        Pointer reader = ref.getValue();
        Pointer type = null;
        try {
            // only the first audio stream (a video file also has a picture stream)
            call(reader, READER_SET_STREAM_SELECTION, ALL_STREAMS, 0);
            hr = call(reader, READER_SET_STREAM_SELECTION, FIRST_AUDIO_STREAM, 1);
            if (hr == MF_E_INVALIDSTREAMNUMBER) throw new IOException(tr("Dosyada ses yok: {0}", file.getName()));
            check(hr, tr("Ses bölümü seçilemedi"));

            // ask for 32-bit float; channel count and rate stay as in the file
            type = newMediaType();
            setGuid(type, MT_MAJOR_TYPE, MEDIA_TYPE_AUDIO);
            setGuid(type, MT_SUBTYPE, AUDIO_FORMAT_FLOAT);
            hr = call(reader, READER_SET_CURRENT_TYPE, FIRST_AUDIO_STREAM, Pointer.NULL, type);
            if (hr == MF_E_INVALIDMEDIATYPE) throw new IOException(tr("Bu dosyanın sesi çözülemiyor: {0}", file.getName()));
            check(hr, tr("Çıkış biçimi ayarlanamadı"));
            release(type);
            type = null;

            // what we actually get
            check(call(reader, READER_GET_CURRENT_TYPE, FIRST_AUDIO_STREAM, ref), "GetCurrentMediaType");
            type = ref.getValue();
            int channels = getInt(type, MT_AUDIO_NUM_CHANNELS, 0);
            int rate = getInt(type, MT_AUDIO_SAMPLES_PER_SECOND, 0);
            if (channels < 1 || rate < 1) throw new IOException(tr("Bozuk ses biçimi: {0}", file.getName()));

            return new Decoded(readAll(reader, channels, file), rate);
        } finally {
            release(type);
            release(reader);
        }
    }

    /** Reads every decoded piece. Files with more than 2 channels keep the front left/right. */
    private static float[][] readAll(Pointer reader, int nc, File file) throws IOException {
        int keep = Math.min(nc, 2);
        float[][] out = new float[keep][1 << 20];
        int frames = 0;
        IntByReference stream = new IntByReference(), flags = new IntByReference(), len = new IntByReference();
        LongByReference time = new LongByReference();
        PointerByReference sampleRef = new PointerByReference(), bufferRef = new PointerByReference(), data = new PointerByReference();
        float[] chunk = new float[0];
        while (true) {
            check(call(reader, READER_READ_SAMPLE, FIRST_AUDIO_STREAM, 0, stream, flags, time, sampleRef), "ReadSample");
            if ((flags.getValue() & READ_ERROR) != 0) throw new IOException(tr("Dosya okunurken hata: {0}", file.getName()));
            Pointer sample = sampleRef.getValue();
            if (sample != null) {
                try {
                    check(call(sample, SAMPLE_TO_CONTIGUOUS_BUFFER, bufferRef), "ConvertToContiguousBuffer");
                    Pointer buffer = bufferRef.getValue();
                    try {
                        check(call(buffer, BUFFER_LOCK, data, Pointer.NULL, len), "Lock");
                        int count = len.getValue() / 4;
                        if (chunk.length < count) chunk = new float[count];
                        data.getValue().read(0, chunk, 0, count);
                        call(buffer, BUFFER_UNLOCK);
                        int n = count / nc;
                        if (frames + n > out[0].length) {
                            int cap = Math.max(out[0].length * 2, frames + n);
                            for (int c = 0; c < keep; c++) out[c] = Arrays.copyOf(out[c], cap);
                        }
                        for (int i = 0; i < n; i++) {                    // interleaved -> one array per channel
                            for (int c = 0; c < keep; c++) out[c][frames + i] = chunk[i * nc + c];
                        }
                        frames += n;
                    } finally {
                        release(buffer);
                    }
                } finally {
                    release(sample);
                }
            }
            if ((flags.getValue() & READ_END_OF_STREAM) != 0) break;
        }
        for (int c = 0; c < keep; c++) out[c] = Arrays.copyOf(out[c], frames);
        if (frames == 0) throw new IOException(tr("Dosyada ses bulunamadı: {0}", file.getName()));
        return out;
    }
}

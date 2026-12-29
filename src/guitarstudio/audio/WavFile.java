package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

import guitarstudio.model.AudioData;

/** Minimal WAV reader/writer (PCM 16/24/32-bit and 32-bit float, any channel count). */
public final class WavFile {

    private WavFile() {}

    public static final int FORMAT_PCM = 1, FORMAT_FLOAT = 3;

    /** Writes a 44-byte header. Sizes can be patched later (see RecordWriter). */
    public static byte[] header(int channels, int sampleRate, int bits, long frames) {
        int bytesPerSample = bits / 8;
        long dataLen = frames * channels * bytesPerSample;
        ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt((int) (36 + dataLen)).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16);
        b.putShort((short) (bits == 32 ? FORMAT_FLOAT : FORMAT_PCM));
        b.putShort((short) channels).putInt(sampleRate);
        b.putInt(sampleRate * channels * bytesPerSample);
        b.putShort((short) (channels * bytesPerSample)).putShort((short) bits);
        b.put("data".getBytes()).putInt((int) dataLen);
        return b.array();
    }

    /**
     * Writes samples to a WAV file.
     * bits = 16 or 24 gives integer PCM (with clipping), 32 gives 32-bit float.
     */
    public static void write(File file, float[][] ch, int from, int to, int sampleRate, int bits) throws IOException {
        int nc = ch.length, frames = Math.max(0, to - from), bps = bits / 8;
        File parent = file.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file), 1 << 16)) {
            out.write(header(nc, sampleRate, bits, frames));
            ByteBuffer b = ByteBuffer.allocate(4096 * nc * bps).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = from; i < to; i++) {
                for (int c = 0; c < nc; c++) {
                    float s = ch[c][i];
                    if (bits == 32) {
                        b.putFloat(s);
                    } else {
                        s = Math.max(-1f, Math.min(1f, s));
                        if (bits == 16) {
                            b.putShort((short) Math.round(s * 32767f));
                        } else {
                            int v = Math.round(s * 8388607f);
                            b.put((byte) v).put((byte) (v >> 8)).put((byte) (v >> 16));
                        }
                    }
                }
                if (b.remaining() < nc * bps) {
                    out.write(b.array(), 0, b.position());
                    b.clear();
                }
            }
            out.write(b.array(), 0, b.position());
        }
    }

    /** Reads a WAV file. If its rate differs from targetRate, it is resampled (see Resampler). */
    public static AudioData read(File file, int targetRate) throws IOException {
        try (InputStream raw = new FileInputStream(file);
             DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw, 1 << 16))) {
            if (!"RIFF".equals(tag(in))) throw new IOException(tr("WAV dosyası değil: {0}", file.getName()));
            readIntLE(in);
            if (!"WAVE".equals(tag(in))) throw new IOException(tr("WAV dosyası değil: {0}", file.getName()));

            int format = 0, channels = 0, rate = 0, bits = 0;
            while (true) {
                String id = tag(in);
                long size = readIntLE(in) & 0xffffffffL;
                if (id.equals("fmt ")) {
                    format = readShortLE(in);
                    channels = readShortLE(in);
                    rate = readIntLE(in);
                    readIntLE(in);
                    readShortLE(in);
                    bits = readShortLE(in);
                    long rest = size - 16;
                    if (format == 0xFFFE && rest >= 10) { // WAVE_FORMAT_EXTENSIBLE: real format is in the GUID
                        readShortLE(in); readShortLE(in); readIntLE(in);
                        format = readShortLE(in);
                        rest -= 10;
                    }
                    in.skipNBytes(rest + (size & 1));
                } else if (id.equals("data")) {
                    if (channels == 0) throw new IOException(tr("Bozuk WAV başlığı"));
                    int bps = bits / 8;
                    if (size == 0xffffffffL || size == 0) size = Long.MAX_VALUE; // unfinished recording
                    long frames = size / ((long) bps * channels);
                    float[][] data = readSamples(in, channels, bits, format, frames);
                    if (rate != targetRate && targetRate > 0) data = Resampler.resample(data, rate, targetRate);
                    return new AudioData(data, targetRate > 0 ? targetRate : rate, file);
                } else {
                    in.skipNBytes(size + (size & 1));
                }
            }
        }
    }

    private static float[][] readSamples(DataInputStream in, int nc, int bits, int format, long maxFrames) throws IOException {
        int bps = bits / 8;
        int capacity = (int) Math.min(maxFrames, 1 << 20);
        float[][] out = new float[nc][Math.max(1, capacity)];
        byte[] frame = new byte[bps * nc];
        int n = 0;
        while (n < maxFrames) {
            int got = in.readNBytes(frame, 0, frame.length);
            if (got < frame.length) break;
            if (n == out[0].length) {
                for (int c = 0; c < nc; c++) out[c] = java.util.Arrays.copyOf(out[c], out[c].length * 2);
            }
            for (int c = 0; c < nc; c++) {
                int o = c * bps;
                float v;
                if (format == FORMAT_FLOAT && bits == 32) {
                    v = Float.intBitsToFloat((frame[o] & 0xff) | (frame[o + 1] & 0xff) << 8 | (frame[o + 2] & 0xff) << 16 | frame[o + 3] << 24);
                } else if (bits == 16) {
                    v = (short) ((frame[o] & 0xff) | frame[o + 1] << 8) / 32768f;
                } else if (bits == 24) {
                    v = ((frame[o] & 0xff) | (frame[o + 1] & 0xff) << 8 | frame[o + 2] << 16) / 8388608f;
                } else if (bits == 32) {
                    v = ((frame[o] & 0xff) | (frame[o + 1] & 0xff) << 8 | (frame[o + 2] & 0xff) << 16 | frame[o + 3] << 24) / 2147483648f;
                } else if (bits == 8) {
                    v = ((frame[o] & 0xff) - 128) / 128f;
                } else {
                    throw new IOException(tr("Desteklenmeyen WAV biçimi: {0} bit", bits));
                }
                out[c][n] = v;
            }
            n++;
        }
        for (int c = 0; c < nc; c++) out[c] = java.util.Arrays.copyOf(out[c], n);
        return out;
    }

    private static String tag(DataInputStream in) throws IOException {
        byte[] b = in.readNBytes(4);
        if (b.length < 4) throw new IOException(tr("WAV dosyasında veri bulunamadı"));
        return new String(b, java.nio.charset.StandardCharsets.US_ASCII);
    }

    private static int readIntLE(DataInputStream in) throws IOException { return Integer.reverseBytes(in.readInt()); }

    private static int readShortLE(DataInputStream in) throws IOException { return Short.reverseBytes(in.readShort()) & 0xffff; }
}

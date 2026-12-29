package guitarstudio.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.Arrays;

import guitarstudio.model.AudioData;
import guitarstudio.model.Track;

/**
 * Records one track's raw input to a 32-bit float WAV file while it is being played.
 * A stereo writer (channels = 2) records the sound after the track's plugins next to it,
 * see {@link guitarstudio.model.Clip#wet}.
 *
 * The ASIO thread must never wait for the disk, so it only copies samples into a ring
 * buffer (push). A separate writer thread empties the ring buffer to disk and also keeps
 * a copy in memory so the take can be played back immediately after stopping.
 */
public final class RecordWriter implements Runnable {

    public final Track track;
    public final int input;
    public final File file;
    private final int sampleRate;
    private final int channels;

    private final float[] ring;
    private volatile long written;   // total samples pushed by the audio thread
    private volatile long consumed;  // total samples taken by the writer thread
    private volatile boolean finishing;
    public volatile int droppedSamples; // > 0 if the disk could not keep up
    /** The stereo writer for the same take after the plugins, or null. Set before recording starts. */
    public RecordWriter wet;

    private final Thread thread;
    private final FileChannel channel;
    private final RandomAccessFile raf;
    private final ByteBuffer bytes;
    private float[] memory = new float[1 << 18];
    private int memoryLength;
    private IOException error;

    // live waveform for the timeline while recording: max |sample| per AudioData.PEAK_BLOCK
    private volatile float[] livePeaks = new float[1024];
    private volatile int livePeakCount;   // finished blocks
    private float blockPeak;
    private int blockFill;

    public RecordWriter(Track track, int input, File file, int sampleRate) throws IOException {
        this(track, input, file, sampleRate, 1);
    }

    /** channels = 1 (push) or 2 (pushStereo; samples are stored interleaved L, R). */
    public RecordWriter(Track track, int input, File file, int sampleRate, int channels) throws IOException {
        this.track = track;
        this.input = input;
        this.file = file;
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.ring = new float[sampleRate * 10 * channels]; // 10 seconds of slack for slow disks
        Files.createDirectories(file.getParentFile().toPath());
        raf = new RandomAccessFile(file, "rw");
        raf.setLength(0);
        channel = raf.getChannel();
        channel.write(ByteBuffer.wrap(WavFile.header(channels, sampleRate, 32, 0)));
        bytes = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.LITTLE_ENDIAN);
        thread = new Thread(this, "record-" + track.name);
        thread.setDaemon(true);
        thread.start();
    }

    /** Audio thread: copy n samples into the ring buffer. Never blocks. */
    public void push(float[] src, int n) {
        long w = written;
        long free = ring.length - (w - consumed);
        if (free < n) { droppedSamples += n; return; }
        int len = ring.length;
        int pos = (int) (w % len);
        int first = Math.min(n, len - pos);
        System.arraycopy(src, 0, ring, pos, first);
        if (first < n) System.arraycopy(src, first, ring, 0, n - first);
        written = w + n;
    }

    /** Audio thread, stereo writer: copy n frames of l and r, interleaved. Never blocks. */
    public void pushStereo(float[] l, float[] r, int n) {
        long w = written;
        long free = ring.length - (w - consumed);
        if (free < 2L * n) { droppedSamples += n; return; }
        int len = ring.length;
        for (int i = 0; i < n; i++) {
            ring[(int) ((w + 2L * i) % len)] = l[i];
            ring[(int) ((w + 2L * i + 1) % len)] = r[i];
        }
        written = w + 2L * n;
    }

    @Override
    public void run() {
        try {
            while (true) {
                boolean last = finishing;
                drain();
                if (last && consumed == written) break;
                Thread.sleep(5);
            }
        } catch (IOException e) {
            error = e;
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void drain() throws IOException {
        long w = written, c = consumed;
        int len = ring.length;
        while (c < w) {
            int pos = (int) (c % len);
            int n = (int) Math.min(w - c, Math.min(len - pos, bytes.capacity() / 4));
            bytes.clear();
            for (int i = 0; i < n; i++) bytes.putFloat(ring[pos + i]);
            bytes.flip();
            while (bytes.hasRemaining()) channel.write(bytes);
            if (memoryLength + n > memory.length) memory = Arrays.copyOf(memory, Math.max(memory.length * 2, memoryLength + n));
            System.arraycopy(ring, pos, memory, memoryLength, n);
            if (channels == 1) addPeaks(memory, memoryLength, n);
            memoryLength += n;
            c += n;
            consumed = c;
        }
    }

    /** Writer thread: one peak value per PEAK_BLOCK samples, read by the UI while recording. */
    private void addPeaks(float[] src, int from, int n) {
        float[] p = livePeaks;
        int count = livePeakCount;
        for (int i = from; i < from + n; i++) {
            float a = Math.abs(src[i]);
            if (a > blockPeak) blockPeak = a;
            if (++blockFill == AudioData.PEAK_BLOCK) {
                if (count == p.length) p = Arrays.copyOf(p, p.length * 2);
                p[count++] = blockPeak;
                blockPeak = 0;
                blockFill = 0;
            }
        }
        livePeaks = p;
        livePeakCount = count;
    }

    /** UI side: the peaks recorded so far (array may be longer than count; do not change it). */
    public float[] livePeaks() { return livePeaks; }

    /** Number of valid values in livePeaks(). Read it before livePeaks(). */
    public int livePeakCount() { return livePeakCount; }

    /** UI side: stop, finish the WAV header and return the recorded audio. */
    public AudioData finish() throws IOException {
        finishing = true;
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        channel.position(0);
        int frames = memoryLength / channels;
        channel.write(ByteBuffer.wrap(WavFile.header(channels, sampleRate, 32, frames)));
        channel.close();
        raf.close();
        if (error != null) throw error;
        if (channels == 1) return new AudioData(new float[][]{Arrays.copyOf(memory, memoryLength)}, sampleRate, file);
        float[][] ch = new float[channels][frames];
        for (int i = 0; i < frames; i++) {
            for (int c = 0; c < channels; c++) ch[c][i] = memory[i * channels + c];
        }
        return new AudioData(ch, sampleRate, file);
    }
}

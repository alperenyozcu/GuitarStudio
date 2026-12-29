package guitarstudio.live;

import static guitarstudio.i18n.Lang.tr;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import guitarstudio.video.Camera;

/**
 * A live stream: camera picture + master sound -> FFmpeg (H.264 + AAC) -> the platform.
 *
 * FFmpeg is a separate process, so a problem there cannot stop the guitar sound. It gets raw
 * pictures and sound over two connections inside this PC (127.0.0.1). The sound is the clock:
 * picture number k is sent when k/30 seconds of sound have been sent.
 *
 * When the connection breaks after the stream was on air, FFmpeg is started again until it
 * works or the user stops. A stream that never got on air (wrong key) fails with a message.
 */
public final class LiveStream {

    public enum State { STARTING, LIVE, RECONNECTING, STOPPED, FAILED }

    /** url: platform address with the key; file: a local MP4 instead (the 10 second check). */
    public record Settings(String url, File file, int width, int height, int kbps, int audioDelayMs) {}

    public static final int FPS = 30;
    private static final int CHUNK = 480;               // 10 ms of sound
    private static final int MAX_RETRIES = 20;
    private static final long NO_PROGRESS_MS = 15_000;

    private final File exe;
    private final Settings settings;
    private final LiveTap tap;
    private final Supplier<Camera> camera;
    private final Runnable onChange;
    private final Thread thread;
    private volatile State state = State.STARTING;
    private volatile String error;
    private volatile boolean stop;
    private volatile long liveSince;    // System.currentTimeMillis() of the first time on air
    private volatile Session session;
    private volatile int retryWaitMs = 3000;

    public LiveStream(File exe, Settings settings, LiveTap tap, Supplier<Camera> camera, Runnable onChange) {
        this.exe = exe;
        this.settings = settings;
        this.tap = tap;
        this.camera = camera;
        this.onChange = onChange;
        thread = new Thread(this::run, "live-stream");
        thread.setDaemon(true);
    }

    public void start() { thread.start(); }

    public State state() { return state; }

    public Settings settings() { return settings; }

    /** Not ended yet (starting, on air or reconnecting). */
    public boolean active() { return state != State.STOPPED && state != State.FAILED; }

    /** stop() was called, the last seconds are being sent. */
    public boolean stopping() { return stop && active(); }

    public String error() { return error; }

    public long seconds() { return liveSince == 0 ? 0 : (System.currentTimeMillis() - liveSince) / 1000; }

    /** On air, but the connection or the encoder cannot keep up. */
    public boolean slow() {
        Session s = session;
        return state == State.LIVE && s != null && s.behindSeconds() > 2;
    }

    /** Ends the stream; the last seconds are still sent. Returns at once, see join(). */
    public void stop() { stop = true; }

    public void join(long millis) {
        try {
            thread.join(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Session s = session;
        if (thread.isAlive() && s != null) s.process.destroyForcibly();
    }

    private void set(State s) {
        if (state == s) return;
        state = s;
        onChange.run();
    }

    private void run() {
        int retries = 0;
        try {
            while (!stop) {
                String encoder = FFmpeg.encoder(exe);
                Session s = new Session(encoder);
                session = s;
                boolean wasLive;
                try {
                    wasLive = s.run();
                } finally {
                    s.close();
                }
                if (stop) break;
                if (s.encoderFailed() && !encoder.equals("libx264")) { // e.g. the graphics card is busy
                    FFmpeg.useSoftwareEncoder();
                    continue;
                }
                if (wasLive) retries = 0;
                if (liveSince == 0 || settings.file != null || ++retries > MAX_RETRIES) {
                    error = s.explain();
                    set(State.FAILED);
                    return;
                }
                set(State.RECONNECTING);
                long until = System.currentTimeMillis() + retryWaitMs;
                while (!stop && System.currentTimeMillis() < until) Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            // nobody interrupts this thread
        } catch (IOException | RuntimeException e) {
            if (!stop) {
                error = e.getMessage();
                set(State.FAILED);
                return;
            }
        }
        set(State.STOPPED);
    }

    void retryWait(int ms) { retryWaitMs = ms; } // tests

    // =====================================================================

    /** One run of FFmpeg. */
    private final class Session {
        final Process process;
        private final ServerSocketChannel audioServer, videoServer;
        private final Deque<String> log = new ArrayDeque<>();
        private volatile boolean ending;
        private volatile long audioFrames;
        private volatile long startNanos;
        private volatile long sentFrames, lastProgress = System.currentTimeMillis();

        Session(String encoder) throws IOException {
            audioServer = listen();
            videoServer = listen();
            try {
                process = new ProcessBuilder(command(encoder)).start();
            } catch (IOException e) {
                audioServer.close();
                videoServer.close();
                throw e;
            }
        }

        private ServerSocketChannel listen() throws IOException {
            ServerSocketChannel s = ServerSocketChannel.open();
            s.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 1);
            return s;
        }

        private String address(ServerSocketChannel s) throws IOException {
            return "tcp://127.0.0.1:" + ((InetSocketAddress) s.getLocalAddress()).getPort();
        }

        private List<String> command(String encoder) throws IOException {
            String rate = settings.kbps + "k";
            List<String> c = new ArrayList<>(List.of(exe.getAbsolutePath(), "-hide_banner", "-nostdin", "-nostats",
                    "-loglevel", "warning", "-progress", "pipe:1", "-stats_period", "0.5",
                    // the sound first: FFmpeg opens the inputs one after the other
                    "-probesize", "32", "-analyzeduration", "0",
                    "-f", "f32le", "-ar", String.valueOf(LiveAudio.RATE), "-ac", "2", "-i", address(audioServer),
                    "-probesize", "32", "-analyzeduration", "0",
                    "-f", "rawvideo", "-pixel_format", "bgr0", "-video_size", settings.width + "x" + settings.height,
                    "-framerate", String.valueOf(FPS), "-i", address(videoServer),
                    "-map", "1:v", "-map", "0:a", "-c:v", encoder));
            switch (encoder) {
                case "h264_nvenc": c.addAll(List.of("-preset", "p4", "-rc", "cbr", "-pix_fmt", "yuv420p")); break;
                case "h264_amf": c.addAll(List.of("-rc", "cbr", "-pix_fmt", "yuv420p")); break;
                case "h264_qsv": c.addAll(List.of("-preset", "veryfast", "-pix_fmt", "nv12")); break;
                default: c.addAll(List.of("-preset", "veryfast", "-pix_fmt", "yuv420p")); break;
            }
            // constant bit rate and a key frame every 2 seconds: what every platform asks for
            c.addAll(List.of("-b:v", rate, "-maxrate", rate, "-bufsize", settings.kbps * 2 + "k",
                    "-g", String.valueOf(FPS * 2), "-bf", "0", "-c:a", "aac", "-b:a", "160k", "-ar", String.valueOf(LiveAudio.RATE)));
            if (settings.file != null) c.addAll(List.of("-movflags", "+faststart", "-y", "-f", "mp4", settings.file.getAbsolutePath()));
            else c.addAll(List.of("-flvflags", "no_duration_filesize", "-f", "flv", settings.url));
            return c;
        }

        /** Feeds FFmpeg until it ends or stop() is called. Returns true if it was on air. */
        boolean run() throws InterruptedException {
            daemon("live-log", this::readLog);
            daemon("live-progress", this::readProgress);
            Thread a = daemon("live-audio", this::sendAudio), v = daemon("live-video", this::sendVideo);
            boolean live = false;
            while (!stop) {
                if (process.waitFor(200, TimeUnit.MILLISECONDS)) return live;
                if (!live && sentFrames >= FPS * 3) { // three seconds went out: accepted
                    live = true;
                    if (liveSince == 0) liveSince = System.currentTimeMillis();
                    set(State.LIVE);
                }
                if (System.currentTimeMillis() - lastProgress > NO_PROGRESS_MS) return live; // connection hangs
            }
            // end of the stream: FFmpeg sees both inputs end, sends the rest and quits
            ending = true;
            a.join(1500);
            v.join(1500);
            closeServers();
            process.waitFor(6, TimeUnit.SECONDS);
            return live;
        }

        void close() {
            ending = true;
            closeServers();
            process.destroyForcibly();
        }

        private void closeServers() {
            try { audioServer.close(); } catch (IOException ignored) { /* closing anyway */ }
            try { videoServer.close(); } catch (IOException ignored) { /* closing anyway */ }
        }

        private Thread daemon(String name, Runnable r) {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            t.start();
            return t;
        }

        double behindSeconds() {
            return startNanos == 0 ? 0 : (System.nanoTime() - startNanos) / 1e9 - audioFrames / (double) LiveAudio.RATE;
        }

        private void sendAudio() {
            ByteBuffer bytes = ByteBuffer.allocateDirect(CHUNK * 8).order(ByteOrder.LITTLE_ENDIAN);
            float[] chunk = new float[CHUNK * 2];
            try (SocketChannel out = audioServer.accept()) {
                LiveAudio audio = new LiveAudio(tap, settings.audioDelayMs, false);
                startNanos = System.nanoTime();
                long behindSince = 0;
                while (!ending) {
                    audio.read(chunk, CHUNK);
                    bytes.clear();
                    bytes.asFloatBuffer().put(chunk);
                    while (bytes.hasRemaining()) out.write(bytes);
                    audioFrames += CHUNK;
                    // sound that was skipped to stay live is not "behind" for ever: after ten
                    // smooth seconds the count starts again
                    if (behindSeconds() < 1) behindSince = 0;
                    else if (behindSince == 0) behindSince = System.nanoTime();
                    else if (System.nanoTime() - behindSince > 10_000_000_000L) {
                        startNanos = System.nanoTime() - audioFrames * 1_000_000_000L / LiveAudio.RATE;
                        behindSince = 0;
                    }
                }
            } catch (IOException | InterruptedException e) {
                // FFmpeg ended; run() sees that
            }
        }

        private void sendVideo() {
            LivePicture picture = new LivePicture(settings.width, settings.height, camera);
            ByteBuffer bytes = ByteBuffer.allocateDirect(settings.width * settings.height * 4).order(ByteOrder.LITTLE_ENDIAN);
            try (SocketChannel out = videoServer.accept()) {
                out.setOption(StandardSocketOptions.SO_SNDBUF, 1 << 20);
                for (long k = 0; !ending; k++) {
                    while (!ending && audioFrames < k * LiveAudio.RATE / FPS) Thread.sleep(2);
                    // more than two pictures late (busy PC): repeat the last one, which costs
                    // little, until picture and sound are together again
                    boolean late = k > 0 && audioFrames - k * LiveAudio.RATE / FPS > 2L * LiveAudio.RATE / FPS;
                    if (!late) bytes.clear().asIntBuffer().put(picture.render()); // 0x00RRGGBB, low byte first = B,G,R,0
                    bytes.clear();
                    while (bytes.hasRemaining()) out.write(bytes);
                }
            } catch (IOException | InterruptedException e) {
                // FFmpeg ended; run() sees that
            }
        }

        private void readProgress() {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    if (!line.startsWith("frame=")) continue;
                    long f = Long.parseLong(line.substring(6).trim());
                    if (f > sentFrames) {
                        sentFrames = f;
                        lastProgress = System.currentTimeMillis();
                    }
                }
            } catch (IOException | NumberFormatException e) {
                // FFmpeg ended
            }
        }

        private void readLog() {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    synchronized (log) {
                        log.add(line);
                        if (log.size() > 40) log.remove();
                    }
                }
            } catch (IOException e) {
                // FFmpeg ended
            }
        }

        private String logText() {
            synchronized (log) { return String.join("\n", log); }
        }

        boolean encoderFailed() {
            return sentFrames == 0 && logText().matches("(?s).*(Error while opening encoder|Could not open encoder|Error initializing).*");
        }

        /** Why it ended, in words the user can act on. Never contains the key. */
        String explain() {
            String t = logText().toLowerCase(java.util.Locale.ROOT);
            if (settings.file != null) return tr("Deneme videosu hazırlanamadı.");
            if (t.contains("failed to resolve") || t.contains("network is unreachable") || t.contains("error number -138"))
                return tr("Sunucuya ulaşılamadı: internet bağlantını ve sunucu adresini kontrol et.");
            if (liveSince != 0) return tr("Bağlantı koptu ve yeniden kurulamadı.");
            return tr("Platform yayını kabul etmedi: yayın anahtarını ve sunucu adresini kontrol et (hesabın canlı yayına açık mı?).");
        }
    }
}

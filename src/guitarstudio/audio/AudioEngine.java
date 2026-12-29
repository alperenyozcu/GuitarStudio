package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.synthbot.jasiohost.AsioChannel;
import com.synthbot.jasiohost.AsioDriver;
import com.synthbot.jasiohost.AsioDriverListener;
import com.synthbot.jasiohost.AsioDriverState;

import guitarstudio.model.AudioData;
import guitarstudio.model.Clip;
import guitarstudio.model.Project;
import guitarstudio.model.Track;
import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.PluginTransport;

/**
 * Talks to the sound card: through an ASIO driver (ASIO4ALL, FL Studio ASIO, or your
 * interface's own driver), or through Windows' own audio for cards without ASIO
 * (see WindowsAudio; higher delay).
 *
 * Latency: the input buffer is copied straight to the output in the same callback, so the
 * only latency is what the driver itself reports (buffer size, set in the ASIO panel).
 * Nothing in this class adds extra buffering.
 *
 * Threads:
 *  - "asio-control": every driver call (load, start, stop, panel) runs here, one at a time,
 *    because ASIO drivers are COM objects and dislike being used from many threads.
 *  - the driver's own audio thread calls bufferSwitch(). It must never block or allocate.
 */
public final class AudioEngine implements AsioDriverListener {

    private final Project project;
    private final ExecutorService control = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "asio-control");
        t.setDaemon(true);
        return t;
    });

    // ---- driver state (written on the control thread) ----
    private AsioDriver driver;
    private WindowsAudio windows;            // set instead of driver for a Windows device
    private volatile String windowsCard;     // card name of the open Windows device
    private volatile String windowsOutput;   // chosen playback device name, null = the card's own
    private volatile int windowsBlock = 512; // buffer size for Windows devices (samples)
    private AsioChannel[] inputs = new AsioChannel[0];
    private AsioChannel outLeft, outRight;
    private volatile String driverName;
    private volatile int bufferSize;
    private volatile double sampleRate;
    private volatile int inputLatency, outputLatency;
    /** Status text "Çalışıyor" (in the program's language): connected and running. */
    private static final String RUNNING = tr("Çalışıyor");
    private volatile String status = tr("Bağlı değil");
    private volatile String[] inputNames = new String[0];
    private volatile String[] outputNames = new String[0];
    private volatile int outputPair = 0; // 0 = outputs 1-2, 1 = outputs 3-4, ...

    // ---- buffers (allocated on the control thread, used by the audio thread) ----
    private float[][] inBuf = new float[0][0];
    private float[] mixL = new float[0], mixR = new float[0];
    private float[] mono = new float[0], stL = new float[0], stR = new float[0];
    /** Clips recorded with their effects (Clip.wet): added after the plugins, not through them. */
    private float[] postL = new float[0], postR = new float[0];
    /** The sound after the plugins, for the wet recording. */
    private float[] wetL = new float[0], wetR = new float[0];
    private volatile float[] inputMeters = new float[0];

    // ---- transport ----
    private volatile boolean playing, recording;
    private volatile long position;          // playhead in samples
    private volatile long seekRequest = -1;  // set by the UI, applied by the audio thread
    private volatile long countInLeft;       // samples of count-in still to go
    private volatile long recordStart;       // timeline position where the take begins
    private volatile long recordCountIn;     // length of the count-in before the take (samples)
    private volatile RecordWriter[] writers = new RecordWriter[0];
    private int takeCounter;

    // ---- plugins ----
    private volatile long blockCount;            // +1 per processed buffer, see awaitBlocks()
    private volatile boolean nativePluginsBusy;  // the export is using the VST plugins right now

    private final Metronome metronome = new Metronome();
    private float masterSmooth = 1f;

    // tuner ("Akort" screen): every output muted, one input copied into a ring for pitch detection
    private volatile boolean outputMuted;
    private float muteSmooth = 1f;
    private volatile int tunerInput = -1;
    private final float[] tunerRing = new float[1 << 15];
    private volatile long tunerWritten; // samples written into tunerRing so far

    /** The master sound for the live stream and its recording. */
    private final guitarstudio.live.LiveTap liveTap = new guitarstudio.live.LiveTap();
    private float tapGain = 1f;

    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public AudioEngine(Project project) {
        this.project = project;
    }

    // =====================================================================
    // Driver management (all of it runs on the control thread)
    // =====================================================================

    /** Names of installed ASIO drivers, e.g. "ASIO4ALL v2". */
    public static List<String> driverNames() {
        try {
            return AsioDriver.getDriverNames();
        } catch (Throwable e) {
            return List.of();
        }
    }

    /**
     * A choice in the "Sürücü" list. id is "asio:<driver name>" or "windows:<card name>";
     * it is what gets saved in the preferences.
     */
    public record Device(String id, String label, boolean asio) {}

    /** ASIO drivers first (they have the lowest delay), then every Windows sound card. */
    public static List<Device> devices() {
        List<Device> list = new ArrayList<>();
        for (String n : driverNames()) list.add(new Device("asio:" + n, n + "   ·   ASIO", true));
        for (WindowsAudio.Card c : WindowsAudio.cards()) {
            String what = c.input() == null ? tr("yalnız çıkış") : c.output() == null ? tr("yalnız giriş") : "Windows";
            list.add(new Device("windows:" + c.name(), tr(c.name()) + "   ·   " + what, false)); // the id stays as is (saved)
        }
        return list;
    }

    /** Opens a device by its id (see Device). A plain name counts as an ASIO driver (older settings). */
    public Future<?> open(String id) {
        if (id.startsWith("windows:")) return openWindows(id.substring(8));
        String name = id.startsWith("asio:") ? id.substring(5) : id;
        return control.submit(() -> {
            closeNow();
            try {
                status = tr("Bağlanıyor: {0}", name);
                fire();
                driver = AsioDriver.getDriver(name);
                driver.addAsioDriverListener(this);
                driverName = name;
                setupBuffersAndStart();
            } catch (Throwable e) {
                status = tr("Bağlanamadı: {0}", e.getMessage());
                closeNow();
            }
            fire();
        });
    }

    private Future<?> openWindows(String card) {
        return control.submit(() -> {
            closeNow();
            windowsOutput = null;
            double rate = project.end() == 0 ? 48000 : project.sampleRate;
            startWindowsNow(card, rate);
            fire();
        });
    }

    /** Opens (or reopens) a Windows card at the given rate. Runs on the control thread. */
    private void startWindowsNow(String card, double rate) {
        stopWindowsNow();
        WindowsAudio.Card c = null;
        for (WindowsAudio.Card x : WindowsAudio.cards()) if (x.name().equals(card)) c = x;
        if (c == null) {
            status = tr("Aygıt bulunamadı: {0}", tr(card));
            return;
        }
        List<WindowsAudio.Endpoint> allOutputs = WindowsAudio.outputs();
        WindowsAudio.Endpoint out = c.output();
        String wanted = windowsOutput;
        if (wanted != null) for (WindowsAudio.Endpoint x : allOutputs) if (x.name().equals(wanted)) out = x;
        if (out == null && !allOutputs.isEmpty()) out = allOutputs.get(0);
        status = tr("Bağlanıyor: {0}", tr(card));
        fire();
        WindowsAudio w = new WindowsAudio(this, c.input(), out, (int) rate, windowsBlock);
        try {
            w.open();
            allocate(w.inputChannels(), windowsBlock, rate);
            w.begin();
        } catch (Exception e) {
            w.stop();
            status = tr("Bağlanamadı: {0}", e.getMessage());
            bufferSize = 0;
            return;
        }
        windows = w;
        windowsCard = card;
        driverName = card;
        if (project.end() == 0) project.sampleRate = (int) rate;
        inputNames = w.inputNames();
        List<String> outs = new ArrayList<>();
        for (WindowsAudio.Endpoint x : allOutputs) outs.add(x.name());
        outputNames = outs.toArray(new String[0]);
        windowsOutput = w.outputName();
        inputLatency = w.inputLatency();
        outputLatency = w.outputLatency();
        status = RUNNING;
    }

    private void stopWindowsNow() {
        if (windows != null) {
            stopTransport();
            windows.stop();
            windows = null;
        }
    }

    /** True while an ASIO driver (not a Windows device) is open. */
    public boolean isAsio() { return driver != null; }

    /** Buffer size used for Windows devices (ASIO drivers set theirs in their own panel). */
    public int windowsBlock() { return windowsBlock; }

    public Future<?> setWindowsBlock(int samples) {
        return control.submit(() -> {
            windowsBlock = samples;
            if (windows != null) startWindowsNow(windowsCard, sampleRate);
            fire();
        });
    }

    public Future<?> close() {
        return control.submit(() -> {
            closeNow();
            status = tr("Bağlı değil");
            fire();
        });
    }

    /** Opens the driver's own settings window (in ASIO4ALL this is where you set the buffer size). */
    public void openControlPanel() {
        openControlPanel(null);
    }

    /** Same; beforeOnDriverThread runs first on the thread that talks to the driver (see AsioPanelHost). */
    public void openControlPanel(Runnable beforeOnDriverThread) {
        control.submit(() -> {
            if (beforeOnDriverThread != null) beforeOnDriverThread.run();
            if (driver != null && driver.getCurrentState().ordinal() >= AsioDriverState.INITIALIZED.ordinal()) {
                driver.openControlPanel();
            }
        });
    }

    public Future<?> setSampleRate(double rate) {
        return control.submit(() -> {
            if (windows != null) {
                startWindowsNow(windowsCard, rate);
                fire();
                return;
            }
            if (driver == null) return;
            try {
                if (!driver.canSampleRate(rate)) {
                    status = tr("Sürücü {0} Hz desteklemiyor", (int) rate);
                } else {
                    restartNow(() -> driver.setSampleRate(rate));
                }
            } catch (Throwable e) {
                status = tr("Örnekleme hızı değiştirilemedi: {0}", e.getMessage());
            }
            fire();
        });
    }

    public Future<?> setOutputPair(int pair) {
        return control.submit(() -> {
            if (windows != null) {               // Windows: pair is the index of a playback device
                String[] outs = outputNames;
                if (pair >= 0 && pair < outs.length && !outs[pair].equals(windowsOutput)) {
                    windowsOutput = outs[pair];
                    startWindowsNow(windowsCard, sampleRate);
                }
                fire();
                return;
            }
            outputPair = pair;
            if (driver != null) restartNow(null);
            fire();
        });
    }

    public List<Double> supportedSampleRates() {
        List<Double> list = new ArrayList<>();
        try {
            return control.submit(() -> {
                for (double r : new double[]{44100, 48000, 88200, 96000}) {
                    if (windows != null || (driver != null && driver.canSampleRate(r))) list.add(r); // Windows converts any rate
                }
                return list;
            }).get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            return list;
        }
    }

    private void setupBuffersAndStart() {
        int nIn = driver.getNumChannelsInput();
        int nOut = driver.getNumChannelsOutput();
        if (nOut < 2) throw new IllegalStateException(tr("Sürücüde en az 2 çıkış kanalı olmalı"));

        inputs = new AsioChannel[nIn];
        String[] inNames = new String[nIn];
        Set<AsioChannel> active = new HashSet<>();
        for (int i = 0; i < nIn; i++) {
            inputs[i] = driver.getChannelInput(i);
            inNames[i] = cleanName(inputs[i].getChannelName());
            active.add(inputs[i]);
        }
        String[] outNames = new String[nOut];
        for (int i = 0; i < nOut; i++) outNames[i] = cleanName(driver.getChannelOutput(i).getChannelName());
        int pair = Math.min(outputPair, nOut / 2 - 1);
        outLeft = driver.getChannelOutput(pair * 2);
        outRight = driver.getChannelOutput(pair * 2 + 1);
        active.add(outLeft);
        active.add(outRight);

        bufferSize = driver.getBufferPreferredSize();
        sampleRate = driver.getSampleRate();

        // An empty project follows the driver; a project with recordings asks the driver for its rate.
        if (project.end() == 0) {
            project.sampleRate = (int) sampleRate;
        } else if ((int) sampleRate != project.sampleRate && driver.canSampleRate(project.sampleRate)) {
            driver.setSampleRate(project.sampleRate);
            sampleRate = driver.getSampleRate();
            bufferSize = driver.getBufferPreferredSize();
        }

        allocate(nIn, bufferSize, sampleRate);
        inputNames = inNames;
        outputNames = outNames;

        driver.createBuffers(active);
        inputLatency = driver.getLatencyInput();
        outputLatency = driver.getLatencyOutput();
        driver.start();
        status = RUNNING;
    }

    /** Allocates all buffers used by the audio thread. Also used by tests (no driver needed). */
    void allocate(int nIn, int n, double rate) {
        bufferSize = n;
        sampleRate = rate;
        inBuf = new float[nIn][n];
        mixL = new float[n];
        mixR = new float[n];
        mono = new float[n];
        stL = new float[n];
        stR = new float[n];
        postL = new float[n];
        postR = new float[n];
        wetL = new float[n];
        wetR = new float[n];
        inputMeters = new float[nIn];
        metronome.prepare(rate);
        for (Track t : project.tracks()) {
            for (Plugin p : t.plugins()) {
                if (p == null) continue;
                try {
                    p.prepare(rate, n);
                } catch (RuntimeException e) {
                    p.bypassed = true; // a broken plugin must not stop the sound card
                }
            }
        }
    }

    /** Stops the driver, optionally changes something, and starts it again with new buffers. */
    private void restartNow(Runnable change) {
        if (driver == null) return;
        stopTransport();
        try {
            driver.returnToState(AsioDriverState.INITIALIZED);
            if (change != null) change.run();
            setupBuffersAndStart();
        } catch (Throwable e) {
            status = tr("Sürücü yeniden başlatılamadı: {0}", e.getMessage());
        }
    }

    private void closeNow() {
        stopWindowsNow();
        windowsCard = null;
        stopTransport();
        if (driver != null) {
            try {
                driver.shutdownAndUnloadDriver();
            } catch (Throwable ignored) {
                // driver already gone
            }
        }
        driver = null;
        driverName = null;
        inputs = new AsioChannel[0];
        inputNames = new String[0];
        outputNames = new String[0];
        inputMeters = new float[0];
        bufferSize = 0;
    }

    /** Call when the program exits. */
    public void shutdown() {
        try {
            close().get();
        } catch (Exception ignored) {
            // exiting anyway
        }
        control.shutdownNow();
    }

    // =====================================================================
    // Driver callbacks
    // =====================================================================

    @Override
    public void bufferSwitch(long systemTime, long samplePosition, Set<AsioChannel> activeChannels) {
        for (int i = 0; i < inputs.length && i < inBuf.length; i++) inputs[i].read(inBuf[i]);
        processBlock();
        outLeft.write(mixL);
        outRight.write(mixR);
    }

    /**
     * Everything that happens in one ASIO buffer, without touching the driver:
     * reads inBuf, fills mixL/mixR. Kept separate so it can be tested without a sound card.
     */
    void processBlock() {
        final int n = bufferSize;
        final float[][] in = inBuf;
        final float[] meters = inputMeters;

        // 1) input meters
        for (int i = 0; i < in.length; i++) {
            float peak = peak(in[i], n);
            meters[i] = Math.max(peak, meters[i] * 0.9f);
        }

        // tuner: copy the chosen input into the ring (read by the tuner thread)
        int ti = tunerInput;
        if (ti >= 0 && ti < in.length) {
            float[] src = in[ti];
            float[] ring = tunerRing;
            long w = tunerWritten;
            for (int i = 0; i < n; i++) ring[(int) ((w + i) & (ring.length - 1))] = src[i];
            tunerWritten = w + n;
        }

        Arrays.fill(mixL, 0, n, 0f);
        Arrays.fill(mixR, 0, n, 0f);

        // 2) transport bookkeeping
        long seek = seekRequest;
        if (seek >= 0) {
            position = seek;
            seekRequest = -1;
            metronome.stop();
        }
        final boolean counting = playing && countInLeft > 0;
        final boolean rolling = playing && !counting;
        final boolean rec = recording && rolling;
        final long pos = position;
        PluginTransport.position = pos;
        PluginTransport.playing = rolling;
        PluginTransport.bpm = project.bpm;
        PluginTransport.beatsPerBar = project.beatsPerBar;

        // 3) every track: clips + live input -> volume/pan -> mix
        Track[] tracks = project.tracks();
        boolean anySolo = project.anySolo();
        RecordWriter[] ws = writers;
        for (Track t : tracks) {
            Arrays.fill(mono, 0, n, 0f);
            Arrays.fill(stL, 0, n, 0f);
            Arrays.fill(stR, 0, n, 0f);

            // this track's take, if it is being recorded; with writer.wet the effects are recorded too
            RecordWriter writer = null;
            if (rec && t.armed) for (RecordWriter w : ws) if (w.track == t) writer = w;
            boolean printing = writer != null && writer.wet != null;

            // while printing, older clips without effects stay out of the plugins: the wet take
            // must hold only what is played now
            boolean post = rolling && addClips(t, pos, n, printing);

            int ch = t.input;
            if (ch >= 0 && ch < in.length) {
                float[] src = in[ch];
                t.meterInput = meters[ch];
                if (t.armed && (t.monitor || printing)) {
                    for (int i = 0; i < n; i++) mono[i] += src[i]; // clean signal, untouched
                }
                if (writer != null) writer.push(src, n);
            } else {
                t.meterInput = 0;
            }

            runPlugins(t, n);

            if (printing) {
                // what came out of the tone (or the clean input when no plugin is on)
                for (int i = 0; i < n; i++) {
                    wetL[i] = mono[i] + stL[i];
                    wetR[i] = mono[i] + stR[i];
                }
                writer.wet.pushStereo(wetL, wetR, n);
                if (!t.monitor) { // recorded, but not heard
                    Arrays.fill(mono, 0, n, 0f);
                    Arrays.fill(stL, 0, n, 0f);
                    Arrays.fill(stR, 0, n, 0f);
                }
            }
            if (post) {
                for (int i = 0; i < n; i++) {
                    stL[i] += postL[i];
                    stR[i] += postR[i];
                }
            }

            boolean audible = !t.muted && (!anySolo || t.solo);
            float vol = t.volume.get() <= t.volume.min ? 0f : dbToGain(t.volume.get());
            float p = t.pan.get() / 100f; // -1 left .. +1 right, centre = unity on both sides
            float targetL = audible ? vol * Math.min(1f, 1f - p) : 0f;
            float targetR = audible ? vol * Math.min(1f, 1f + p) : 0f;

            float sl = t.smoothL, sr = t.smoothR, pkL = 0, pkR = 0;
            for (int i = 0; i < n; i++) {
                sl += (targetL - sl) * 0.003f;
                sr += (targetR - sr) * 0.003f;
                float l = (mono[i] + stL[i]) * sl;
                float r = (mono[i] + stR[i]) * sr;
                mixL[i] += l;
                mixR[i] += r;
                pkL = Math.max(pkL, Math.abs(l));
                pkR = Math.max(pkR, Math.abs(r));
            }
            t.smoothL = sl;
            t.smoothR = sr;
            t.meterL = Math.max(pkL, t.meterL * 0.9f);
            t.meterR = Math.max(pkR, t.meterR * 0.9f);
        }

        // 4) master volume and meters
        boolean masterOff = project.masterMuted;
        float mv = masterOff || project.masterVolume.get() <= project.masterVolume.min ? 0f : dbToGain(project.masterVolume.get());
        float ms = masterSmooth, mpL = 0, mpR = 0;
        for (int i = 0; i < n; i++) {
            ms += (mv - ms) * 0.003f;
            mixL[i] *= ms;
            mixR[i] *= ms;
            mpL = Math.max(mpL, Math.abs(mixL[i]));
            mpR = Math.max(mpR, Math.abs(mixR[i]));
        }
        masterSmooth = ms;
        project.masterMeterL = Math.max(mpL, project.masterMeterL * 0.9f);
        project.masterMeterR = Math.max(mpR, project.masterMeterR * 0.9f);

        // live stream: the mix without the metronome, silent while the tuner is open
        if (playing) liveTap.timeline(counting ? pos - countInLeft : pos);
        float tapTo = outputMuted ? 0f : 1f;
        liveTap.push(mixL, mixR, n, tapGain, tapTo, sampleRate);
        tapGain = tapTo;

        // 5) metronome (output only, after the meters so it does not show up there)
        if (!masterOff && (counting || (rolling && project.metronome))) {
            long t0 = counting ? pos - countInLeft : pos;
            metronome.mix(mixL, mixR, t0, n, project.samplesPerBeat(), project.beatsPerBar);
        }

        // tuner open: fade every output to silence (a short fade, so no click)
        float muteTarget = outputMuted ? 0f : 1f;
        if (muteTarget != 1f || muteSmooth != 1f) {
            float m = muteSmooth;
            for (int i = 0; i < n; i++) {
                m += (muteTarget - m) * 0.01f;
                mixL[i] *= m;
                mixR[i] *= m;
            }
            muteSmooth = Math.abs(m - muteTarget) < 1e-4f ? muteTarget : m;
        }

        // 6) hard limit to the legal range (the driver gets mixL/mixR after this)
        for (int i = 0; i < n; i++) {
            mixL[i] = Math.max(-1f, Math.min(1f, mixL[i]));
            mixR[i] = Math.max(-1f, Math.min(1f, mixR[i]));
        }

        // 7) advance time
        if (counting) {
            countInLeft = Math.max(0, countInLeft - n);
        } else if (rolling) {
            position = pos + n;
        }
        blockCount++;
    }

    /**
     * The track's effect slots, top to bottom. The signal is made stereo first (stL/stR),
     * because amp simulators like Guitar Rig output stereo.
     * Tracks without plugins skip this completely.
     */
    private void runPlugins(Track t, int n) {
        Plugin[] chain = t.plugins();
        boolean any = false;
        for (Plugin p : chain) {
            if (p != null && !p.bypassed && !(nativePluginsBusy && p.isNative())) { any = true; break; }
        }
        if (!any) return;
        for (int i = 0; i < n; i++) {
            stL[i] += mono[i];
            stR[i] += mono[i];
            mono[i] = 0f;
        }
        for (Plugin p : chain) {
            if (p == null || p.bypassed || (nativePluginsBusy && p.isNative())) continue;
            try {
                p.process(stL, stR, n);
            } catch (RuntimeException e) {
                p.bypassed = true;
            }
        }
        // a misbehaving plugin can output NaN or huge values: never send those to the speakers
        for (int i = 0; i < n; i++) {
            float l = stL[i], r = stR[i];
            stL[i] = Float.isNaN(l) ? 0f : Math.max(-8f, Math.min(8f, l));
            stR[i] = Float.isNaN(r) ? 0f : Math.max(-8f, Math.min(8f, r));
        }
    }

    /**
     * Waits until the audio thread has finished the buffer it may be working on, so a plugin
     * that was just removed from a slot is no longer in use. Returns at once when stopped.
     */
    public void awaitBlocks() {
        if (!isRunning() || testMode) return;
        long start = blockCount;
        long deadline = System.currentTimeMillis() + 500;
        while (blockCount < start + 2 && System.currentTimeMillis() < deadline) {
            try { Thread.sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }

    /** The export renders through the VST plugins: the live sound skips them meanwhile. */
    public void setNativePluginsBusy(boolean busy) {
        nativePluginsBusy = busy;
        if (busy) awaitBlocks();
    }

    /** Sample rate and block size a new plugin should be prepared with. */
    public double pluginSampleRate() { return isRunning() ? sampleRate : project.sampleRate; }

    public int pluginMaxBlock() { return isRunning() && bufferSize > 0 ? bufferSize : 2048; }

    /**
     * Adds the part of each clip that falls inside [pos, pos+n) to the track buffers:
     * clips with effects (Clip.wet) to postL/postR, the others to mono/stL/stR (they go through
     * the plugins). skipDry leaves the others out. Returns true when postL/postR were filled.
     */
    private boolean addClips(Track t, long pos, int n, boolean skipDry) {
        long end = pos + n;
        boolean post = false;
        for (Clip c : t.clips()) {
            if (c.end() <= pos || c.start >= end) continue;
            if (c.wet == null && skipDry) continue;
            long from = Math.max(pos, c.start), to = Math.min(end, c.end());
            int dst = (int) (from - pos);
            int src = c.offset + (int) (from - c.start);
            int len = (int) (to - from);
            int at = (int) (from - c.start); // inside the clip, for its volume and fades
            boolean shaped = c.shaped();
            if (c.wet != null) {
                if (!post) {
                    Arrays.fill(postL, 0, n, 0f);
                    Arrays.fill(postR, 0, n, 0f);
                    post = true;
                }
                float[][] w = c.sound().channels;
                float[] a = w[0], b = w.length > 1 ? w[1] : w[0];
                for (int i = 0; i < len; i++) {
                    float g = shaped ? c.gainAt(at + i) : 1f;
                    postL[dst + i] += a[src + i] * g;
                    postR[dst + i] += b[src + i] * g;
                }
                continue;
            }
            float[][] chs = c.sound().channels;
            if (chs.length == 1) {
                float[] a = chs[0];
                for (int i = 0; i < len; i++) mono[dst + i] += a[src + i] * (shaped ? c.gainAt(at + i) : 1f);
            } else {
                float[] a = chs[0], b = chs[1];
                for (int i = 0; i < len; i++) {
                    float g = shaped ? c.gainAt(at + i) : 1f;
                    stL[dst + i] += a[src + i] * g;
                    stR[dst + i] += b[src + i] * g;
                }
            }
        }
        return post;
    }

    @Override
    public void bufferSizeChanged(int newSize) {
        control.submit(() -> { restartNow(null); fire(); });
    }

    @Override
    public void latenciesChanged(int in, int out) {
        inputLatency = in;
        outputLatency = out;
        fire();
    }

    @Override
    public void resetRequest() {
        // e.g. the buffer size was changed in the ASIO4ALL panel: rebuild everything
        control.submit(() -> { restartNow(null); fire(); });
    }

    @Override
    public void resyncRequest() {}

    @Override
    public void sampleRateDidChange(double rate) {
        control.submit(() -> { restartNow(null); fire(); });
    }

    // =====================================================================
    // Transport (called from the UI thread)
    // =====================================================================

    public void play() {
        if (!isRunning()) return;
        countInLeft = 0;
        playing = true;
    }

    /**
     * Starts recording on every armed track. Raw input goes to project/audio/*.wav.
     * Returns an error message, or null when recording started.
     */
    public String record() {
        if (!isRunning()) return tr("Önce Aygıtlar ekranından ses kartına bağlan.");
        if (recording) return null;
        List<RecordWriter> list = new ArrayList<>();
        takeCounter++;
        try {
            for (Track t : project.tracks()) {
                if (!t.armed || t.input < 0) continue;
                String base = safeName(t.name) + "-" + System.currentTimeMillis() % 1000000 + "-" + takeCounter;
                File audio = new File(project.folder, "audio");
                RecordWriter w = new RecordWriter(t, t.input, new File(audio, base + ".wav"), project.sampleRate);
                list.add(w);
                // a track with plugins (a tone) also records what came out of them, so the take
                // keeps the sound it was played with (see Clip.wet)
                boolean anyPlugin = false;
                for (Plugin p : t.plugins()) if (p != null) anyPlugin = true;
                if (anyPlugin) w.wet = new RecordWriter(t, t.input, new File(audio, base + tr("-efekt") + ".wav"), project.sampleRate, 2);
            }
        } catch (IOException e) {
            for (RecordWriter w : list) {
                try { w.finish(); } catch (IOException ignored) { /* best effort */ }
                if (w.wet != null) try { w.wet.finish(); } catch (IOException ignored) { /* best effort */ }
            }
            return tr("Kayıt dosyası açılamadı: {0}", e.getMessage());
        }
        if (list.isEmpty()) return tr("Kayda hazır kanal yok. Kanalın \"K\" düğmesine bas.");

        long start = seekRequest >= 0 ? seekRequest : position;
        recordStart = start;
        writers = list.toArray(new RecordWriter[0]);
        countInLeft = project.countIn ? (long) (project.samplesPerBeat() * project.beatsPerBar) : 0;
        recordCountIn = countInLeft;
        recording = true;
        playing = true;
        return null;
    }

    /** Stops playback. If recording, returns the new clips (already placed on their tracks). */
    public List<String> stop() {
        boolean wasRecording = recording;
        recording = false;
        playing = false;
        countInLeft = 0;
        metronome.stop();
        if (!wasRecording) return List.of();
        return finishTakes();
    }

    private List<String> finishTakes() {
        RecordWriter[] ws = writers;
        writers = new RecordWriter[0];
        List<String> problems = new ArrayList<>();
        int latency = recordingLatency();
        for (RecordWriter w : ws) {
            try {
                AudioData data = w.finish();
                if (w.droppedSamples > 0) problems.add(tr("{0}: disk yetişemedi, {1} örnek kayboldu", w.track.name, w.droppedSamples));
                AudioData wet = null;
                if (w.wet != null) {
                    try {
                        wet = w.wet.finish();
                        if (w.wet.droppedSamples > 0) wet = null; // gaps: rather play the clean take through the tone
                    } catch (IOException e) {
                        problems.add(tr("{0} (efektli kayıt): {1}", w.track.name, e.getMessage()));
                    }
                }
                int len = data.length() - latency;
                if (len <= project.sampleRate / 20) continue; // shorter than 50 ms: ignore
                Clip clip = new Clip(data, recordStart, latency, len, tr("Kayıt {0}", w.track.clips().length + 1), wet);
                w.track.clearRange(clip.start, clip.end()); // new take replaces what was there
                w.track.addClip(clip);
            } catch (IOException e) {
                problems.add(w.track.name + ": " + e.getMessage());
            }
        }
        project.changed();
        return problems;
    }

    private void stopTransport() {
        if (recording) finishTakes();
        recording = false;
        playing = false;
    }

    public void seek(long samples) {
        seekRequest = Math.max(0, samples);
        if (!playing) position = Math.max(0, samples);
    }

    /**
     * How late recorded audio arrives compared to what you heard: input latency + output
     * latency reported by the driver, plus the manual correction from the Aygıtlar screen.
     * Recorded clips are shifted earlier by this amount so they line up with the playback.
     */
    public int recordingLatency() {
        int manual = (int) Math.round(project.latencyOffsetMs * project.sampleRate / 1000.0);
        return Math.max(0, inputLatency + outputLatency + manual);
    }

    // =====================================================================
    // Read-only state for the UI
    // =====================================================================

    public boolean isRunning() {
        return (driver != null || (windows != null && windows.isAlive()) || testMode) && bufferSize > 0 && status.equals(RUNNING);
    }

    // ---- test hooks (package-private): run the engine without a driver ----
    private boolean testMode;
    void startTestMode(int nIn, int n, double rate) { testMode = true; allocate(nIn, n, rate); status = RUNNING; }
    float[][] testInputs() { return inBuf; }

    // ---- buffers for WindowsAudio, which calls processBlock() itself ----
    float[][] inputBuffers() { return inBuf; }
    float[] outputLeft() { return mixL; }
    float[] outputRight() { return mixR; }
    float[] testLeft() { return mixL; }
    float[] testRight() { return mixR; }
    public boolean isPlaying() { return playing; }
    public boolean isRecording() { return recording; }
    public boolean isCountingIn() { return playing && countInLeft > 0; }

    /** Samples of count-in still to go (0 when not counting in). */
    public long countInLeft() { return isCountingIn() ? countInLeft : 0; }
    public long position() { long s = seekRequest; return s >= 0 ? s : position; }
    public long recordStart() { return recordStart; }
    /** The takes being recorded now (for the live waveform), empty when not recording. */
    public RecordWriter[] recordWriters() { return writers; }
    /** Count-in length of the take that is being recorded, in samples. */
    public long countInSamples() { return recordCountIn; }
    public String status() { return status; }
    public String driverName() { return driverName; }
    public int bufferSize() { return bufferSize; }
    public double sampleRate() { return sampleRate; }
    public int inputLatency() { return inputLatency; }
    public int outputLatency() { return outputLatency; }
    public String[] inputNames() { return inputNames; }

    /** Silences every output (the "Akort" screen); recording and meters go on. */
    public void setOutputMuted(boolean on) { outputMuted = on; }

    public boolean isOutputMuted() { return outputMuted; }

    /** Input channel the tuner listens to, -1 = none. */
    public void setTunerInput(int channel) { tunerInput = channel; }

    /**
     * Copies the newest dst.length samples of the tuner input into dst.
     * Returns the total number written so far (unchanged = no new sound).
     */
    public long readTuner(float[] dst) {
        float[] ring = tunerRing;
        long w = tunerWritten;
        int n = Math.min(dst.length, ring.length);
        for (int i = 0; i < n; i++) {
            long k = w - n + i;
            dst[i] = k < 0 ? 0f : ring[(int) (k & (ring.length - 1))];
        }
        return w;
    }
    public guitarstudio.live.LiveTap liveTap() { return liveTap; }
    public String[] outputNames() { return outputNames; }
    public int outputPair() {
        if (windows != null) return Math.max(0, java.util.Arrays.asList(outputNames).indexOf(windowsOutput));
        return outputPair;
    }
    public float inputMeter(int ch) { float[] m = inputMeters; return ch >= 0 && ch < m.length ? m[ch] : 0f; }
    public Metronome metronome() { return metronome; }

    /** Called (on a background thread) whenever driver state changes. */
    public void onChange(Runnable r) { listeners.add(r); }

    private void fire() { for (Runnable r : listeners) r.run(); }

    // ---- helpers ----

    private static float peak(float[] a, int n) {
        float p = 0;
        for (int i = 0; i < n; i++) p = Math.max(p, Math.abs(a[i]));
        return p;
    }

    /** Some drivers (ASIO4ALL with Bluetooth devices) return names like "Hands-Free%0\n;(WRX08) 1". */
    static String cleanName(String s) {
        if (s == null) return "";
        return s.replace("%0", "").replaceAll("[\\s;]+", " ").trim();
    }

    /** True when the driver runs at a rate that points to a Bluetooth headset or phone mode. */
    public boolean lowQualityDevice() { return isRunning() && sampleRate < 44100; }

    public static float dbToGain(float db) { return (float) Math.pow(10.0, db / 20.0); }

    public static String safeName(String s) {
        String t = s.toLowerCase(java.util.Locale.forLanguageTag("tr"))
                .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i')
                .replace('ö', 'o').replace('ş', 's').replace('ü', 'u');
        t = t.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return t.isEmpty() ? tr("kanal") : t;
    }
}

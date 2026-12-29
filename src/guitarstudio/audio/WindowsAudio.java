package guitarstudio.audio;

import static guitarstudio.i18n.Lang.tr;

import static guitarstudio.media.Com.call;
import static guitarstudio.media.Com.check;
import static guitarstudio.media.Com.release;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Any sound card through WASAPI, Windows' own modern audio interface, for devices without an
 * ASIO driver: the computer's built-in sound, USB headsets, HDMI...
 *
 * Shared mode: other programs keep playing sound at the same time, and Windows converts the
 * sample rate and format for us (AUTOCONVERTPCM). The delay is about one Windows audio period
 * (10 ms) for the input plus the output buffer, typically 20-30 ms in total. ASIO is still
 * lower, so the ASIO entries stay the better choice for playing guitar through the computer.
 *
 * One thread ("windows-audio", registered as "Pro Audio" with Windows' scheduler) waits for
 * the output device to ask for sound, then for every block that fits: takes one block of
 * input from a small FIFO, lets the engine process it (the same processBlock() that the ASIO
 * driver calls) and writes the block to the output.
 *
 * The COM interfaces and their vtable positions come from mmdeviceapi.h and audioclient.h.
 */
final class WindowsAudio {

    /** One input or output device as Windows lists it. */
    record Endpoint(String id, String name) {}

    /**
     * One sound card. Windows lists input and output separately, e.g. "Mikrofon (USB Audio
     * CODEC)" and "Hoparlör (USB Audio CODEC)": they are joined by the name in brackets.
     * input or output can be null (e.g. a monitor's HDMI sound has no input).
     */
    record Card(String name, Endpoint input, Endpoint output) {}

    static final String DEFAULT_CARD = "Varsayılan Windows aygıtları"; // also the saved id: shown through tr()

    // ---- COM ----
    private interface Ole extends Library {
        Ole INSTANCE = Native.load("ole32", Ole.class);
        int CoCreateInstance(GUID clsid, Pointer outer, int context, GUID iid, PointerByReference out);
        int PropVariantClear(Pointer variant);
    }

    private interface Avrt extends Library {
        Avrt INSTANCE = Native.load("avrt", Avrt.class);
        Pointer AvSetMmThreadCharacteristicsW(WString task, IntByReference index);
        boolean AvRevertMmThreadCharacteristics(Pointer handle);
    }

    private static final GUID CLSID_MMDeviceEnumerator = new GUID("{BCDE0395-E52F-467C-8E3D-C4579291692E}");
    private static final GUID IID_IMMDeviceEnumerator = new GUID("{A95664D2-9614-4F35-A746-DE8DB63617E6}");
    private static final GUID IID_IAudioClient = new GUID("{1CB9AD4C-DBFA-4c32-B178-C2F568A703B2}");
    private static final GUID IID_IAudioRenderClient = new GUID("{F294ACFC-3146-4483-A7BF-ADDCA7C260E2}");
    private static final GUID IID_IAudioCaptureClient = new GUID("{C8ADBD64-E71E-48a0-A4DE-185C395CD317}");
    private static final GUID FLOAT_SUBTYPE = new GUID("{00000003-0000-0010-8000-00aa00389b71}");
    private static final GUID PKEY_DEVICE_FRIENDLY_NAME = new GUID("{a45c254e-df1c-4efd-8020-67d146a850e0}");

    private static final int CLSCTX_ALL = 0x17;
    private static final int RENDER = 0, CAPTURE = 1, ROLE_CONSOLE = 0, DEVICE_STATE_ACTIVE = 1;
    // IMMDeviceEnumerator / IMMDeviceCollection / IMMDevice / IPropertyStore
    private static final int ENUM_ENDPOINTS = 3, ENUM_DEFAULT = 4, ENUM_GET_DEVICE = 5;
    private static final int COLLECTION_COUNT = 3, COLLECTION_ITEM = 4;
    private static final int DEVICE_ACTIVATE = 3, DEVICE_OPEN_PROPERTIES = 4, DEVICE_GET_ID = 5;
    private static final int PROPERTIES_GET_VALUE = 5;
    // IAudioClient
    private static final int CLIENT_INITIALIZE = 3, CLIENT_BUFFER_SIZE = 4, CLIENT_PADDING = 6, CLIENT_MIX_FORMAT = 8;
    private static final int CLIENT_DEVICE_PERIOD = 9, CLIENT_START = 10, CLIENT_STOP = 11, CLIENT_SET_EVENT = 13, CLIENT_GET_SERVICE = 14;
    // IAudioRenderClient / IAudioCaptureClient
    private static final int RENDER_GET_BUFFER = 3, RENDER_RELEASE_BUFFER = 4;
    private static final int CAPTURE_GET_BUFFER = 3, CAPTURE_RELEASE_BUFFER = 4, CAPTURE_NEXT_PACKET = 5;
    private static final int FLAGS_EVENT = 0x00040000, FLAGS_AUTOCONVERT = 0x80000000, FLAGS_SRC_QUALITY = 0x08000000;
    private static final int BUFFER_FLAG_SILENT = 0x2;

    // ---- this device ----
    private final AudioEngine engine;
    private final Endpoint input, output;
    private final int rate, block;
    private Pointer outClient, renderClient, inClient, captureClient;
    private WinNT.HANDLE event;
    private int outBufferFrames, periodFrames, inChannels;
    private float[][] fifo;          // input samples waiting for the engine, one ring per channel
    private int fifoRead, fifoWrite; // ring positions (fifoWrite - fifoRead = frames waiting)
    private Thread thread;
    private volatile boolean running;
    private volatile String error;

    WindowsAudio(AudioEngine engine, Endpoint input, Endpoint output, int rate, int block) {
        this.engine = engine;
        this.input = input;
        this.output = output;
        this.rate = rate;
        this.block = block;
    }

    // ---------------------------------------------------------------
    // device lists
    // ---------------------------------------------------------------

    /** Sound cards with their input and output, Windows' default devices first. */
    static List<Card> cards() {
        Map<String, Endpoint[]> map = new LinkedHashMap<>();
        List<Endpoint> ins = endpoints(CAPTURE), outs = endpoints(RENDER);
        Endpoint defIn = defaultEndpoint(CAPTURE), defOut = defaultEndpoint(RENDER);
        if (defIn != null || defOut != null) map.put(DEFAULT_CARD, new Endpoint[]{defIn, defOut});
        for (Endpoint e : ins) map.computeIfAbsent(cardName(e.name()), k -> new Endpoint[2])[0] = e;
        for (Endpoint e : outs) {
            Endpoint[] pair = map.computeIfAbsent(cardName(e.name()), k -> new Endpoint[2]);
            if (pair[1] == null) pair[1] = e;
        }
        List<Card> list = new ArrayList<>();
        for (Map.Entry<String, Endpoint[]> e : map.entrySet()) list.add(new Card(e.getKey(), e.getValue()[0], e.getValue()[1]));
        return list;
    }

    /** Every playback device, for the "Çıkış" choice. */
    static List<Endpoint> outputs() { return endpoints(RENDER); }

    /** "Mikrofon (Realtek(R) Audio)" -> "Realtek(R) Audio". */
    static String cardName(String device) {
        int a = device.indexOf('('), b = device.lastIndexOf(')');
        if (a >= 0 && b > a) return device.substring(a + 1, b).trim();
        return device.trim();
    }

    private static List<Endpoint> endpoints(int flow) {
        List<Endpoint> list = new ArrayList<>();
        Pointer enumerator = null, collection = null;
        try {
            enumerator = enumerator();
            PointerByReference ref = new PointerByReference();
            check(call(enumerator, ENUM_ENDPOINTS, flow, DEVICE_STATE_ACTIVE, ref), "EnumAudioEndpoints");
            collection = ref.getValue();
            IntByReference count = new IntByReference();
            check(call(collection, COLLECTION_COUNT, count), "GetCount");
            for (int i = 0; i < count.getValue(); i++) {
                if (call(collection, COLLECTION_ITEM, i, ref) < 0) continue;
                Pointer device = ref.getValue();
                try {
                    list.add(describe(device));
                } finally {
                    release(device);
                }
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            // no WASAPI: an empty list
        } finally {
            release(collection);
            release(enumerator);
        }
        return list;
    }

    private static Endpoint defaultEndpoint(int flow) {
        Pointer enumerator = null;
        try {
            enumerator = enumerator();
            PointerByReference ref = new PointerByReference();
            if (call(enumerator, ENUM_DEFAULT, flow, ROLE_CONSOLE, ref) < 0) return null;
            Pointer device = ref.getValue();
            try {
                return describe(device);
            } finally {
                release(device);
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            return null;
        } finally {
            release(enumerator);
        }
    }

    private static Pointer enumerator() throws IOException {
        Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED);
        PointerByReference ref = new PointerByReference();
        check(Ole.INSTANCE.CoCreateInstance(CLSID_MMDeviceEnumerator, null, CLSCTX_ALL, IID_IMMDeviceEnumerator, ref), tr("Ses aygıtları listelenemedi"));
        return ref.getValue();
    }

    /** Id and friendly name ("Mikrofon (USB Audio CODEC)") of a device. */
    private static Endpoint describe(Pointer device) throws IOException {
        PointerByReference ref = new PointerByReference();
        check(call(device, DEVICE_GET_ID, ref), "GetId");
        String id = ref.getValue().getWideString(0);
        Ole32.INSTANCE.CoTaskMemFree(ref.getValue());
        String name = id;
        if (call(device, DEVICE_OPEN_PROPERTIES, 0, ref) >= 0) {
            Pointer store = ref.getValue();
            Memory key = new Memory(20);                     // PROPERTYKEY: GUID + property number
            key.write(0, bytes(PKEY_DEVICE_FRIENDLY_NAME), 0, 16);
            key.setInt(16, 14);
            Memory variant = new Memory(24);                 // PROPVARIANT: type at 0, value at 8
            variant.clear();
            if (call(store, PROPERTIES_GET_VALUE, key, variant) >= 0 && variant.getShort(0) == 31) { // VT_LPWSTR
                name = variant.getPointer(8).getWideString(0);
            }
            Ole.INSTANCE.PropVariantClear(variant);
            release(store);
        }
        return new Endpoint(id, name.trim());
    }

    // ---------------------------------------------------------------
    // opening and running
    // ---------------------------------------------------------------

    /** Opens the devices (nothing plays yet); throws with a Turkish message when that fails. */
    void open() throws IOException {
        if (output == null) throw new IOException(tr("Bu aygıtın çıkışı yok"));
        Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED);
        event = Kernel32.INSTANCE.CreateEvent(null, false, false, null);
        try {
            // output: our block must fit twice, and at least 20 ms so Windows never runs dry
            long duration = Math.max(200_000L, 2L * block * 10_000_000L / rate);
            outClient = activate(output.id());
            check(call(outClient, CLIENT_INITIALIZE, 0, FLAGS_EVENT | FLAGS_AUTOCONVERT | FLAGS_SRC_QUALITY, duration, 0L, format(2), Pointer.NULL),
                    tr("Çıkış açılamadı ({0})", output.name()));
            IntByReference frames = new IntByReference();
            check(call(outClient, CLIENT_BUFFER_SIZE, frames), "GetBufferSize");
            outBufferFrames = frames.getValue();
            check(call(outClient, CLIENT_SET_EVENT, event), "SetEventHandle");
            PointerByReference ref = new PointerByReference();
            check(call(outClient, CLIENT_GET_SERVICE, IID_IAudioRenderClient, ref), "IAudioRenderClient");
            renderClient = ref.getValue();
            LongByReference period = new LongByReference(), min = new LongByReference();
            periodFrames = call(outClient, CLIENT_DEVICE_PERIOD, period, min) >= 0 ? (int) (period.getValue() * rate / 10_000_000L) : rate / 100;

            if (input != null) {
                inClient = activate(input.id());
                inChannels = Math.min(2, Math.max(1, mixChannels(inClient)));
                check(call(inClient, CLIENT_INITIALIZE, 0, FLAGS_AUTOCONVERT | FLAGS_SRC_QUALITY, duration, 0L, format(inChannels), Pointer.NULL),
                        tr("Giriş açılamadı ({0})", input.name()));
                check(call(inClient, CLIENT_GET_SERVICE, IID_IAudioCaptureClient, ref), "IAudioCaptureClient");
                captureClient = ref.getValue();
                fifo = new float[inChannels][Math.max(rate, 8 * block)]; // up to one second waiting
            }
        } catch (IOException | RuntimeException e) {
            closeDevices();
            throw e instanceof IOException io ? io : new IOException(e.getMessage(), e);
        }
    }

    /** Starts the sound. The engine's buffers must be allocated for inputChannels() by now. */
    void begin() {
        running = true;
        thread = new Thread(this::loop, "windows-audio");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        running = false;
        if (thread != null) {
            try {
                thread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        closeDevices();
    }

    private void closeDevices() {
        if (outClient != null) call(outClient, CLIENT_STOP);
        if (inClient != null) call(inClient, CLIENT_STOP);
        release(renderClient);
        release(captureClient);
        release(outClient);
        release(inClient);
        renderClient = captureClient = outClient = inClient = null;
        if (event != null) Kernel32.INSTANCE.CloseHandle(event);
        event = null;
    }

    private static Pointer activate(String id) throws IOException {
        Pointer enumerator = enumerator(), device = null;
        try {
            PointerByReference ref = new PointerByReference();
            check(call(enumerator, ENUM_GET_DEVICE, new WString(id), ref), tr("Aygıt bulunamadı"));
            device = ref.getValue();
            check(call(device, DEVICE_ACTIVATE, IID_IAudioClient, CLSCTX_ALL, Pointer.NULL, ref), tr("Aygıt açılamadı"));
            return ref.getValue();
        } finally {
            release(device);
            release(enumerator);
        }
    }

    private static int mixChannels(Pointer client) {
        PointerByReference ref = new PointerByReference();
        if (call(client, CLIENT_MIX_FORMAT, ref) < 0) return 2;
        int ch = ref.getValue().getShort(2);
        Ole32.INSTANCE.CoTaskMemFree(ref.getValue());
        return ch;
    }

    /** WAVEFORMATEXTENSIBLE for 32-bit float at our rate; Windows converts from the device's own format. */
    private Memory format(int channels) {
        Memory f = new Memory(40);
        f.clear();
        f.setShort(0, (short) 0xFFFE);                 // WAVE_FORMAT_EXTENSIBLE
        f.setShort(2, (short) channels);
        f.setInt(4, rate);
        f.setInt(8, rate * channels * 4);
        f.setShort(12, (short) (channels * 4));
        f.setShort(14, (short) 32);
        f.setShort(16, (short) 22);                    // size of the extension below
        f.setShort(18, (short) 32);                    // valid bits
        f.setInt(20, channels == 1 ? 0x4 : 0x3);       // speaker positions: centre, or front left + right
        f.write(24, bytes(FLOAT_SUBTYPE), 0, 16);
        return f;
    }

    private void loop() {
        IntByReference task = new IntByReference();
        Pointer mmcss = null;
        try {
            Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED);
            mmcss = Avrt.INSTANCE.AvSetMmThreadCharacteristicsW(new WString("Pro Audio"), task);
        } catch (LinkageError | RuntimeException ignored) {
            // runs without the priority boost
        }
        IntByReference padding = new IntByReference(), frames = new IntByReference(), flags = new IntByReference();
        LongByReference pos = new LongByReference(), qpc = new LongByReference();
        PointerByReference data = new PointerByReference();
        try {
            // start with silence so the first periods do not run dry
            check(call(renderClient, RENDER_GET_BUFFER, outBufferFrames, data), "GetBuffer");
            check(call(renderClient, RENDER_RELEASE_BUFFER, outBufferFrames, BUFFER_FLAG_SILENT), "ReleaseBuffer");
            if (inClient != null) check(call(inClient, CLIENT_START), tr("Giriş başlatılamadı"));
            check(call(outClient, CLIENT_START), tr("Çıkış başlatılamadı"));
            while (running) {
                Kernel32.INSTANCE.WaitForSingleObject(event, 200);
                if (captureClient != null) readInput(frames, flags, pos, qpc, data);
                check(call(outClient, CLIENT_PADDING, padding), "GetCurrentPadding");
                int free = outBufferFrames - padding.getValue();
                while (free >= block && running) {
                    takeInputBlock();
                    engine.processBlock();
                    check(call(renderClient, RENDER_GET_BUFFER, block, data), "GetBuffer");
                    Pointer out = data.getValue();
                    float[] l = engine.outputLeft(), r = engine.outputRight();
                    for (int i = 0; i < block; i++) {
                        out.setFloat(8L * i, l[i]);
                        out.setFloat(8L * i + 4, r[i]);
                    }
                    check(call(renderClient, RENDER_RELEASE_BUFFER, block, 0), "ReleaseBuffer");
                    free -= block;
                }
            }
        } catch (IOException | RuntimeException e) {
            error = e.getMessage();
            running = false;
        } finally {
            if (mmcss != null) Avrt.INSTANCE.AvRevertMmThreadCharacteristics(mmcss);
        }
    }

    /** Moves every waiting input packet into the FIFO. */
    private void readInput(IntByReference frames, IntByReference flags, LongByReference pos, LongByReference qpc, PointerByReference data) throws IOException {
        IntByReference next = new IntByReference();
        int size = fifo[0].length;
        while (call(captureClient, CAPTURE_NEXT_PACKET, next) >= 0 && next.getValue() > 0) {
            check(call(captureClient, CAPTURE_GET_BUFFER, data, frames, flags, pos, qpc), tr("Giriş okunamadı"));
            int n = frames.getValue();
            boolean silent = (flags.getValue() & BUFFER_FLAG_SILENT) != 0;
            Pointer p = data.getValue();
            for (int i = 0; i < n; i++) {
                int w = (fifoWrite + i) % size;
                for (int c = 0; c < inChannels; c++) fifo[c][w] = silent ? 0f : p.getFloat(4L * (i * inChannels + c));
            }
            fifoWrite += n;
            call(captureClient, CAPTURE_RELEASE_BUFFER, n);
            if (fifoWrite - fifoRead > size) fifoRead = fifoWrite - size; // overflow: keep the newest
        }
    }

    /**
     * Gives the engine one block of input. Input and output run on separate clocks: if input
     * piled up (more than two blocks plus a period), the oldest is dropped so the delay stays
     * small; if there is not enough, the missing part is silence.
     */
    private void takeInputBlock() {
        float[][] inBuf = engine.inputBuffers();
        if (fifo == null) return;
        int size = fifo[0].length;
        int waiting = fifoWrite - fifoRead;
        int limit = 2 * block + periodFrames;
        if (waiting > limit) {
            fifoRead += waiting - limit;
            waiting = limit;
        }
        int n = Math.min(block, waiting);
        for (int c = 0; c < inBuf.length && c < inChannels; c++) {
            float[] dst = inBuf[c], src = fifo[c];
            for (int i = 0; i < n; i++) dst[i] = src[(fifoRead + i) % size];
            for (int i = n; i < block; i++) dst[i] = 0f;
        }
        fifoRead += n;
    }

    /** A GUID as Windows keeps it in memory (the first three parts little-endian). */
    private static byte[] bytes(GUID g) {
        g.write();
        return g.getPointer().getByteArray(0, 16);
    }

    // ---------------------------------------------------------------
    // what the engine shows
    // ---------------------------------------------------------------

    int inputChannels() { return inChannels; }

    String[] inputNames() {
        if (input == null || inChannels == 0) return new String[0];
        if (inChannels == 1) return new String[]{input.name()};
        return new String[]{tr("{0} · sol", input.name()), tr("{0} · sağ", input.name())};
    }

    /** Samples between the sound card and the engine: one Windows period plus the FIFO. */
    int inputLatency() { return input == null ? 0 : periodFrames + block; }

    /** Samples between the engine and the speakers: the output buffer. */
    int outputLatency() { return outBufferFrames; }

    String outputName() { return output == null ? "" : output.name(); }

    String error() { return error; }

    boolean isAlive() { return running; }
}

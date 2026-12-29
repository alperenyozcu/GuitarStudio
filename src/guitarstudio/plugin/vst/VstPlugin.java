package guitarstudio.plugin.vst;

import static guitarstudio.i18n.Lang.tr;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.jna.Callback;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;

import guitarstudio.plugin.Plugin;
import guitarstudio.plugin.PluginTransport;

/**
 * A 64-bit VST2 plugin (a .dll such as "Guitar Rig 5.dll" or "BIAS FX 2_x64.dll") running
 * inside GuitarStudio, called through JNA. No C++ code is needed.
 *
 * How VST2 works, in short: the DLL exports "VSTPluginMain". We call it with a pointer to our
 * {@link #HOST_CALLBACK} and get back an "AEffect" struct. That struct holds function pointers:
 * dispatcher (every command), processReplacing (the audio), getParameter/setParameter.
 * The offsets below are the 64-bit layout of that struct from the VST2 SDK.
 */
public final class VstPlugin extends Plugin {

    // ---- AEffect field offsets (64-bit) ----
    private static final int OFF_MAGIC = 0, OFF_DISPATCHER = 8, OFF_SET_PARAM = 24, OFF_GET_PARAM = 32;
    private static final int OFF_NUM_PARAMS = 44, OFF_NUM_INPUTS = 48, OFF_NUM_OUTPUTS = 52, OFF_FLAGS = 56;
    private static final int OFF_UNIQUE_ID = 112, OFF_PROCESS_REPLACING = 120;
    private static final int MAGIC = 0x56737450; // "VstP"

    // ---- flags ----
    private static final int FLAG_HAS_EDITOR = 1, FLAG_CAN_REPLACING = 1 << 4, FLAG_PROGRAM_CHUNKS = 1 << 5, FLAG_IS_SYNTH = 1 << 8;

    // ---- dispatcher opcodes (effXxx in the SDK) ----
    private static final int EFF_OPEN = 0, EFF_CLOSE = 1, EFF_SET_SAMPLE_RATE = 10, EFF_SET_BLOCK_SIZE = 11;
    private static final int EFF_MAINS_CHANGED = 12, EFF_EDIT_GET_RECT = 13, EFF_EDIT_OPEN = 14, EFF_EDIT_CLOSE = 15;
    private static final int EFF_EDIT_IDLE = 19, EFF_GET_CHUNK = 23, EFF_SET_CHUNK = 24, EFF_GET_EFFECT_NAME = 45;
    private static final int EFF_START_PROCESS = 71, EFF_STOP_PROCESS = 72;

    // ---- host callback opcodes (audioMasterXxx in the SDK) ----
    private static final int AM_VERSION = 1, AM_CURRENT_ID = 2, AM_GET_TIME = 7, AM_SIZE_WINDOW = 15;
    private static final int AM_GET_SAMPLE_RATE = 16, AM_GET_BLOCK_SIZE = 17, AM_GET_PROCESS_LEVEL = 23;
    private static final int AM_GET_AUTOMATION_STATE = 24, AM_GET_VENDOR = 32, AM_GET_PRODUCT = 33;
    private static final int AM_GET_VENDOR_VERSION = 34, AM_CAN_DO = 37, AM_GET_LANGUAGE = 38;
    private static final int AM_UPDATE_DISPLAY = 42, AM_BEGIN_EDIT = 43, AM_END_EDIT = 44;

    // ---- editor window ----
    private static final String WINDOW_CLASS = "GuitarStudioPluginWindow";
    private static final int WS_CAPTION = 0x00C00000, WS_SYSMENU = 0x00080000, WS_MINIMIZEBOX = 0x00020000;
    private static final int WINDOW_STYLE = WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
    private static final int WM_CLOSE = 0x0010, SW_SHOW = 5, SW_RESTORE = 9, CW_USEDEFAULT = 0x80000000;
    private static final int SWP_NOMOVE = 0x2, SWP_NOZORDER = 0x4, SWP_NOACTIVATE = 0x10;

    /** The function every plugin calls to talk to us. Signature: intptr_t (AEffect*, int, int, intptr_t, void*, float). */
    public interface HostCallback extends Callback {
        long callback(Pointer effect, int opcode, int index, long value, Pointer ptr, float opt);
    }

    private static final Map<Long, VstPlugin> BY_EFFECT = new ConcurrentHashMap<>();
    private static final Map<Long, VstPlugin> BY_WINDOW = new ConcurrentHashMap<>();
    private static volatile VstPlugin loading; // the plugin whose VSTPluginMain is running right now
    private static boolean windowClassRegistered;

    // Kept in static fields so the garbage collector never frees them while native code holds them.
    /*
     * Every plugin DLL stays loaded until the program ends. JNA unloads a NativeLibrary
     * (FreeLibrary) once the garbage collector finds no reference to it, and a plugin
     * DLL that is unloaded while its threads still run crashes the whole program
     * (Guitar Rig 5 did exactly that a while after loading, during playback).
     */
    private static final List<NativeLibrary> LOADED_LIBRARIES = new CopyOnWriteArrayList<>();

    private static final HostCallback HOST_CALLBACK = VstPlugin::hostCallback;
    private static final WinUser.WindowProc WINDOW_PROC = VstPlugin::windowProc;

    private final File file;
    private String name;
    private Pointer effect;
    private Function dispatcher, processReplacing, getParameter, setParameter;
    private int numInputs, numOutputs, numParams, flags, uniqueId;
    private boolean running;

    // native audio buffers: float** inputs / outputs
    private Memory inPtrs, outPtrs;
    private Memory[] inBufs = new Memory[0], outBufs = new Memory[0];
    private int nativeBlock;
    private final Object[] processArgs = new Object[4];
    private final Memory timeInfo = new Memory(128);

    private WinDef.HWND window;

    private VstPlugin(File file) {
        this.file = file;
        this.name = file.getName().replaceFirst("(?i)\\.dll$", "");
    }

    /**
     * Loads the DLL and starts the plugin (on the vst-ui thread). Throws with a Turkish
     * message when the file is not a usable effect.
     */
    public static VstPlugin load(File file, double sampleRate, int maxBlock) throws Exception {
        VstPlugin p = new VstPlugin(file);
        VstThread.INSTANCE.call(() -> { p.open(sampleRate, maxBlock); return null; }, 60_000);
        return p;
    }

    private void open(double sampleRate, int maxBlock) {
        anyLoaded = true;
        NativeLibrary lib = NativeLibrary.getInstance(file.getAbsolutePath());
        if (!LOADED_LIBRARIES.contains(lib)) LOADED_LIBRARIES.add(lib); // see LOADED_LIBRARIES
        Function main;
        try {
            main = lib.getFunction("VSTPluginMain");
        } catch (UnsatisfiedLinkError e) {
            main = lib.getFunction("main");
        }
        loading = this;
        try {
            effect = main.invokePointer(new Object[]{HOST_CALLBACK});
        } finally {
            loading = null;
        }
        if (effect == null || effect.getInt(OFF_MAGIC) != MAGIC) throw new IllegalStateException(tr("Bu dosya bir VST2 plugini değil: {0}", file.getName()));
        BY_EFFECT.put(Pointer.nativeValue(effect), this);

        dispatcher = Function.getFunction(effect.getPointer(OFF_DISPATCHER));
        getParameter = Function.getFunction(effect.getPointer(OFF_GET_PARAM));
        setParameter = Function.getFunction(effect.getPointer(OFF_SET_PARAM));
        numParams = effect.getInt(OFF_NUM_PARAMS);
        numInputs = effect.getInt(OFF_NUM_INPUTS);
        numOutputs = effect.getInt(OFF_NUM_OUTPUTS);
        flags = effect.getInt(OFF_FLAGS);
        uniqueId = effect.getInt(OFF_UNIQUE_ID);

        dispatch(EFF_OPEN, 0, 0, null, 0);
        Memory text = new Memory(256);
        text.clear();
        dispatch(EFF_GET_EFFECT_NAME, 0, 0, text, 0);
        String n = text.getString(0, "UTF-8").trim();
        if (!n.isEmpty()) name = n;

        if ((flags & FLAG_IS_SYNTH) != 0) {
            closeNow();
            throw new IllegalStateException(tr("{0} bir enstrüman (synth), efekt değil.", name));
        }
        if ((flags & FLAG_CAN_REPLACING) == 0 || numOutputs < 1) {
            closeNow();
            throw new IllegalStateException(tr("{0} desteklenmeyen eski bir plugin.", name));
        }
        processReplacing = Function.getFunction(effect.getPointer(OFF_PROCESS_REPLACING));
        prepare(sampleRate, maxBlock);
    }

    // =====================================================================
    // Audio
    // =====================================================================

    @Override
    public boolean isNative() { return true; }

    @Override public String name() { return name; }

    public File file() { return file; }

    @Override
    protected void onPrepare(double sampleRate, int maxBlock) {
        if (effect == null) return; // still loading: open() calls prepare again
        try {
            VstThread.INSTANCE.call(() -> { resume(sampleRate, maxBlock); return null; }, 10_000);
        } catch (Exception e) {
            throw new IllegalStateException(tr("{0} hazırlanamadı: {1}", name, e.getMessage()), e);
        }
    }

    private void resume(double sampleRate, int maxBlock) {
        if (running) {
            dispatch(EFF_STOP_PROCESS, 0, 0, null, 0);
            dispatch(EFF_MAINS_CHANGED, 0, 0, null, 0);
        }
        dispatch(EFF_SET_SAMPLE_RATE, 0, 0, null, (float) sampleRate);
        dispatch(EFF_SET_BLOCK_SIZE, 0, maxBlock, null, 0);
        allocateBuffers(maxBlock);
        dispatch(EFF_MAINS_CHANGED, 0, 1, null, 0);
        dispatch(EFF_START_PROCESS, 0, 0, null, 0);
        running = true;
    }

    private void allocateBuffers(int block) {
        int nIn = Math.max(2, numInputs), nOut = Math.max(2, numOutputs);
        inBufs = new Memory[nIn];
        outBufs = new Memory[nOut];
        inPtrs = new Memory(8L * nIn);
        outPtrs = new Memory(8L * nOut);
        for (int i = 0; i < nIn; i++) {
            inBufs[i] = new Memory(4L * block);
            inBufs[i].clear();
            inPtrs.setPointer(8L * i, inBufs[i]);
        }
        for (int i = 0; i < nOut; i++) {
            outBufs[i] = new Memory(4L * block);
            outBufs[i].clear();
            outPtrs.setPointer(8L * i, outBufs[i]);
        }
        nativeBlock = block;
        processArgs[0] = effect;
        processArgs[1] = inPtrs;
        processArgs[2] = outPtrs;
    }

    /** Audio thread. Mono plugins get the sum of both sides; their single output goes to both. */
    @Override
    public void process(float[] left, float[] right, int n) {
        if (!running || processReplacing == null) return;
        updateTimeInfo();
        Memory[] ins = inBufs, outs = outBufs;
        int block = nativeBlock;
        for (int off = 0; off < n; off += block) {
            int len = Math.min(block, n - off);
            if (numInputs == 1) {
                for (int i = 0; i < len; i++) ins[0].setFloat(4L * i, (left[off + i] + right[off + i]) * 0.5f);
            } else {
                ins[0].write(0, left, off, len);
                ins[1].write(0, right, off, len);
            }
            processArgs[3] = len;
            processReplacing.invoke(Void.class, processArgs);
            outs[0].read(0, left, off, len);
            if (numOutputs >= 2) outs[1].read(0, right, off, len);
            else System.arraycopy(left, off, right, off, len);
        }
    }

    /** VstTimeInfo: tempo, position and "is playing", for tempo-synced effects. */
    private void updateTimeInfo() {
        double sr = sampleRate(), bpm = PluginTransport.bpm;
        long pos = PluginTransport.position;
        double ppq = pos / sr * bpm / 60.0;
        int bar = PluginTransport.beatsPerBar;
        timeInfo.setDouble(0, pos);                                   // samplePos
        timeInfo.setDouble(8, sr);                                    // sampleRate
        timeInfo.setDouble(16, System.nanoTime());                    // nanoSeconds
        timeInfo.setDouble(24, ppq);                                  // ppqPos
        timeInfo.setDouble(32, bpm);                                  // tempo
        timeInfo.setDouble(40, Math.floor(ppq / bar) * bar);          // barStartPos
        timeInfo.setInt(64, bar);                                     // timeSigNumerator
        timeInfo.setInt(68, 4);                                       // timeSigDenominator
        int f = (1 << 9) | (1 << 10) | (1 << 11) | (1 << 13);         // ppq, tempo, bars, time signature valid
        if (PluginTransport.playing) f |= 2;                          // transport playing
        timeInfo.setInt(84, f);
    }

    // =====================================================================
    // Editor window
    // =====================================================================

    public boolean hasEditor() { return (flags & FLAG_HAS_EDITOR) != 0; }

    /** Opens the plugin's own window (or brings it to the front). */
    public void openEditor() {
        VstThread.INSTANCE.run(this::openEditorNow);
    }

    private void openEditorNow() {
        User32 u = User32.INSTANCE;
        if (window != null) {
            u.ShowWindow(window, SW_RESTORE);
            bringToFront();
            return;
        }
        if (effect == null || !hasEditor()) return;
        registerWindowClass();
        int[] size = editorSize();
        WinDef.RECT r = outerSize(size[0], size[1]);
        window = u.CreateWindowEx(0, WINDOW_CLASS, name + "  ·  GuitarStudio", WINDOW_STYLE, CW_USEDEFAULT, CW_USEDEFAULT,
                r.right - r.left, r.bottom - r.top, null, null, com.sun.jna.platform.win32.Kernel32.INSTANCE.GetModuleHandle(null), null);
        if (window == null) return;
        BY_WINDOW.put(Pointer.nativeValue(window.getPointer()), this);
        dispatch(EFF_EDIT_OPEN, 0, 0, window.getPointer(), 0);
        int[] after = editorSize(); // some plugins only know their size once the editor is open
        if (after[0] != size[0] || after[1] != size[1]) resizeWindow(after[0], after[1]);
        // twice: Windows replaces the first ShowWindow of a process with the start-up mode
        // (hidden or minimized when the program was started that way)
        u.ShowWindow(window, SW_SHOW);
        u.ShowWindow(window, SW_RESTORE);
        bringToFront();
        VstThread.INSTANCE.editorOpened(this);
    }

    /**
     * Puts the window above every other window. SetForegroundWindow alone is sometimes refused
     * by Windows, so the window is made "always on top" for a moment and then normal again.
     */
    private void bringToFront() {
        User32 u = User32.INSTANCE;
        int flags = SWP_NOMOVE | 0x1; // SWP_NOSIZE
        u.SetWindowPos(window, new WinDef.HWND(Pointer.createConstant(-1)), 0, 0, 0, 0, flags); // HWND_TOPMOST
        u.SetWindowPos(window, new WinDef.HWND(Pointer.createConstant(-2)), 0, 0, 0, 0, flags); // HWND_NOTOPMOST
        u.SetForegroundWindow(window);
    }

    private int[] editorSize() {
        Memory rectPtr = new Memory(8);
        rectPtr.setPointer(0, null);
        dispatch(EFF_EDIT_GET_RECT, 0, 0, rectPtr, 0);
        Pointer rect = rectPtr.getPointer(0);
        if (rect == null) return new int[]{640, 480};
        int top = rect.getShort(0), left = rect.getShort(2), bottom = rect.getShort(4), right = rect.getShort(6);
        int w = right - left, h = bottom - top;
        return w > 0 && h > 0 ? new int[]{w, h} : new int[]{640, 480};
    }

    private static WinDef.RECT outerSize(int w, int h) {
        WinDef.RECT r = new WinDef.RECT();
        r.left = 0;
        r.top = 0;
        r.right = w;
        r.bottom = h;
        User32.INSTANCE.AdjustWindowRectEx(r, new WinDef.DWORD(WINDOW_STYLE), new WinDef.BOOL(false), new WinDef.DWORD(0));
        return r;
    }

    private void resizeWindow(int w, int h) {
        if (window == null) return;
        WinDef.RECT r = outerSize(w, h);
        User32.INSTANCE.SetWindowPos(window, null, 0, 0, r.right - r.left, r.bottom - r.top, SWP_NOMOVE | SWP_NOZORDER | SWP_NOACTIVATE);
    }

    void editorIdle() {
        if (window != null) dispatch(EFF_EDIT_IDLE, 0, 0, null, 0);
    }

    public void closeEditor() {
        VstThread.INSTANCE.run(this::closeEditorNow);
    }

    private void closeEditorNow() {
        if (window == null) return;
        VstThread.INSTANCE.editorClosed(this);
        dispatch(EFF_EDIT_CLOSE, 0, 0, null, 0);
        BY_WINDOW.remove(Pointer.nativeValue(window.getPointer()));
        User32.INSTANCE.DestroyWindow(window);
        window = null;
    }

    private static void registerWindowClass() {
        if (windowClassRegistered) return;
        WinUser.WNDCLASSEX wc = new WinUser.WNDCLASSEX();
        wc.lpfnWndProc = WINDOW_PROC;
        wc.lpszClassName = WINDOW_CLASS;
        wc.hInstance = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetModuleHandle(null);
        User32.INSTANCE.RegisterClassEx(wc);
        windowClassRegistered = true;
    }

    private static WinDef.LRESULT windowProc(WinDef.HWND hwnd, int msg, WinDef.WPARAM w, WinDef.LPARAM l) {
        if (msg == WM_CLOSE) {
            VstPlugin p = BY_WINDOW.get(Pointer.nativeValue(hwnd.getPointer()));
            if (p != null) {
                p.closeEditorNow();
                return new WinDef.LRESULT(0);
            }
        }
        return User32.INSTANCE.DefWindowProc(hwnd, msg, w, l);
    }

    // =====================================================================
    // Settings (saved in the project folder)
    // =====================================================================

    /**
     * The plugin's complete settings as bytes. Plugins like Guitar Rig give one "chunk";
     * simpler ones are saved as their list of parameter values.
     * Format: 'C' + chunk, or 'P' + count + floats.
     */
    public byte[] saveState() throws Exception {
        return VstThread.INSTANCE.call(() -> {
            if ((flags & FLAG_PROGRAM_CHUNKS) != 0) {
                Memory ptr = new Memory(8);
                ptr.setPointer(0, null);
                long size = dispatch(EFF_GET_CHUNK, 0, 0, ptr, 0);
                Pointer data = ptr.getPointer(0);
                if (data != null && size > 0 && size < Integer.MAX_VALUE) {
                    byte[] chunk = data.getByteArray(0, (int) size);
                    ByteBuffer b = ByteBuffer.allocate(1 + chunk.length);
                    b.put((byte) 'C').put(chunk);
                    return b.array();
                }
            }
            ByteBuffer b = ByteBuffer.allocate(5 + 4 * numParams).order(ByteOrder.LITTLE_ENDIAN);
            b.put((byte) 'P').putInt(numParams);
            for (int i = 0; i < numParams; i++) b.putFloat(getParameter.invokeFloat(new Object[]{effect, i}));
            return b.array();
        }, 10_000);
    }

    public void loadState(byte[] state) throws Exception {
        if (state == null || state.length < 1) return;
        VstThread.INSTANCE.call(() -> {
            if (state[0] == 'C') {
                Memory m = new Memory(state.length - 1);
                m.write(0, state, 1, state.length - 1);
                dispatch(EFF_SET_CHUNK, 0, state.length - 1, m, 0);
            } else if (state[0] == 'P' && state.length >= 5) {
                ByteBuffer b = ByteBuffer.wrap(state, 1, state.length - 1).order(ByteOrder.LITTLE_ENDIAN);
                int n = Math.min(b.getInt(), numParams);
                for (int i = 0; i < n && b.remaining() >= 4; i++) setParameter.invoke(Void.class, new Object[]{effect, i, b.getFloat()});
            }
            return null;
        }, 10_000);
    }

    // =====================================================================
    // Closing
    // =====================================================================

    @Override
    public void close() {
        try {
            VstThread.INSTANCE.call(() -> { closeNow(); return null; }, 10_000);
        } catch (Exception ignored) {
            // the plugin hung while closing: nothing more we can do
        }
    }

    private static volatile boolean anyLoaded;

    /**
     * Ends the program without running the DLLs' own shutdown code. Some plugins (Guitar Rig 5's
     * C runtime) crash while Windows unloads them at exit, even after a clean effClose.
     * Call only after the project is saved and every plugin is closed.
     */
    public static void exitProcess(int code) {
        if (anyLoaded) {
            com.sun.jna.platform.win32.Kernel32 k = com.sun.jna.platform.win32.Kernel32.INSTANCE;
            k.TerminateProcess(k.GetCurrentProcess(), code);
        }
        System.exit(code);
    }

    private void closeNow() {
        if (effect == null) return;
        closeEditorNow();
        if (running) {
            dispatch(EFF_STOP_PROCESS, 0, 0, null, 0);
            dispatch(EFF_MAINS_CHANGED, 0, 0, null, 0);
            running = false;
        }
        dispatch(EFF_CLOSE, 0, 0, null, 0);
        BY_EFFECT.remove(Pointer.nativeValue(effect));
        effect = null;
        // The DLL itself stays loaded: unloading it while its own threads may still run can crash.
    }

    // =====================================================================
    // Native plumbing
    // =====================================================================

    private long dispatch(int opcode, int index, long value, Pointer ptr, float opt) {
        return dispatcher.invokeLong(new Object[]{effect, opcode, index, value, ptr, opt});
    }

    /** Questions the plugin asks the host ("what is the sample rate?", "resize my window"...). */
    private static long hostCallback(Pointer effect, int opcode, int index, long value, Pointer ptr, float opt) {
        try {
            VstPlugin p = effect == null ? loading : BY_EFFECT.get(Pointer.nativeValue(effect));
            if (p == null) p = loading;
            switch (opcode) {
                case AM_VERSION: return 2400;
                case AM_CURRENT_ID: return p != null ? p.uniqueId : 0;
                case AM_GET_TIME: return p != null ? Pointer.nativeValue(p.timeInfo) : 0;
                case AM_SIZE_WINDOW:
                    if (p != null && VstThread.INSTANCE.isCurrent()) p.resizeWindow(index, (int) value);
                    else if (p != null) { VstPlugin q = p; VstThread.INSTANCE.run(() -> q.resizeWindow(index, (int) value)); }
                    return 1;
                case AM_GET_SAMPLE_RATE: return p != null ? (long) p.sampleRate() : 48000;
                case AM_GET_BLOCK_SIZE: return p != null ? p.maxBlock() : 512;
                case AM_GET_PROCESS_LEVEL: return VstThread.INSTANCE.isCurrent() ? 1 : 2; // 1 = user thread, 2 = audio thread
                case AM_GET_AUTOMATION_STATE: return 1; // off
                case AM_GET_VENDOR:
                case AM_GET_PRODUCT:
                    if (ptr != null) ptr.setString(0, "GuitarStudio", "US-ASCII");
                    return 1;
                case AM_GET_VENDOR_VERSION: return 1000;
                case AM_CAN_DO: {
                    String what = ptr != null ? ptr.getString(0, "US-ASCII") : "";
                    switch (what) {
                        case "sendVstTimeInfo": case "sizeWindow": case "supplyIdle": case "startStopProcess": return 1;
                        default: return 0;
                    }
                }
                case AM_GET_LANGUAGE: return 1; // English
                case AM_UPDATE_DISPLAY: case AM_BEGIN_EDIT: case AM_END_EDIT: return 1;
                default: return 0;
            }
        } catch (Throwable e) {
            return 0;
        }
    }
}

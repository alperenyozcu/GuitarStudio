package guitarstudio.plugin.vst;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;

/**
 * The thread that owns every VST plugin window ("vst-ui").
 *
 * Windows delivers mouse clicks and repaints of a window only to the thread that created it,
 * and that thread must run a message loop. Java's Swing thread does not run one we can use,
 * so this thread runs its own. All non-audio calls into a plugin (load, open the window,
 * save its settings, close) are made from here, which is also what plugins expect.
 */
final class VstThread {

    private static final int WM_NULL = 0x0000;
    private static final int PM_REMOVE = 0x0001;
    private static final int QS_ALLINPUT = 0x04FF;
    private static final int IDLE_MS = 20;

    /** user32 functions that jna-platform does not declare. */
    interface User32Extra extends Library {
        User32Extra INSTANCE = Native.load("user32", User32Extra.class);
        int MsgWaitForMultipleObjects(int count, Pointer handles, boolean waitAll, int milliseconds, int wakeMask);
        Pointer SetThreadDpiAwarenessContext(Pointer context);
    }

    static final VstThread INSTANCE = new VstThread();

    private final LinkedBlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
    private final List<VstPlugin> openEditors = new CopyOnWriteArrayList<>();
    private final Thread thread;
    private volatile int threadId;

    private VstThread() {
        thread = new Thread(this::loop, "vst-ui");
        thread.setDaemon(true);
        thread.start();
        while (threadId == 0) Thread.onSpinWait();
    }

    boolean isCurrent() { return Thread.currentThread() == thread; }

    /** Runs the job on the vst-ui thread and waits for its result. */
    <T> T call(Callable<T> job, long timeoutMs) throws Exception {
        if (isCurrent()) return job.call();
        FutureTask<T> f = new FutureTask<>(job);
        tasks.add(f);
        User32.INSTANCE.PostThreadMessage(threadId, WM_NULL, new WinDef.WPARAM(0), new WinDef.LPARAM(0));
        try {
            return f.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof Exception) throw (Exception) c;
            throw new RuntimeException(c);
        }
    }

    void run(Runnable job) {
        tasks.add(job);
        User32.INSTANCE.PostThreadMessage(threadId, WM_NULL, new WinDef.WPARAM(0), new WinDef.LPARAM(0));
    }

    void editorOpened(VstPlugin p) { if (!openEditors.contains(p)) openEditors.add(p); }

    void editorClosed(VstPlugin p) { openEditors.remove(p); }

    private void loop() {
        // Many plugins use COM (drag and drop, file dialogs): give this thread a COM apartment.
        Ole32.INSTANCE.OleInitialize(null);
        // Old plugins (Guitar Rig 5) draw at fixed pixel sizes. Marking this thread "DPI unaware"
        // lets Windows scale their windows on high-DPI screens instead of showing them tiny.
        try {
            User32Extra.INSTANCE.SetThreadDpiAwarenessContext(Pointer.createConstant(-1));
        } catch (Throwable ignored) {
            // older Windows: windows simply are not scaled
        }
        threadId = Kernel32.INSTANCE.GetCurrentThreadId();

        WinUser.MSG msg = new WinUser.MSG();
        long lastIdle = 0;
        while (true) {
            while (User32.INSTANCE.PeekMessage(msg, null, 0, 0, PM_REMOVE)) {
                User32.INSTANCE.TranslateMessage(msg);
                User32.INSTANCE.DispatchMessage(msg);
            }
            Runnable job;
            while ((job = tasks.poll()) != null) {
                try {
                    job.run();
                } catch (Throwable e) {
                    e.printStackTrace();
                }
            }
            long now = System.currentTimeMillis();
            if (now - lastIdle >= IDLE_MS) {
                lastIdle = now;
                for (VstPlugin p : openEditors) p.editorIdle();
            }
            User32Extra.INSTANCE.MsgWaitForMultipleObjects(0, null, false, IDLE_MS, QS_ALLINPUT);
        }
    }
}

package guitarstudio.plugin.builtin;

import static guitarstudio.i18n.Lang.tr;

import java.util.concurrent.atomic.AtomicInteger;

import guitarstudio.model.Param;

/**
 * Looper: records what you play and plays it back round and round, so you can solo over your
 * own rhythm part. It works like a one-switch looper pedal:
 *
 *   tap           empty: start recording · recording: close the loop and play it
 *                 playing: record on top (overdub) · overdubbing: back to playing
 *                 stopped: play again from the start
 *   stop()        stop (the loop is kept)       clear()   forget the loop
 *   undo()        take back the last overdub layer (or bring it back again)
 *
 * The UI only posts commands; the audio thread carries them out at the next block, so nothing
 * is ever half changed. The buffers are made in prepare(), never on the audio thread.
 * Every change of state is faded over a few milliseconds and the loop seam is cross-faded,
 * so there are no clicks.
 */
public final class Looper extends BuiltInPlugin {

    public enum State { EMPTY, RECORDING, PLAYING, OVERDUB, STOPPED }

    /** The longest loop, in seconds (memory: 4 buffers of this length). */
    public static final int MAX_SECONDS = 60;

    private static final int CMD_TAP = 1, CMD_STOP = 2, CMD_CLEAR = 3, CMD_UNDO = 4;

    private final Param level = add("level", "Döngü", 0, 100, 100, "%");
    private final Param keep = add("keep", "Katman", 50, 100, 100, "%");

    private final AtomicInteger command = new AtomicInteger();

    // loop and the copy before the last overdub (for undo)
    private float[] loopL = new float[0], loopR = new float[0], undoL = new float[0], undoR = new float[0];
    private volatile State state = State.EMPTY;
    private volatile int length, position;
    private volatile boolean canUndo;
    private int fade;                 // samples of a fade (about 5 ms)
    private float gain, gainTarget;   // playback level, faded
    private float dub, dubTarget;     // how much of the input is written on top, faded

    Looper() {
        super("looper", "Looper");
    }

    // ---- commands (any thread) ----

    public void tap() { command.set(CMD_TAP); }
    public void stop() { command.set(CMD_STOP); }
    public void clear() { command.set(CMD_CLEAR); }
    public void undo() { command.set(CMD_UNDO); }

    // ---- what the pedal shows ----

    public State state() { return state; }
    public boolean canUndo() { return canUndo; }

    /** Seconds recorded so far (while recording) or the loop length. */
    public double seconds() {
        return (state == State.RECORDING ? position : length) / sampleRate();
    }

    /** Where playback is in the loop, 0..1. */
    public double progress() {
        int n = length;
        return n == 0 ? 0 : position / (double) n;
    }

    /** Text for the display and messages. */
    public static String label(State s) {
        switch (s) {
            case RECORDING: return tr("KAYIT");
            case PLAYING: return tr("ÇALIYOR");
            case OVERDUB: return tr("ÜSTÜNE KAYIT");
            case STOPPED: return tr("DURDU");
            default: return tr("BOŞ");
        }
    }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        int size = (int) (sr * MAX_SECONDS);
        if (loopL.length != size) { // a new sample rate: the old loop no longer fits
            loopL = new float[size];
            loopR = new float[size];
            undoL = new float[size];
            undoR = new float[size];
            state = State.EMPTY;
            length = position = 0;
            canUndo = false;
        }
        fade = Math.max(16, (int) (sr * 0.005));
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        if (loopL.length == 0) return;
        int cmd = command.getAndSet(0);
        if (cmd != 0) handle(cmd);

        float fadeStep = 1f / fade;
        float lvl = level.get() / 100f, kept = keep.get() / 100f;
        float[] al = loopL, ar = loopR;
        for (int i = 0; i < n; i++) {
            gain += Math.max(-fadeStep, Math.min(fadeStep, gainTarget - gain));
            dub += Math.max(-fadeStep, Math.min(fadeStep, dubTarget - dub));
            float inL = l[i], inR = r[i];
            switch (state) {
                case RECORDING: {
                    al[position] = inL;
                    ar[position] = inR;
                    if (++position >= al.length) { // full: close the loop here
                        closeLoop();
                    }
                    break;
                }
                case PLAYING:
                case OVERDUB:
                case STOPPED: {
                    if (length == 0) break;
                    int p = position;
                    float pl = al[p], pr = ar[p];
                    l[i] = inL + pl * gain * lvl;
                    r[i] = inR + pr * gain * lvl;
                    if (dub > 0 || state == State.OVERDUB) {
                        // older layers fade a little each pass ("Katman"), the new playing goes on top
                        float k = 1f - (1f - kept) * dub;
                        al[p] = pl * k + inL * dub;
                        ar[p] = pr * k + inR * dub;
                    }
                    if (state != State.STOPPED || gain > 0) {
                        if (++p >= length) p = 0;
                        position = p;
                    }
                    if (state == State.STOPPED && gain <= 0) position = 0; // starts again from the top
                    break;
                }
                default:
                    break;
            }
        }
    }

    private void handle(int cmd) {
        switch (cmd) {
            case CMD_TAP:
                switch (state) {
                    case EMPTY:
                        position = 0;
                        length = 0;
                        canUndo = false;
                        state = State.RECORDING;
                        break;
                    case RECORDING:
                        closeLoop();
                        break;
                    case PLAYING:
                        saveUndo();
                        state = State.OVERDUB;
                        dubTarget = 1;
                        break;
                    case OVERDUB:
                        state = State.PLAYING;
                        dubTarget = 0;
                        break;
                    case STOPPED:
                        position = 0;
                        state = State.PLAYING;
                        gainTarget = 1;
                        break;
                    default:
                        break;
                }
                break;
            case CMD_STOP:
                if (state == State.RECORDING) closeLoop();
                if (state != State.EMPTY) {
                    state = State.STOPPED;
                    gainTarget = 0;
                    dubTarget = 0;
                }
                break;
            case CMD_CLEAR:
                state = State.EMPTY;
                length = position = 0;
                gain = gainTarget = dub = dubTarget = 0;
                canUndo = false;
                break;
            case CMD_UNDO:
                if (canUndo && length > 0) { // swap: undo twice brings the layer back
                    swapRange(loopL, undoL, length);
                    swapRange(loopR, undoR, length);
                }
                break;
            default:
                break;
        }
    }

    /** The end of the first recording: the loop length is fixed and playback starts. */
    private void closeLoop() {
        int n = position;
        if (n < fade * 4) { // a double tap by mistake: nothing worth looping
            state = State.EMPTY;
            length = position = 0;
            return;
        }
        // cross-fade the seam: the last few ms melt into the first ones
        int f = Math.min(fade * 2, n / 4);
        for (int i = 0; i < f; i++) {
            float t = i / (float) f;
            int a = i, b = n - f + i;
            loopL[a] = loopL[a] * t + loopL[b] * (1 - t);
            loopR[a] = loopR[a] * t + loopR[b] * (1 - t);
        }
        length = n - f;
        position = 0;
        gain = gainTarget = 1;
        dub = dubTarget = 0;
        state = State.PLAYING;
    }

    /** A copy of the loop (left, right), or null when there is none. For "Kanala aktar". */
    public float[][] copyLoop() {
        int n = length;
        State s = state;
        if (n == 0 || s == State.EMPTY || s == State.RECORDING) return null;
        return new float[][]{java.util.Arrays.copyOf(loopL, n), java.util.Arrays.copyOf(loopR, n)};
    }

    private void saveUndo() {
        System.arraycopy(loopL, 0, undoL, 0, length);
        System.arraycopy(loopR, 0, undoR, 0, length);
        canUndo = true;
    }

    private static void swapRange(float[] a, float[] b, int n) {
        for (int i = 0; i < n; i++) {
            float t = a[i];
            a[i] = b[i];
            b[i] = t;
        }
    }

    @Override
    public BuiltInPlugin copy() {
        // the export renders recorded tracks: a live loop does not belong in it
        Looper c = new Looper();
        c.level.set(level.get());
        c.keep.set(keep.get());
        c.bypassed = true;
        return c;
    }

    @Override
    public void close() {
        loopL = loopR = undoL = undoR = new float[0];
        state = State.EMPTY;
        length = position = 0;
    }
}

package guitarstudio.audio;

import java.util.Random;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.builtin.BuiltIns;

/**
 * The sound of the intro screen, made in code (no sound file): a soft shimmer swells up
 * into an open E chord with an added 9th, rolled slowly from the low string up with a warm
 * pick as the logo springs in, a natural harmonic
 * "ping" as "Studio" lands, then the program's own Delay and Reverb pedals for space, and
 * a fade-out together with the window.
 *
 * The strings are plucked with the Karplus-Strong method: a short burst of noise goes round
 * a delay line one period long, and a little averaging on every round makes the high
 * partials die first, the way a real string does.
 *
 * It plays through Windows' normal sound output (Java Sound), not ASIO, and is stopped
 * before the main window opens, so it never competes with ASIO4ALL for the sound card.
 */
public final class IntroSound {

    private static final int SR = 48000;

    private IntroSound() {}

    /** A playing intro sound; stop() ends it at once (safe to call more than once). */
    public interface Player { void stop(); }

    /**
     * Starts the sound in the background and returns at once. lengthMs is the whole intro
     * (the sound fades out over its last fadeMs). Never throws: no sound card = silence.
     */
    public static Player start(int lengthMs, int fadeMs) {
        boolean[] stopped = {false};
        SourceDataLine[] line = {null};
        // made before the window shows (~0.1 s) so the strum lands with the logo, not later
        float[][] s;
        try {
            s = render(lengthMs, fadeMs);
        } catch (RuntimeException e) {
            return () -> { };
        }
        Thread t = new Thread(() -> {
            try {
                AudioFormat fmt = new AudioFormat(SR, 16, 2, true, false);
                SourceDataLine l = AudioSystem.getSourceDataLine(fmt);
                synchronized (line) {
                    if (stopped[0]) return;
                    l.open(fmt, SR / 10 * 4); // ~100 ms buffer
                    line[0] = l;
                }
                l.start();
                byte[] buf = new byte[1024 * 4];
                int pos = 0;
                while (pos < s[0].length) {
                    int n = Math.min(1024, s[0].length - pos);
                    for (int i = 0; i < n; i++) {
                        short a = (short) Math.round(Math.max(-1, Math.min(1, s[0][pos + i])) * 32767);
                        short b = (short) Math.round(Math.max(-1, Math.min(1, s[1][pos + i])) * 32767);
                        buf[i * 4] = (byte) a; buf[i * 4 + 1] = (byte) (a >> 8);
                        buf[i * 4 + 2] = (byte) b; buf[i * 4 + 3] = (byte) (b >> 8);
                    }
                    synchronized (line) { if (stopped[0]) return; }
                    l.write(buf, 0, n * 4);
                    pos += n;
                }
                l.drain();
            } catch (Exception | LinkageError e) {
                // no output device or format: the intro is just silent
            } finally {
                close(line, stopped);
            }
        }, "intro-sound");
        t.setDaemon(true);
        t.start();
        return () -> close(line, stopped);
    }

    private static void close(SourceDataLine[] line, boolean[] stopped) {
        synchronized (line) {
            stopped[0] = true;
            if (line[0] != null) {
                line[0].stop();
                line[0].flush();
                line[0].close();
                line[0] = null;
            }
        }
    }

    // ---- the sound itself ----

    /** Stereo samples of the whole intro sound at 48 kHz. */
    public static float[][] render(int lengthMs, int fadeMs) {
        int n = (int) ((long) SR * lengthMs / 1000);
        float[] l = new float[n], r = new float[n];
        Random rnd = new Random(1979);

        // a soft rising shimmer (like a reversed reverb) that swells into the chord, so the
        // sound doesn't start with a bare hit
        swell(l, r, 0.19, new int[]{64, 71, 76, 80});

        // E add9, open voicing: E2 B2 F#3 G#3 B3 E4, rolled slowly from the low string up (like
        // a harp or a thumb brushing the strings) as the logo springs in: warm pick, plucked
        // near the middle of the string, each attack rounded over 8 ms. Pan spreads it from
        // slightly left to slightly right.
        int[] notes = {40, 47, 54, 56, 59, 64};
        double roll = 0.170;
        for (int i = 0; i < notes.length; i++) {
            double at = roll + i * 0.055;
            double amp = 0.27 - i * 0.015;
            string(l, r, (int) (at * SR), hz(notes[i]), amp, 3.4 - i * 0.25, -0.35 + i * 0.14, 0.26 + i * 0.04, rnd, 4, 8);
        }
        // a second, lighter up-strum of the top strings, like a player letting it ring
        for (int i = notes.length - 1; i >= 3; i--) {
            double at = 0.60 + (notes.length - 1 - i) * 0.018;
            string(l, r, (int) (at * SR), hz(notes[i]), 0.10, 2.4, -0.35 + i * 0.14, 0.7, rnd);
        }
        // natural harmonics (12th fret: one octave up, bell-like) as "Studio" lands
        harmonic(l, r, (int) (0.95 * SR), hz(76), 0.09, 1.6, 0.25);
        harmonic(l, r, (int) (1.02 * SR), hz(83), 0.06, 1.4, -0.25);

        // space: the program's own pedals
        effect(l, r, "delay", "time", 330, "feedback", 28, "tone", 3500, "mix", 18);
        effect(l, r, "reverb", "size", 72, "damping", 40, "predelay", 18, "mix", 30);

        // level: peaks at -9 dBFS so it is pleasant, not loud; fade out with the window
        double peak = 1e-9;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.max(Math.abs(l[i]), Math.abs(r[i])));
        double gain = 0.355 / peak;
        int fade = (int) ((long) SR * fadeMs / 1000);
        for (int i = 0; i < n; i++) {
            double g = gain;
            int left = n - i;
            if (left < fade) g *= Math.pow(left / (double) fade, 2);
            if (i < 64) g *= i / 64.0; // no click at the very start
            l[i] *= (float) g;
            r[i] *= (float) g;
        }
        return new float[][]{l, r};
    }

    private static double hz(int midi) { return 440 * Math.pow(2, (midi - 69) / 12.0); }

    /** A plucked string with a pick near the bridge (1/7 of the string) and a sharp attack. */
    private static void string(float[] l, float[] r, int start, double freq, double amp, double decay,
                               double pan, double bright, Random rnd) {
        string(l, r, start, freq, amp, decay, pan, bright, rnd, 7, 0);
    }

    /**
     * One plucked string (Karplus-Strong) added into l/r from sample start.
     * decay = seconds to fall 60 dB; bright 0..1 = how sharp the pick is; pickDiv = where it
     * is plucked (7 = near the bridge, twangy; 4 = toward the middle, round and warm);
     * attackMs = the first milliseconds rounded off (0 = a hard pick).
     */
    private static void string(float[] l, float[] r, int start, double freq, double amp, double decay,
                               double pan, double bright, Random rnd, int pickDiv, double attackMs) {
        double period = SR / freq;
        int size = (int) period + 4;
        double[] ring = new double[size];
        int w = 0;
        // excitation: a noise burst one period long, softened (pick), with a notch from the
        // pick position (plucking at 1/7 of the string removes the 7th partial)
        int len = (int) period;
        double[] exc = new double[len];
        double lp = 0;
        for (int i = 0; i < len; i++) {
            lp += bright * ((rnd.nextDouble() * 2 - 1) - lp);
            exc[i] = lp;
        }
        int pick = Math.max(1, len / pickDiv);
        for (int i = len - 1; i >= pick; i--) exc[i] -= exc[i - pick];
        if (attackMs > 0) {
            // a soft pick: same loudness as a bright one (a darker burst is quieter by itself)
            double rms = 0;
            for (double v : exc) rms += v * v;
            rms = Math.sqrt(rms / len) + 1e-12;
            for (int i = 0; i < len; i++) exc[i] *= 0.45 / rms;
        }
        int attack = (int) (attackMs / 1000 * SR);

        double loss = Math.pow(0.001, 1.0 / (decay * freq)); // per round trip
        double d = period - 0.5;                               // the 2-tap average adds half a sample
        double gl = Math.cos((pan + 1) * Math.PI / 4), gr = Math.sin((pan + 1) * Math.PI / 4);
        int total = Math.min(l.length - start, (int) (decay * SR));
        double dc = 0, prev = 0;
        for (int n = 0; n < total; n++) {
            double a = delayed(ring, w, d), b = delayed(ring, w, d + 1);
            double y = (n < len ? exc[n] : 0) + loss * 0.5 * (a + b);
            ring[w] = y;
            w = (w + 1) % size;
            // remove DC so long notes don't drift
            dc = y - prev + 0.995 * dc;
            prev = y;
            double soft = n < attack ? 0.5 - 0.5 * Math.cos(Math.PI * n / attack) : 1;
            float v = (float) (dc * amp * soft);
            l[start + n] += (float) (v * gl);
            r[start + n] += (float) (v * gr);
        }
    }

    /** The value d samples ago (fractional, linear interpolation) in the ring buffer. */
    private static double delayed(double[] ring, int w, double d) {
        double p = w - d;
        while (p < 0) p += ring.length;
        int i = (int) p;
        double f = p - i;
        return ring[i % ring.length] * (1 - f) + ring[(i + 1) % ring.length] * f;
    }

    /** A soft bell-like harmonic: two sine partials with a fast attack and a long decay. */
    private static void harmonic(float[] l, float[] r, int start, double freq, double amp, double decay, double pan) {
        double gl = Math.cos((pan + 1) * Math.PI / 4), gr = Math.sin((pan + 1) * Math.PI / 4);
        int total = Math.min(l.length - start, (int) (decay * 2 * SR));
        for (int n = 0; n < total; n++) {
            double t = n / (double) SR;
            double env = Math.min(1, t / 0.004) * Math.exp(-t * 6.9 / decay);
            double v = amp * env * (Math.sin(2 * Math.PI * freq * t) + 0.25 * Math.sin(2 * Math.PI * 2 * freq * t) * Math.exp(-t * 4));
            l[start + n] += (float) (v * gl);
            r[start + n] += (float) (v * gr);
        }
    }

    /**
     * A soft shimmer that rises from silence and peaks at peakSec, then melts away quickly,
     * like a reversed reverb tail leading into the chord: the notes as gently detuned sine
     * pairs (wide stereo, slow beating) plus a breath of filtered noise.
     */
    private static void swell(float[] l, float[] r, double peakSec, int[] notes) {
        int total = Math.min(l.length, (int) ((peakSec + 0.45) * SR));
        Random rnd = new Random(7);
        double lpL = 0, lpR = 0, bpL = 0, bpR = 0;
        for (int n = 0; n < total; n++) {
            double t = n / (double) SR;
            double env = t < peakSec ? Math.pow(t / peakSec, 2.2) : Math.exp(-(t - peakSec) / 0.11);
            double sl = 0, sr = 0;
            for (int i = 0; i < notes.length; i++) {
                double f = hz(notes[i]);
                double a = 0.085 / (1 + i * 0.3);
                sl += a * Math.sin(2 * Math.PI * f * Math.pow(2, -4 / 1200.0) * t + i);
                sr += a * Math.sin(2 * Math.PI * f * Math.pow(2, 4 / 1200.0) * t + 2 * i);
            }
            // airy noise: low-passed minus more low-passed = a soft band around 2-5 kHz
            double nl = rnd.nextDouble() * 2 - 1, nr = rnd.nextDouble() * 2 - 1;
            lpL += 0.45 * (nl - lpL); lpR += 0.45 * (nr - lpR);
            bpL += 0.08 * (lpL - bpL); bpR += 0.08 * (lpR - bpR);
            sl += 0.05 * (lpL - bpL);
            sr += 0.05 * (lpR - bpR);
            l[n] += (float) (sl * env);
            r[n] += (float) (sr * env);
        }
    }

    /** Runs one of the program's own pedals over the whole sound. */
    private static void effect(float[] l, float[] r, String id, Object... keyValues) {
        BuiltInPlugin p = BuiltIns.create(id);
        for (int i = 0; i + 1 < keyValues.length; i += 2)
            p.param((String) keyValues[i]).set(((Number) keyValues[i + 1]).floatValue());
        int block = 512;
        p.prepare(SR, block);
        float[] bl = new float[block], br = new float[block];
        for (int pos = 0; pos < l.length; pos += block) {
            int n = Math.min(block, l.length - pos);
            System.arraycopy(l, pos, bl, 0, n);
            System.arraycopy(r, pos, br, 0, n);
            p.process(bl, br, n);
            System.arraycopy(bl, 0, l, pos, n);
            System.arraycopy(br, 0, r, pos, n);
        }
        p.close();
    }
}

package guitarstudio.plugin.builtin;

import java.util.List;
import java.util.Properties;

import guitarstudio.tone.Tone;

/**
 * A tone in a track's plugin slot: a chain of pedals that plays as one plugin.
 *
 * Switching to another tone (load) does not click: for about 20 ms the old chain and the
 * new chain both play and the sound fades from one to the other, like a multi-effects
 * processor. The chain array is never changed in place: a new one is published through a
 * volatile field, so the audio thread always sees a complete chain.
 *
 * A Looper is carried over to the new tone (to the end of its chain), so a loop recorded with
 * the rhythm tone keeps playing while you solo with the next tone, as on a real pedalboard.
 */
public final class ToneRack extends BuiltInPlugin {

    private static final int FADE = 1024;

    /**
     * The chain playing now and, right after a switch, the one fading out. The last shared
     * pedals of chain (a carried Looper) run after the fade, on the mixed sound, so they are
     * neither faded nor run twice.
     */
    private record Swap(BuiltInPlugin[] chain, BuiltInPlugin[] old, int shared) {
        Swap(BuiltInPlugin[] chain, BuiltInPlugin[] old) { this(chain, old, 0); }
    }

    private volatile Swap swap = new Swap(new BuiltInPlugin[0], null);
    private volatile String toneName = "Yeni ton";
    /** Knobs or pedals changed since the tone was loaded or saved (UI only). */
    public volatile boolean modified;

    // audio thread only
    private Swap seen;
    private int fadePos = FADE;
    private float[] oldL = new float[0], oldR = new float[0];

    ToneRack() {
        super("tone", "Ton");
    }

    @Override public String name() { return guitarstudio.i18n.Lang.tr("Ton: {0}", guitarstudio.i18n.Lang.tr(toneName)); }

    public String toneName() { return toneName; }

    /** The pedals playing now. Do not change the array; use setChain(). */
    public BuiltInPlugin[] chain() { return swap.chain; }

    /** Plays a tone: new pedals, faded in over the old ones. UI thread. */
    public void load(Tone t) {
        BuiltInPlugin[] c = t.build();
        for (BuiltInPlugin p : c) p.prepare(sampleRate(), maxBlock());
        toneName = t.name;
        modified = false;
        BuiltInPlugin[] now = swap.chain;
        Looper looper = null;
        for (BuiltInPlugin p : now) if (p instanceof Looper l) looper = l;
        if (looper == null) {
            swap = new Swap(c, now);
            return;
        }
        // keep the loop: the new tone's own looper (if any) gives way to the one playing
        java.util.List<BuiltInPlugin> next = new java.util.ArrayList<>();
        for (BuiltInPlugin p : c) if (!(p instanceof Looper)) next.add(p);
        next.add(looper);
        java.util.List<BuiltInPlugin> old = new java.util.ArrayList<>();
        for (BuiltInPlugin p : now) if (p != looper) old.add(p);
        swap = new Swap(next.toArray(new BuiltInPlugin[0]), old.toArray(new BuiltInPlugin[0]), 1);
    }

    /** Replaces the chain with these pedals (after adding, removing or moving one). */
    public void setChain(List<BuiltInPlugin> pedals) {
        for (BuiltInPlugin p : pedals) {
            if (p.sampleRate() != sampleRate() || p.maxBlock() != maxBlock()) p.prepare(sampleRate(), maxBlock());
        }
        swap = new Swap(pedals.toArray(new BuiltInPlugin[0]), null);
        modified = true;
    }

    /** A new pedal ready to go into this rack. */
    public BuiltInPlugin newPedal(String id) {
        BuiltInPlugin p = BuiltIns.create(id);
        p.prepare(sampleRate(), maxBlock());
        return p;
    }

    public void rename(String name) { toneName = name; }

    /** The current settings as a tone (to save it). */
    public Tone toTone() { return Tone.capture(toneName, swap.chain); }

    @Override
    protected void onPrepare(double sr, int maxBlock) {
        Swap s = swap;
        for (BuiltInPlugin p : s.chain()) p.prepare(sr, maxBlock);
        oldL = new float[maxBlock];
        oldR = new float[maxBlock];
        swap = new Swap(s.chain(), null); // the old chain was not prepared again: no fade
    }

    @Override
    public void process(float[] l, float[] r, int n) {
        Swap s = swap;
        if (s != seen) {
            seen = s;
            fadePos = s.old() == null ? FADE : 0;
        }
        boolean fading = fadePos < FADE && n <= oldL.length;
        if (!fading) {
            run(s.chain(), 0, s.chain().length, l, r, n);
            return;
        }
        System.arraycopy(l, 0, oldL, 0, n);
        System.arraycopy(r, 0, oldR, 0, n);
        run(s.old(), 0, s.old().length, oldL, oldR, n);
        int head = s.chain().length - s.shared();
        run(s.chain(), 0, head, l, r, n);
        for (int i = 0; i < n; i++) {
            float t = Math.min(1f, (fadePos + i) / (float) FADE);
            l[i] = oldL[i] + (l[i] - oldL[i]) * t;
            r[i] = oldR[i] + (r[i] - oldR[i]) * t;
        }
        fadePos += n;
        run(s.chain(), head, s.chain().length, l, r, n); // the carried looper, once, after the fade
    }

    private static void run(BuiltInPlugin[] chain, int from, int to, float[] l, float[] r, int n) {
        for (int i = from; i < to; i++) if (!chain[i].bypassed) chain[i].process(l, r, n);
    }

    @Override
    public BuiltInPlugin copy() {
        ToneRack c = new ToneRack();
        BuiltInPlugin[] src = swap.chain, dst = new BuiltInPlugin[src.length];
        for (int i = 0; i < src.length; i++) dst[i] = src[i].copy();
        c.swap = new Swap(dst, null);
        c.toneName = toneName;
        c.modified = modified;
        c.bypassed = bypassed;
        return c;
    }

    @Override
    public void saveExtra(Properties s, String prefix) {
        toTone().write(s, prefix + "tone.");
        s.setProperty(prefix + "tone.modified", String.valueOf(modified));
    }

    @Override
    public void loadExtra(Properties s, String prefix) {
        Tone t = Tone.read(s, prefix + "tone.");
        if (t == null) return;
        toneName = t.name;
        swap = new Swap(t.build(), null);
        modified = Boolean.parseBoolean(s.getProperty(prefix + "tone.modified", "false"));
    }

    @Override
    public void close() {
        for (BuiltInPlugin p : swap.chain) p.close();
    }
}

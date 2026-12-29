package guitarstudio.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import guitarstudio.model.AudioData;
import guitarstudio.model.Clip;
import guitarstudio.model.Track;

/**
 * The last edits of clips, for "undo" (Ctrl+Z). An edit remembers only the clips it replaced,
 * so undoing it never touches what was recorded on the track since then.
 */
final class ClipHistory {

    record Edit(Track track, List<Clip> before, List<Clip> after) {}

    private static final int MOST = 100;
    private static final long MOST_SAMPLES = 60_000_000; // rendered effects kept only for undo: about 240 MB
    private final ArrayDeque<Edit> edits = new ArrayDeque<>();

    void add(Edit e) {
        edits.push(e);
        while (edits.size() > MOST || (edits.size() > 1 && renderedSamples() > MOST_SAMPLES)) edits.removeLast();
    }

    /** The edit to take back, already removed from the history, or null. */
    Edit take() { return edits.poll(); }

    void clear() { edits.clear(); }

    private long renderedSamples() {
        Set<AudioData> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long sum = 0;
        for (Edit e : edits) {
            List<Clip> all = new ArrayList<>(e.before);
            all.addAll(e.after);
            for (Clip c : all) if (c.processed != null && seen.add(c.processed)) sum += 2L * c.processed.length();
        }
        return sum;
    }
}

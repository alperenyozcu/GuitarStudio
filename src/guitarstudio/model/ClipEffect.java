package guitarstudio.model;

import java.util.Map;
import java.util.TreeMap;

/** One effect on a single clip: the id of a built-in plugin and its knob values. */
public record ClipEffect(String id, Map<String, Float> settings) {
    public ClipEffect { settings = java.util.Collections.unmodifiableMap(new TreeMap<>(settings)); }
}

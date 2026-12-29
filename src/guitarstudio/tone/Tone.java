package guitarstudio.tone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import guitarstudio.model.Param;
import guitarstudio.plugin.builtin.BuiltInPlugin;
import guitarstudio.plugin.builtin.BuiltIns;

/**
 * A saved guitar tone: a name and a chain of pedals with their knob settings.
 * Immutable; a playing tone lives in a {@link guitarstudio.plugin.builtin.ToneRack}.
 */
public final class Tone {

    /** One pedal of the chain: which pedal, on/off, and its knobs (missing knobs = default). */
    public record PedalState(String id, boolean bypassed, Map<String, Float> params) {}

    public final String name;
    public final List<PedalState> pedals;

    public Tone(String name, List<PedalState> pedals) {
        this.name = name;
        this.pedals = Collections.unmodifiableList(new ArrayList<>(pedals));
    }

    public Tone renamed(String newName) { return new Tone(newName, pedals); }

    /** New pedal instances with these settings (not prepared yet). Unknown pedals are skipped. */
    public BuiltInPlugin[] build() {
        List<BuiltInPlugin> out = new ArrayList<>();
        for (PedalState ps : pedals) {
            BuiltInPlugin p;
            try {
                p = BuiltIns.create(ps.id());
            } catch (IllegalArgumentException e) {
                continue; // a pedal of a newer version of the program
            }
            for (Param prm : p.params()) {
                Float v = ps.params().get(prm.key);
                if (v != null) prm.set(v);
            }
            p.bypassed = ps.bypassed();
            out.add(p);
        }
        return out.toArray(new BuiltInPlugin[0]);
    }

    /** The settings of a playing chain, as a tone. */
    public static Tone capture(String name, BuiltInPlugin[] chain) {
        List<PedalState> list = new ArrayList<>();
        for (BuiltInPlugin p : chain) {
            Map<String, Float> m = new LinkedHashMap<>();
            for (Param prm : p.params()) m.put(prm.key, prm.get());
            list.add(new PedalState(p.id(), p.bypassed, m));
        }
        return new Tone(name, list);
    }

    // prefix.name = Blues Crunch, prefix.pedals = 3,
    // prefix.pedal.0.id = overdrive, prefix.pedal.0.bypassed = false, prefix.pedal.0.param.drive = 2.5
    public void write(Properties s, String prefix) {
        s.setProperty(prefix + "name", name);
        s.setProperty(prefix + "pedals", String.valueOf(pedals.size()));
        for (int i = 0; i < pedals.size(); i++) {
            PedalState ps = pedals.get(i);
            String k = prefix + "pedal." + i + ".";
            s.setProperty(k + "id", ps.id());
            s.setProperty(k + "bypassed", String.valueOf(ps.bypassed()));
            ps.params().forEach((key, v) -> s.setProperty(k + "param." + key, String.valueOf(v)));
        }
    }

    /** Reads what write() wrote; null when there is no tone at prefix. */
    public static Tone read(Properties s, String prefix) {
        String name = s.getProperty(prefix + "name");
        if (name == null) return null;
        int n;
        try {
            n = Integer.parseInt(s.getProperty(prefix + "pedals", "0"));
        } catch (NumberFormatException e) {
            n = 0;
        }
        List<PedalState> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String k = prefix + "pedal." + i + ".";
            String id = s.getProperty(k + "id");
            if (id == null) continue;
            Map<String, Float> m = new LinkedHashMap<>();
            String pk = k + "param.";
            for (String key : s.stringPropertyNames()) {
                if (!key.startsWith(pk)) continue;
                try {
                    m.put(key.substring(pk.length()), Float.parseFloat(s.getProperty(key)));
                } catch (NumberFormatException ignored) {
                    // a broken value: the knob keeps its default
                }
            }
            list.add(new PedalState(id, Boolean.parseBoolean(s.getProperty(k + "bypassed", "false")), m));
        }
        return new Tone(name, list);
    }

    // ---- short form for the factory tones ----

    static Tone of(String name, PedalState... pedals) { return new Tone(name, List.of(pedals)); }

    /** p("amp", "gain", 6, "bass", 5) = an amp with those knobs. */
    static PedalState p(String id, Object... keyValues) {
        Map<String, Float> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], ((Number) keyValues[i + 1]).floatValue());
        return new PedalState(id, false, m);
    }

    /** Same as p() but switched off: in the chain, ready to be stepped on. */
    static PedalState off(String id, Object... keyValues) {
        PedalState on = p(id, keyValues);
        return new PedalState(id, true, on.params());
    }
}

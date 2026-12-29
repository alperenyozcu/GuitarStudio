package guitarstudio.plugin.builtin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import guitarstudio.model.Param;
import guitarstudio.plugin.Plugin;

/** Base class for the effects that come with GuitarStudio. Their settings are plain knobs (Params). */
public abstract class BuiltInPlugin extends Plugin {

    private final String id;
    private final String name;
    private final List<Param> params = new ArrayList<>();

    protected BuiltInPlugin(String id, String name) {
        this.id = id;
        this.name = guitarstudio.i18n.Lang.tr(name); // shown in the UI
    }

    /** Stable id used in project files, e.g. "delay". */
    public String id() { return id; }

    @Override public String name() { return name; }

    public List<Param> params() { return Collections.unmodifiableList(params); }

    public Param param(String key) {
        for (Param p : params) if (p.key.equals(key)) return p;
        return null;
    }

    protected Param add(String key, String label, float min, float max, float def, String unit) {
        return add(new Param(key, label, min, max, def, unit));
    }

    protected Param addLog(String key, String label, float min, float max, float def, String unit) {
        return add(new Param(key, label, min, max, def, unit, true));
    }

    private Param add(Param p) {
        params.add(p);
        return p;
    }

    /** A fresh instance with the same settings, for rendering the export while this one keeps playing. */
    public BuiltInPlugin copy() {
        BuiltInPlugin c = BuiltIns.create(id);
        for (Param p : params) c.param(p.key).set(p.get());
        c.bypassed = bypassed;
        return c;
    }

    /** Settings beyond the knobs, for the project file (the pedal chain of a tone). */
    public void saveExtra(java.util.Properties s, String prefix) {}

    /** Reads what saveExtra() wrote. Called before prepare(). */
    public void loadExtra(java.util.Properties s, String prefix) {}

    protected static float dbToGain(float db) { return (float) Math.pow(10.0, db / 20.0); }
}

package guitarstudio.model;

import java.util.Locale;

/**
 * A knob or slider value.
 * Written by the UI thread, read by the audio thread, hence volatile.
 */
public final class Param {
    public final String key;      // name used in project files, e.g. "gain"
    public final String label;    // text shown in the UI, e.g. "Kazanç" (in the program's language, see Lang)
    public final String unit;     // "dB", "ms", "%", "Hz" or ""
    public final float min, max, defaultValue;
    public final boolean logarithmic; // for frequencies and times

    private volatile float value;

    public Param(String key, String label, float min, float max, float defaultValue, String unit, boolean logarithmic) {
        this.key = key;
        this.label = guitarstudio.i18n.Lang.tr(label);
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.unit = unit;
        this.logarithmic = logarithmic;
        this.value = defaultValue;
    }

    public Param(String key, String label, float min, float max, float defaultValue, String unit) {
        this(key, label, min, max, defaultValue, unit, false);
    }

    public float get() { return value; }

    public void set(float v) {
        if (Float.isNaN(v)) return;
        value = Math.max(min, Math.min(max, v));
    }

    /** Position in 0..1 (used for knob angle). */
    public float normalized() {
        if (logarithmic) return (float) (Math.log(value / min) / Math.log(max / min));
        return (value - min) / (max - min);
    }

    public void setNormalized(float t) {
        t = Math.max(0f, Math.min(1f, t));
        if (logarithmic) set((float) (min * Math.pow(max / min, t)));
        else set(min + t * (max - min));
    }

    public void reset() { value = defaultValue; }

    public String text() {
        float v = value;
        String number;
        if (Math.abs(v) >= 100 || unit.equals("ms") || unit.equals("Hz") || unit.equals("%")) {
            number = String.valueOf(Math.round(v));
        } else {
            number = String.format(Locale.ROOT, "%.1f", v).replace('.', guitarstudio.i18n.Lang.decimalMark());
        }
        return unit.isEmpty() ? number : number + " " + unit;
    }
}

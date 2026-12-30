package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Locale;

/** A number between two limits, in steps. */
public final class NumberSetting extends Setting<Double> {
    public final double min;
    public final double max;
    public final double step;
    public final String unit;

    public NumberSetting(String name, String description, double value, double min, double max, double step, String unit) {
        super(name, description, value);
        this.min = min;
        this.max = max;
        this.step = step;
        this.unit = unit;
    }

    public float f() {
        return value.floatValue();
    }

    public int i() {
        return (int) Math.round(value);
    }

    @Override
    protected Double check(Double v) {
        if (v == null || !Double.isFinite(v)) return defaultValue;
        double stepped = min + Math.round((v - min) / step) * step;
        // Drops the binary dust steps like 0.1 leave behind.
        return Math.max(min, Math.min(max, Math.round(stepped * 1e6) / 1e6));
    }

    public String display() {
        int digits = step >= 1 ? 0 : step >= 0.1 ? 1 : 2;
        return String.format(Locale.ROOT, "%." + digits + "f", value) + unit;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonPrimitive p) || !p.isNumber()) return false;
        set(p.getAsDouble());
        return true;
    }
}

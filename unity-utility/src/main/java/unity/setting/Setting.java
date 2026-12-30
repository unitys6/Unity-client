package unity.setting;

import com.google.gson.JsonElement;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** One adjustable value. Knows its default, how to check a value, and how to save and load itself. */
public abstract class Setting<T> {
    public final String id;
    public final String name;
    public final String description;
    public final T defaultValue;
    protected T value;
    private BooleanSupplier visible = () -> true;

    protected Setting(String name, String description, T defaultValue) {
        this.id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        this.name = name;
        this.description = description;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public T get() {
        return value;
    }

    public void set(T value) {
        this.value = check(value);
    }

    public void reset() {
        value = defaultValue;
    }

    public boolean isDefault() {
        return value.equals(defaultValue);
    }

    /** Clamps or repairs a value; null means the default. */
    protected T check(T value) {
        return value == null ? defaultValue : value;
    }

    public boolean visible() {
        return visible.getAsBoolean();
    }

    protected void visibleWhen(BooleanSupplier when) {
        visible = when;
    }

    public abstract JsonElement save();

    /** Reads a saved value. False (and unchanged) when it isn't one this setting understands. */
    public abstract boolean load(JsonElement json);

    /** Shows the setting only while a condition holds. */
    public static <S extends Setting<?>> S when(BooleanSupplier condition, S setting) {
        setting.visibleWhen(condition);
        return setting;
    }
}

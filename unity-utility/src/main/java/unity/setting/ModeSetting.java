package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;

/** One of a few enum constants. */
public final class ModeSetting<E extends Enum<E>> extends Setting<E> {
    private final List<E> values;

    public ModeSetting(String name, String description, E value) {
        super(name, description, value);
        values = List.of(value.getDeclaringClass().getEnumConstants());
    }

    public List<String> labels() {
        return values.stream().map(ModeSetting::label).toList();
    }

    public int index() {
        return value.ordinal();
    }

    public void setIndex(int index) {
        value = values.get(Math.floorMod(index, values.size()));
    }

    /** LEFT_TO_RIGHT reads "Left to right". */
    public static String label(Enum<?> constant) {
        String text = constant.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value.name());
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonPrimitive p) || !p.isString()) return false;
        for (E option : values) {
            if (option.name().equalsIgnoreCase(p.getAsString())) {
                value = option;
                return true;
            }
        }
        return false;
    }
}

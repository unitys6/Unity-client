package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One of a list that can change while the game runs, such as the files in a folder. */
public final class ChoiceSetting extends Setting<String> {
    private final Supplier<List<String>> options;
    /** Plays what's chosen, when it is and with a button beside the list. Null for what can't be heard. */
    public final Consumer<String> play;

    public ChoiceSetting(String name, String description, String value, Supplier<List<String>> options) {
        this(name, description, value, options, null);
    }

    public ChoiceSetting(String name, String description, String value, Supplier<List<String>> options, Consumer<String> play) {
        super(name, description, value);
        this.options = options;
        this.play = play;
    }

    /** What there is to choose from. What's chosen is always among them, also when it's no longer there. */
    public List<String> options() {
        List<String> now = options.get();
        if (now.contains(value)) return now;
        now = new ArrayList<>(now);
        now.add(value);
        return now;
    }

    public boolean missing() {
        return !options.get().contains(value);
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonPrimitive p) || !p.isString() || p.getAsString().length() > 260) return false;
        value = p.getAsString();
        return true;
    }
}

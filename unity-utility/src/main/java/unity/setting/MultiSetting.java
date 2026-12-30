package unity.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Any number of a fixed list of options, such as which kinds of entity to show. */
public final class MultiSetting extends Setting<Set<String>> {
    public final List<String> options;

    public MultiSetting(String name, String description, List<String> options, Set<String> chosen) {
        super(name, description, Set.copyOf(chosen));
        this.options = List.copyOf(options);
    }

    public boolean has(String option) {
        return value.contains(option);
    }

    public void toggle(String option) {
        Set<String> next = new LinkedHashSet<>(value);
        if (!next.remove(option)) next.add(option);
        set(next);
    }

    @Override
    protected Set<String> check(Set<String> v) {
        if (v == null) return defaultValue;
        Set<String> kept = new LinkedHashSet<>(v);
        kept.retainAll(options);
        return Set.copyOf(kept);
    }

    @Override
    public JsonElement save() {
        JsonArray array = new JsonArray();
        for (String option : options) if (has(option)) array.add(option);
        return array;
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonArray array)) return false;
        Set<String> chosen = new LinkedHashSet<>();
        for (JsonElement e : array) if (e instanceof JsonPrimitive p && p.isString()) chosen.add(p.getAsString());
        set(chosen);
        return true;
    }
}

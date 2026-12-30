package unity.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Any number of blocks, by id ("minecraft:obsidian"), in the order they were added. */
public final class BlocksSetting extends Setting<Set<String>> {
    public static final int MOST = 64;

    public BlocksSetting(String name, String description, Collection<String> chosen) {
        super(name, description, java.util.Collections.unmodifiableSet(new LinkedHashSet<>(chosen)));
    }

    public boolean has(String id) {
        return value.contains(id);
    }

    /** Adds a block, or takes it out. @return whether it's in now */
    public boolean toggle(String id) {
        Set<String> next = new LinkedHashSet<>(value);
        if (!next.remove(id)) next.add(id);
        set(next);
        return has(id);
    }

    @Override
    protected Set<String> check(Set<String> v) {
        if (v == null) return defaultValue;
        Set<String> kept = new LinkedHashSet<>();
        for (String id : v) if (kept.size() < MOST && id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) kept.add(id);
        return java.util.Collections.unmodifiableSet(kept);
    }

    @Override
    public JsonElement save() {
        JsonArray array = new JsonArray();
        value.forEach(array::add);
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

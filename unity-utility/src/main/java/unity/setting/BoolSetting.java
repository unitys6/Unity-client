package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class BoolSetting extends Setting<Boolean> {
    public BoolSetting(String name, String description, boolean value) {
        super(name, description, value);
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonPrimitive p) || !p.isBoolean()) return false;
        value = p.getAsBoolean();
        return true;
    }
}

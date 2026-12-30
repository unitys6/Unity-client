package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import unity.core.Keybind;

/** A key for something a module does besides switching on and off. Only works while the module is on. */
public final class KeySetting extends Setting<Integer> {
    private final Runnable action;

    public KeySetting(String name, String description, int key, Runnable action) {
        super(name, description, key);
        this.action = action;
    }

    @Override
    protected Integer check(Integer v) {
        return v == null || v < Keybind.NONE || v > Keybind.MOUSE + 7 ? Integer.valueOf(Keybind.NONE) : v;
    }

    public String label() {
        return Keybind.label(value);
    }

    public void press() {
        action.run();
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonPrimitive p) || !p.isNumber()) return false;
        set(p.getAsInt());
        return true;
    }
}

package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;

/** A button among a module's settings. Has no value, so nothing is saved. */
public final class ActionSetting extends Setting<Boolean> {
    public final String button;
    public final Runnable action;

    public ActionSetting(String name, String description, String button, Runnable action) {
        super(name, description, false);
        this.button = button;
        this.action = action;
    }

    @Override
    public JsonElement save() {
        return JsonNull.INSTANCE;
    }

    @Override
    public boolean load(JsonElement json) {
        return true;
    }
}

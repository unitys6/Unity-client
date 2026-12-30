package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;

public final class TextSetting extends Setting<String> {
    public final int maxLength;
    private boolean secret;

    public TextSetting(String name, String description, String value, int maxLength) {
        super(name, description, value);
        this.maxLength = maxLength;
    }

    /** One that isn't for others to see: shown as dots, left out of profiles and not changed by them. Its module keeps it. */
    public TextSetting secret() {
        secret = true;
        return this;
    }

    public boolean isSecret() {
        return secret;
    }

    @Override
    public void reset() {
        if (!secret) super.reset();
    }

    @Override
    protected String check(String v) {
        if (v == null) return defaultValue;
        return v.length() > maxLength ? v.substring(0, maxLength) : v;
    }

    @Override
    public JsonElement save() {
        return secret ? JsonNull.INSTANCE : new JsonPrimitive(value);
    }

    @Override
    public boolean load(JsonElement json) {
        if (secret || !(json instanceof JsonPrimitive p) || !p.isString()) return false;
        set(p.getAsString());
        return true;
    }
}

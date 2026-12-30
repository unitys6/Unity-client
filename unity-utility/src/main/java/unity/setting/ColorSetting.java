package unity.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Locale;
import unity.gui.themes.Theme;

/** A colour with opacity. One made with {@link #accent} follows the theme, keeping its own opacity. */
public final class ColorSetting extends Setting<Integer> {
    private final boolean followsAccentByDefault;
    private boolean followsAccent;

    public ColorSetting(String name, String description, int argb) {
        super(name, description, argb);
        followsAccentByDefault = false;
    }

    private ColorSetting(String name, String description, int alpha, boolean accent) {
        super(name, description, alpha << 24 | 0x2589FF);
        followsAccentByDefault = followsAccent = accent;
    }

    /** A colour that starts out following the theme's accent. */
    public static ColorSetting accent(String name, String description, int alpha) {
        return new ColorSetting(name, description, alpha, true);
    }

    @Override
    public Integer get() {
        return argb();
    }

    /** The colour to draw with. */
    public int argb() {
        return followsAccent ? value & 0xFF000000 | Theme.accent() & 0xFFFFFF : value;
    }

    /** Whether this is a colour that can follow the theme at all. */
    public boolean canFollow() {
        return followsAccentByDefault;
    }

    public boolean followsAccent() {
        return followsAccent;
    }

    public void followAccent(boolean follow) {
        if (followsAccent && !follow) value = argb();
        followsAccent = follow;
    }

    @Override
    public void set(Integer argb) {
        super.set(argb);
        followsAccent = false;
    }

    @Override
    public void reset() {
        super.reset();
        followsAccent = followsAccentByDefault;
    }

    @Override
    public boolean isDefault() {
        return followsAccent == followsAccentByDefault && value.equals(defaultValue);
    }

    @Override
    public JsonElement save() {
        String hex = String.format(Locale.ROOT, "#%08X", value);
        return new JsonPrimitive(followsAccent ? "accent" + hex : hex);
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonPrimitive p) || !p.isString()) return false;
        String text = p.getAsString();
        boolean accent = text.startsWith("accent");
        Integer parsed = parse(accent ? text.substring(6) : text);
        if (parsed == null) return false;
        value = parsed;
        followsAccent = accent;
        return true;
    }

    /** #RRGGBB or #AARRGGBB, with or without the #; null if it's neither. */
    public static Integer parse(String text) {
        String hex = text.startsWith("#") ? text.substring(1) : text;
        if (!hex.matches("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}")) return null;
        int v = (int) Long.parseLong(hex, 16);
        return hex.length() == 6 ? v | 0xFF000000 : v;
    }
}

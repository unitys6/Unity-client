package unity.core;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

/** A key or mouse button. Mouse buttons are stored as {@code MOUSE + button}. */
public final class Keybind {
    public static final int NONE = -1;
    public static final int MOUSE = 1000;

    public int key = NONE;
    /** On only while held, rather than switching each press. */
    public boolean hold;
    /** What a new key starts as; for modules that only make sense while held. */
    public boolean holdFirst;
    /** The key in a fresh install. */
    public int keyFirst = NONE;

    public Keybind first(int key, boolean hold) {
        keyFirst = key;
        holdFirst = hold;
        reset();
        return this;
    }

    public void reset() {
        key = keyFirst;
        hold = holdFirst;
    }

    public boolean isSet() {
        return key != NONE;
    }

    public void clear() {
        key = NONE;
        hold = holdFirst;
    }

    public String label() {
        return label(key);
    }

    public static String label(int key) {
        if (key == NONE) return "None";
        if (key >= MOUSE) return "Mouse " + (key - MOUSE + 1);
        return switch (key) {
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "L Shift";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "R Shift";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "L Ctrl";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "R Ctrl";
            case GLFW.GLFW_KEY_LEFT_ALT -> "L Alt";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "R Alt";
            default -> InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString().toUpperCase(java.util.Locale.ROOT);
        };
    }

    /** Reads a name such as "k", "f6", "right_shift" or "mouse4"; null when there's no such key. */
    public static Integer parse(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.equals("none")) return NONE;
        if (n.startsWith("mouse")) {
            try {
                int button = Integer.parseInt(n.substring(5)) - 1;
                return button >= 0 && button < 8 ? MOUSE + button : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        try {
            return InputConstants.getKey("key.keyboard." + n.replace('_', '.')).getValue();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

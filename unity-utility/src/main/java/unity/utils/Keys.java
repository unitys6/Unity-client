package unity.utils;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.mixin.KeyMappingAccessor;

/** Working Minecraft's own keys for the player. */
public final class Keys {
    private Keys() {}

    /** Presses or releases a key, also when it's set to toggle in the accessibility options (where a press flips it). */
    public static void set(KeyMapping key, boolean down) {
        if (key.isDown() == down) return;
        key.setDown(down);
        if (key.isDown() != down) key.setDown(true);
    }

    /** Presses a key once. Minecraft does with it whatever it does when you press it, on its next tick. */
    public static void click(KeyMapping key) {
        KeyMappingAccessor k = (KeyMappingAccessor) key;
        if (k.unity$clicks() == 0) k.unity$clicks(1);
    }

    /** Whether a key or mouse button is held down, counted as {@link unity.core.Keybind} does. */
    public static boolean held(int key) {
        if (key < 0) return false;
        if (key >= unity.core.Keybind.MOUSE) return GLFW.glfwGetMouseButton(UnityClient.mc().getWindow().handle(), key - unity.core.Keybind.MOUSE) == GLFW.GLFW_PRESS;
        return InputConstants.isKeyDown(UnityClient.mc().getWindow(), key);
    }

    /** Whether the key is physically held, whatever screen is open. */
    public static boolean held(KeyMapping key) {
        InputConstants.Key bound = KeyBindingHelper.getBoundKeyOf(key);
        if (bound.getValue() < 0) return false;
        long window = UnityClient.mc().getWindow().handle();
        return switch (bound.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, bound.getValue()) == GLFW.GLFW_PRESS;
            case KEYSYM -> InputConstants.isKeyDown(UnityClient.mc().getWindow(), bound.getValue());
            case SCANCODE -> false;
        };
    }
}

package unity.core;

import java.util.HashSet;
import java.util.Set;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.modules.Module;
import unity.setting.KeySetting;
import unity.setting.Setting;

/** Runs module keybinds and the keys among their settings. Fed by the keyboard and mouse mixins; only acts in the world, never in a screen. */
public final class KeybindManager {
    /** Hold-binds currently pressed, so a release is honoured even if a screen opened meanwhile. */
    private final Set<Module> held = new HashSet<>();

    public void input(int key, int action) {
        if (key == Keybind.NONE || action == GLFW.GLFW_REPEAT) return;
        boolean down = action == GLFW.GLFW_PRESS;
        if (down && (UnityClient.mc().screen != null || UnityClient.mc().player == null)) return;
        for (Module module : UnityClient.get().modules.all()) {
            if (down && module.isEnabled()) for (Setting<?> s : module.settings()) if (s instanceof KeySetting k && k.get() == key) k.press();
            if (module.bind.key != key) continue;
            if (module.bind.hold) {
                if (down) {
                    held.add(module);
                    module.setEnabled(true);
                } else if (held.remove(module)) {
                    module.setEnabled(false);
                }
            } else if (down) {
                module.toggle();
            }
        }
    }

    /** Other modules on the same key, so the interface can point out a clash. */
    public Module clash(Module module) {
        if (!module.bind.isSet()) return null;
        for (Module other : UnityClient.get().modules.all()) if (other != module && other.bind.key == module.bind.key) return other;
        return null;
    }
}

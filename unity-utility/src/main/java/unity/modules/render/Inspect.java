package unity.modules.render;

import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.items.Showing;
import unity.setting.KeySetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "inspect", name = "Inspect", category = Category.RENDER, icon = "rotate-3d", shelved = true, since = "2.1", description = "Press a key to show off the item you're holding. Only you see it.")
public final class Inspect extends Module {
    /** One of the ways to show it, or another one each time. */
    public enum Way { TURN, SIDES, TOSS, WHEEL, ANY }

    private final ModeSetting<Way> way = add(new ModeSetting<>("How", "Turn: once around. Sides: first one, then the other. Toss: up into the air and caught again. Wheel: over its edge. Any: another one each time.", Way.SIDES));
    private final NumberSetting seconds = add(new NumberSetting("Duration", "Until it's back in your hand.", 2.4, 0.8, 6, 0.2, " s"));
    private int last = -1;

    public Inspect() {
        add(new KeySetting("Key", "Press it with something in your hand.", GLFW.GLFW_KEY_H, this::show));
    }

    public void show() {
        if (mc.player == null || mc.player.getMainHandItem().isEmpty()) return;
        // A knife has tricks of its own.
        Knives knives = UnityClient.get().modules.get(Knives.class);
        if (knives.isEnabled() && knives.knife(mc.player.getMainHandItem())) {
            knives.inspect();
            return;
        }
        Showing.Style[] all = Showing.Style.values();
        if (way.get() == Way.ANY) last = (last + 1 + (int) (Math.random() * (all.length - 1))) % all.length;
        else last = way.get().ordinal();
        Showing.start(all[last], seconds.get());
    }
}

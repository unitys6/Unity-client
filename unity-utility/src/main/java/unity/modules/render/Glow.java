package unity.modules.render;

import net.minecraft.world.level.GameType;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.effects.GlowPass;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "item-glow", name = "Item Glow", category = Category.RENDER, icon = "sparkles", description = "A line of light around your hands and what you hold.", since = "1.2")
public final class Glow extends Module {
    private final ColorSetting color = add(ColorSetting.accent("Colour", "Of the light.", 0xFF));
    private final BoolSetting flow = add(new BoolSetting("Flowing", "The light drifts between two colours.", false));
    private final ColorSetting second = add(Setting.when(flow::get, new ColorSetting("Second colour", "What it drifts into.", 0xFFB9A8FF)));
    private final NumberSetting line = add(new NumberSetting("Line width", "Of the crisp edge, in pixels on a 1080p screen. 0 for none.", 2, 0, 8, 0.5, " px"));
    private final NumberSetting size = add(new NumberSetting("Glow size", "How far the light reaches.", 18, 0, 60, 1, " px"));
    private final NumberSetting strength = add(new NumberSetting("Glow strength", "How bright it is.", 80, 5, 100, 5, "%"));
    private final NumberSetting fill = add(new NumberSetting("Tint", "How much of the colour lies on the item itself.", 0, 0, 80, 5, "%"));

    /** Called right after Minecraft has drawn the hands, while they're all there is in the depth buffer. */
    public void afterHands(boolean asleep) {
        if (!isEnabled() || asleep || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson() || mc.gameMode == null || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) return;
        GlowPass.hands(new GlowPass.Look(color.argb(), flow.get() ? second.argb() : color.argb(), line.f(), size.f(), strength.f() / 100, fill.f() / 100));
    }
}

package unity.modules.render;

import org.joml.Vector4f;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "glint", name = "Enchantment Glint", category = Category.RENDER, icon = "wand-sparkles", description = "Your own colour for the shimmer on enchanted items and armour.", since = "1.2")
public final class Glint extends Module {
    /** The hue of Minecraft's glint textures: dividing by it leaves the pattern in white. */
    private static final float RED = 0.655f, GREEN = 0.333f, BLUE = 1;
    /** How much brighter a white glint would look than Minecraft's purple one. */
    private static final float EVEN = 0.6f;

    private final ColorSetting color = add(ColorSetting.accent("Colour", "Of the shimmer.", 0xFF));
    private final BoolSetting flow = add(new BoolSetting("Flowing", "Drifts between two colours.", false));
    private final ColorSetting second = add(Setting.when(flow::get, new ColorSetting("Second colour", "What it drifts into.", 0xFFB9A8FF)));
    private final NumberSetting strength = add(new NumberSetting("Strength", "How bright it is. 0 for no shimmer at all.", 100, 0, 300, 10, "%"));

    /** What the glint is multiplied with, or null to leave it as it is. */
    public Vector4f tint() {
        if (!isEnabled()) return null;
        int c = color.argb();
        if (flow.get()) c = Theme.mix(c, second.argb(), 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() % 6283 / 1000.0));
        float k = strength.f() / 100 * EVEN / 255;
        return new Vector4f((c >> 16 & 255) * k / RED, (c >> 8 & 255) * k / GREEN, (c & 255) * k / BLUE, 1);
    }
}

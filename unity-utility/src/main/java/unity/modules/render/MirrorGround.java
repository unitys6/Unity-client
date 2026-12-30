package unity.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.joml.Vector4f;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.Projector;
import unity.rendering.effects.MirrorPass;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "mirror-ground", name = "Mirror Ground", category = Category.RENDER, icon = "droplets", since = "2.1", description = "The ground looks wet and mirrors the sky, the land and you, as after heavy rain.")
public final class MirrorGround extends Module {
    private final NumberSetting strength = add(new NumberSetting("Mirror", "How clearly it reflects.", 85, 10, 100, 5, "%"));
    private final NumberSetting dark = add(new NumberSetting("Wetness", "Wet ground is darker.", 25, 0, 70, 5, "%"));
    private final NumberSetting ripples = add(new NumberSetting("Ripples", "How much the water moves. 0 is a still mirror.", 20, 0, 100, 5, "%"));
    private final BoolSetting rain = add(new BoolSetting("Only in rain", "Dry ground while the sky is clear.", false));
    private float open = 1, wet = 1;
    private long last;

    /** Called when the world is drawn, before the hands are. */
    public void apply() {
        if (!isEnabled() || mc.level == null) return;
        long now = System.nanoTime();
        float step = Math.min(0.2f, (now - last) / 1e9f) * 1.5f;
        last = now;
        // Under a roof the sky fades out of the ground, and it comes back outside.
        var at = Projector.camera();
        BlockPos pos = BlockPos.containing(at.x, at.y, at.z);
        boolean sky = mc.level.dimensionType().hasSkyLight() && mc.level.getBrightness(LightLayer.SKY, pos) > 3;
        open = toward(open, sky ? 1 : 0, step);
        wet = toward(wet, !rain.get() || mc.level.isRaining() ? 1 : 0, step * 0.4f);
        if (wet <= 0.01f) return;
        Vector4f fog = Projector.haze();
        int color = open < 0.5f ? -1 : Math.round(Math.clamp(fog.x, 0, 1) * 255) << 16 | Math.round(Math.clamp(fog.y, 0, 1) * 255) << 8 | Math.round(Math.clamp(fog.z, 0, 1) * 255);
        float ease = Math.abs(open - 0.5f) * 2;
        MirrorPass.apply(strength.f() / 100 * wet * (color < 0 ? 1 : ease), dark.f() / 100 * wet, ripples.f() / 100 * 0.055f, color, (System.currentTimeMillis() % 6_283_185) / 1000f);
    }

    private static float toward(float now, float to, float step) {
        return to > now ? Math.min(to, now + step) : Math.max(to, now - step);
    }
}

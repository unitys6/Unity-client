package unity.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.joml.Vector3f;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.Projector;
import unity.rendering.effects.BouncePass;
import unity.setting.NumberSetting;

@ModuleInfo(id = "shaders", name = "Shaders", category = Category.RENDER, icon = "aperture", shelved = true, since = "2.1", description = "Soft shade in corners, shadows of the sun, and light that lamps and bright walls throw onto what's beside them. Colour Grading does the colours.")
public final class Shaders extends Module {
    private final NumberSetting corners = add(new NumberSetting("Corners", "How dark it gets where things meet.", 60, 0, 100, 5, "%"));
    private final NumberSetting shadows = add(new NumberSetting("Sun shadows", "Of what stands in the sun's way, or in the moon's. Only what's on the screen can throw one.", 45, 0, 100, 5, "%"));
    private final NumberSetting bounce = add(new NumberSetting("Bounced light", "What bright surfaces pass on.", 70, 0, 200, 5, "%"));
    private final NumberSetting reach = add(new NumberSetting("Reach", "How far around each place it looks.", 1.4, 0.4, 4, 0.2, " m"));

    /** Called when the world is drawn, before the hands are. */
    public void apply() {
        if (!isEnabled() || mc.level == null) return;
        BouncePass.apply(corners.f() / 100, shadows.f() / 100, bounce.f() / 100, reach.f(), sun());
    }

    /** Towards the sun, or the moon at night, and nowhere where neither gets to. */
    private Vector3f sun() {
        var at = Projector.camera();
        if (!mc.level.dimensionType().hasSkyLight() || mc.level.isRaining() || mc.level.getBrightness(LightLayer.SKY, BlockPos.containing(at.x, at.y, at.z)) < 4) return new Vector3f();
        double d = Math.floorMod(mc.level.getDayTime(), 24_000L) / 24_000.0 - 0.25;
        d -= Math.floor(d);
        double angle = (d * 2 + 0.5 - Math.cos(d * Math.PI) / 2) / 3 * Math.PI * 2;
        Vector3f sun = new Vector3f((float) -Math.sin(angle), (float) Math.cos(angle), 0);
        if (sun.y < 0) sun.negate();
        // Close to the horizon every blade of grass would throw one across the land.
        return sun.y < 0.12f ? new Vector3f() : sun.add(0, 0, 0.12f).normalize();
    }
}

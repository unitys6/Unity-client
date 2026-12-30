package unity.modules.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.effects.GlowPass;
import unity.setting.*;

/** Light around your own figure, for when you see it: from behind, in front, or from Freecam. */
@ModuleInfo(id = "player-glow", name = "Glowing Outline", category = Category.RENDER, icon = "sun", since = "2.1", description = "A soft gradient glow around your own player, seen in third person and from Freecam. Others don't see it.")
public final class PlayerGlow extends Module {
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the light.", 0xFF55DCF5));
    private final ColorSetting second = add(new ColorSetting("Second colour", "The one it flows into.", 0xFFF3B8FF));
    private final NumberSetting line = add(new NumberSetting("Line", "Width of the edge, in pixels on a 1080p screen.", 2, 0, 6, 0.5, " px"));
    private final NumberSetting size = add(new NumberSetting("Glow size", "How far the light reaches, likewise.", 18, 0, 60, 1, " px"));
    private final NumberSetting strength = add(new NumberSetting("Glow strength", "How bright it is.", 85, 5, 100, 5, "%"));
    private final NumberSetting fill = add(new NumberSetting("Tint", "How much of the colour lies on you.", 10, 0, 80, 5, "%"));
    private boolean lit;

    /** Gives your figure its light when it's about to be drawn. */
    public void glow(Entity entity, EntityRenderState state) {
        if (!isEnabled() || entity != mc.player || entity.isInvisible()) return;
        // The outline picture is made of plain colours: white takes on whatever the light has.
        state.outlineColor = 0xFFFFFFFF;
        lit = true;
    }

    public boolean glows() {
        return isEnabled() && lit;
    }

    /** Called when {@code shapes} holds everything that glows. */
    public void light(RenderTarget shapes) {
        GlowPass.entities(shapes, new GlowPass.Look(color.argb(), second.argb(), line.f(), size.f(), strength.f() / 100, fill.f() / 100));
        lit = false;
    }
}

package unity.modules.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.Projector;
import unity.rendering.WorldCanvas;
import unity.rendering.effects.GlowPass;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.utils.Entities;

@ModuleInfo(id = "esp", name = "ESP", category = Category.RENDER, icon = "scan-eye", description = "Outlines entities the server has sent you, so they stand out from the scenery.")
public final class Esp extends Module {
    public enum Mode { BOX, CORNERS, FRAME, GLOW }

    private final MultiSetting entities = add(Entities.filter(Entities.PLAYERS, Entities.FRIENDS));
    private final ModeSetting<Mode> mode = add(new ModeSetting<>("Render mode", "Box draws every edge, Corners only the corners, Frame a flat frame on screen, Glow a light around the body.", Mode.CORNERS));
    private final ColorSetting color = add(ColorSetting.accent("Player colour", "Players without a colour of their own in DeepScan. Other kinds have fixed colours.", 0xFF));
    private final BoolSetting outline = add(new BoolSetting("Outline", "Draws the lines.", true));
    private final NumberSetting width = add(Setting.when(outline::get, new NumberSetting("Line width", "In pixels on a 1080p screen.", 2, 1, 6, 0.5, " px")));
    private final BoolSetting fill = add(new BoolSetting("Fill", "Tints the space inside, fading upwards.", true));
    private final NumberSetting fillOpacity = add(Setting.when(fill::get, new NumberSetting("Fill opacity", "Strength of the tint.", 18, 2, 80, 1, "%")));
    private final NumberSetting size = add(Setting.when(() -> mode.get() == Mode.GLOW, new NumberSetting("Glow size", "How far the light reaches, in pixels on a 1080p screen.", 14, 0, 60, 1, " px")));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "Of the lines.", 100, 10, 100, 5, "%"));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away to draw.", 128, 8, 512, 8, " m"));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Also shows entities behind blocks.", true));
    private final float[] point = new float[3];
    /** Whether anything glows in the frame being drawn. */
    private boolean lit;

    public Esp() {
        on(Events.WorldRender.class, e -> {
            if (mode.get() == Mode.FRAME || mode.get() == Mode.GLOW) return;
            WorldCanvas c = e.canvas();
            c.throughWalls(walls.get());
            for (Entity entity : mc.level.entitiesForRendering()) {
                // Player ESP has a box of its own for them.
                if (!Entities.shown(entity, entities, distance.get()) || UnityClient.get().modules.get(PlayerEsp.class).draws(entity)) continue;
                AABB box = Entities.box(entity, e.partialTick()).inflate(0.06);
                int base = Entities.color(entity, color);
                if (fill.get()) c.fill(box, Theme.fade(base, fillOpacity.f() / 100), Theme.fade(base, fillOpacity.f() / 400));
                if (!outline.get()) continue;
                int line = Theme.fade(base, opacity.f() / 100);
                if (mode.get() == Mode.BOX) c.edges(box, width.f(), line);
                else c.corners(box, 0.25f, width.f(), line);
            }
        });
        on(Events.HudRender.class, e -> {
            if (mode.get() != Mode.FRAME) return;
            float partial = e.delta().getGameTimeDeltaPartialTick(true);
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (Entities.shown(entity, entities, distance.get()) && (walls.get() || mc.player.hasLineOfSight(entity))) frame(e.canvas(), entity, partial);
            }
        });
    }

    /** Whether shapes are lit by Unity this frame, rather than outlined by Minecraft. */
    public boolean glows() {
        return isEnabled() && mode.get() == Mode.GLOW;
    }

    /** Gives an entity that's about to be drawn its light. */
    public void glow(Entity entity, EntityRenderState state) {
        if (glows() && Entities.shown(entity, entities, distance.get()) && (walls.get() || mc.player.hasLineOfSight(entity))) state.outlineColor = Entities.color(entity, color) | 0xFF000000;
        lit |= state.appearsGlowing();
    }

    /** Called when the world is drawn and {@code shapes} holds every glowing entity in its colour. */
    public void light(RenderTarget shapes) {
        if (lit) GlowPass.entities(shapes, new GlowPass.Look(0xFFFFFF | Math.round(opacity.f() * 2.55f) << 24, 0xFFFFFF | Math.round(opacity.f() * 2.55f) << 24, outline.get() ? width.f() : 0, size.f(), 0.85f, fill.get() ? fillOpacity.f() / 100 : 0));
        lit = false;
    }

    /** The smallest upright rectangle around the hitbox as it appears on screen. */
    private void frame(Canvas c, Entity entity, float partial) {
        AABB b = Entities.box(entity, partial);
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            if (!Projector.project((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ, c.scale(), point)) return;
            x0 = Math.min(x0, point[0]);
            y0 = Math.min(y0, point[1]);
            x1 = Math.max(x1, point[0]);
            y1 = Math.max(y1, point[1]);
        }
        int base = Entities.color(entity, color);
        if (fill.get()) c.gradientV(x0, y0, x1 - x0, y1 - y0, 2, Theme.fade(base, fillOpacity.f() / 400), Theme.fade(base, fillOpacity.f() / 100));
        if (outline.get()) c.stroke(x0, y0, x1 - x0, y1 - y0, 2, width.f() / 2, Theme.fade(base, opacity.f() / 100));
    }
}

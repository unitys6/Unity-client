package unity.modules.render;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.*;
import unity.utils.Entities;

/** Shows the box a hit has to land in, and whether it would. It changes neither the box nor your reach. */
@ModuleInfo(id = "hitbox", name = "Hitbox", category = Category.RENDER, icon = "scan", since = "2.1", description = "Draws the hitbox of players and mobs, and changes its colour when you're close enough to hit them. Only shows it: your reach stays the same.")
public final class Hitbox extends Module {
    private final MultiSetting entities = add(Entities.filter(Entities.PLAYERS, Entities.FRIENDS, Entities.HOSTILE, Entities.ANIMALS));
    private final ColorSetting color = add(new ColorSetting("Colour", "Out of your reach.", 0xD0F1F5FC));
    private final ColorSetting near = add(new ColorSetting("In reach", "When a hit would land from where you stand.", 0xFFF5B83D));
    private final ColorSetting aimed = add(new ColorSetting("Aimed at", "When your crosshair is on it as well.", 0xFFF2555A));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 2, 1, 6, 0.5, " px"));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid it looks while in reach.", 10, 0, 60, 2, "%"));
    private final BoolSetting eyes = add(new BoolSetting("Eye line", "A line at the height of their eyes.", false));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away to draw.", 32, 4, 128, 4, " m"));

    public Hitbox() {
        on(Events.WorldRender.class, e -> {
            WorldCanvas c = e.canvas();
            c.throughWalls(false);
            Vec3 eye = mc.player.getEyePosition(e.partialTick());
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!Entities.shown(entity, entities, distance.get()) || entity.isInvisibleTo(mc.player)) continue;
                AABB box = Entities.box(entity, e.partialTick());
                boolean reach = reaches(eye, box);
                int own = !reach ? color.argb() : mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == entity ? aimed.argb() : near.argb();
                if (reach && fill.get() > 0) c.fill(box, Theme.fade(own, fill.f() / 100), Theme.fade(own, fill.f() / 100));
                c.edges(box, width.f(), own);
                if (!eyes.get()) continue;
                double y = box.minY + entity.getEyeHeight();
                c.edges(new AABB(box.minX, y, box.minZ, box.maxX, y, box.maxZ), width.f(), own);
            }
        });
    }

    /** Whether some part of a box is close enough for Minecraft to let you hit it. */
    public static boolean reaches(Vec3 eye, AABB box) {
        double range = mc.player.entityInteractionRange();
        return box.distanceToSqr(eye) <= range * range;
    }
}

package unity.modules.render;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.utils.Entities;

@ModuleInfo(id = "tracers", name = "Tracers", category = Category.RENDER, icon = "route", description = "Lines from you to the entities around you.")
public final class Tracers extends Module {
    public enum Start { CROSSHAIR, FEET }

    public enum Target { FEET, MIDDLE, HEAD }

    private final MultiSetting entities = add(Entities.filter(Entities.PLAYERS));
    private final ColorSetting color = add(ColorSetting.accent("Colour", "Players without a colour of their own.", 0xD0));
    private final NumberSetting width = add(new NumberSetting("Width", "In pixels on a 1080p screen.", 1.5, 1, 6, 0.5, " px"));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away to draw.", 256, 8, 512, 8, " m"));
    private final ModeSetting<Start> start = add(new ModeSetting<>("From", "Where the lines begin.", Start.CROSSHAIR));
    private final ModeSetting<Target> target = add(new ModeSetting<>("To", "Which part of the entity they reach.", Target.MIDDLE));
    private final BoolSetting fade = add(new BoolSetting("Fade with distance", "Far away entities get fainter lines.", true));

    public Tracers() {
        on(Events.WorldRender.class, e -> {
            e.canvas().throughWalls(true);
            Vec3 from = start.get() == Start.CROSSHAIR ? e.canvas().eye() : mc.player.getPosition(e.partialTick());
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!Entities.shown(entity, entities, distance.get())) continue;
                Vec3 to = entity.getPosition(e.partialTick()).add(0, entity.getBbHeight() * (target.get() == Target.FEET ? 0 : target.get() == Target.MIDDLE ? 0.5 : 1), 0);
                int line = Theme.fade(Entities.color(entity, color), (color.argb() >>> 24) / 255f);
                if (fade.get()) line = Theme.fade(line, 1 - 0.75f * (float) Math.min(1, entity.distanceTo(mc.player) / distance.get()));
                e.canvas().tracer(from, to.x, to.y, to.z, width.f(), Theme.fade(line, 0.35f), line);
            }
        });
    }
}

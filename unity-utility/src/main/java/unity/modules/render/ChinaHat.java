package unity.modules.render;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.rendering.WorldCanvas;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "china-hat", name = "China Hat", category = Category.RENDER, icon = "triangle", description = "A glowing conical hat above your head. Only you can see it.")
public final class ChinaHat extends Module {
    private final ColorSetting top = add(ColorSetting.accent("Tip colour", "At the point.", 0xD0));
    private final ColorSetting rim = add(new ColorSetting("Rim colour", "Around the edge.", 0x7045B6FF));
    private final NumberSetting radius = add(new NumberSetting("Radius", "Width of the brim.", 0.62, 0.3, 1.2, 0.02, " m"));
    private final NumberSetting height = add(new NumberSetting("Height", "From brim to tip.", 0.3, 0.1, 0.8, 0.02, " m"));
    private final BoolSetting edge = add(new BoolSetting("Edge line", "A bright line around the brim.", true));
    private final BoolSetting others = add(new BoolSetting("On other players", "Gives everyone in view a hat too.", false));
    private final BoolSetting firstPerson = add(new BoolSetting("In first person", "Shows the brim at the top of your own view.", false));

    public ChinaHat() {
        on(Events.WorldRender.class, e -> {
            e.canvas().throughWalls(false);
            for (Player player : mc.level.players()) {
                boolean self = player == mc.player;
                if (self ? mc.options.getCameraType().isFirstPerson() && !firstPerson.get() : !others.get()) continue;
                if (!player.isInvisible() && !player.isSpectator()) hat(e.canvas(), player, e.partialTick());
            }
        });
    }

    private void hat(WorldCanvas c, Player player, float partial) {
        Vec3 at = player.getPosition(partial);
        double y = at.y + player.getEyeHeight() + (player.isCrouching() ? 0.12 : 0.24), r = radius.get();
        final int n = 48;
        // A slow turn of light around the brim keeps it from looking like a flat cone.
        double spin = (System.currentTimeMillis() % 6000) / 6000.0 * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            double ax = at.x + Math.cos(a) * r, az = at.z + Math.sin(a) * r, bx = at.x + Math.cos(b) * r, bz = at.z + Math.sin(b) * r;
            int ca = lit(a - spin), cb = lit(b - spin);
            c.quad(at.x, y + height.get(), at.z, top.argb(), ax, y, az, ca, bx, y, bz, cb, at.x, y + height.get(), at.z, top.argb());
            if (edge.get()) c.line(ax, y, az, bx, y, bz, 2, Theme.alpha(ca, 0xFF), Theme.alpha(cb, 0xFF));
        }
    }

    private int lit(double angle) {
        return Theme.mix(rim.argb(), Theme.alpha(0xFFFFFF, rim.argb() >>> 24), (float) Math.pow(Math.max(0, Math.cos(angle)), 4) * 0.6f);
    }
}

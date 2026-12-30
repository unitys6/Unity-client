package unity.modules.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldShapes;
import unity.rendering.WorldShapes.Plane;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "shockwave", name = "Shockwave", category = Category.RENDER, icon = "target", description = "Rings of light running over the ground when you jump, land or hit something.", since = "1.2")
public final class Shockwave extends Module {
    private record Wave(Vec3 at, long since, double size, double turn) {}

    private static final String JUMP = "Jumping", LAND = "Landing", HIT = "Hitting";
    private final MultiSetting when = add(new MultiSetting("When", "What sets one off.", List.of(JUMP, LAND, HIT), Set.of(JUMP, LAND, HIT)));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the rings.", 0xFFF1F5FC));
    private final ColorSetting second = add(ColorSetting.accent("Second colour", "Of the light between them.", 0xC0));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far they run. A long fall makes it larger.", 2.4, 0.5, 8, 0.1, " m"));
    private final NumberSetting seconds = add(new NumberSetting("Duration", "Until it's gone.", 0.9, 0.2, 3, 0.1, " s"));
    private final BoolSetting moon = add(new BoolSetting("Moon", "Unity's moon in the middle.", true));
    private final List<Wave> waves = new ArrayList<>();
    private boolean ground = true;
    private double highest;

    public Shockwave() {
        on(Events.WorldChange.class, e -> {
            waves.clear();
            ground = true;
        });
        on(Events.Tick.class, e -> watch());
        on(Events.Attack.class, e -> {
            if (when.has(HIT)) add(e.target().position(), 0.8);
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    @Override
    protected void onDisable() {
        waves.clear();
    }

    private void watch() {
        Vec3 at = mc.player.position();
        boolean now = mc.player.onGround(), carried = mc.player.isPassenger() || mc.player.isFallFlying() || mc.player.isInWater() || mc.player.getAbilities().flying;
        if (ground && !now && !carried && mc.player.getDeltaMovement().y > 0.1 && when.has(JUMP)) add(new Vec3(at.x, Math.floor(at.y + 0.01), at.z), 0.75);
        if (!ground && now) {
            double fell = highest - at.y;
            if (fell > 0.6 && when.has(LAND)) add(at, Math.min(2, 0.9 + fell * 0.05));
        }
        highest = now || carried ? at.y : Math.max(highest, at.y);
        ground = now;
    }

    /** Sets one off. {@code size} 1 is as large as chosen. */
    public void add(Vec3 at, double size) {
        waves.add(new Wave(at, System.nanoTime(), size, Math.random() * Math.PI * 2));
        if (waves.size() > 24) waves.remove(0);
    }

    private void draw(WorldCanvas c) {
        long now = System.nanoTime();
        waves.removeIf(w -> now - w.since > seconds.get() * 1e9);
        c.throughWalls(false);
        for (Wave w : waves) {
            double t = (now - w.since) / 1e9 / seconds.get(), out = 1 - Math.pow(1 - t, 3), r = radius.get() * w.size;
            float fade = (float) (1 - t * t);
            Plane p = Plane.ground(w.at.x, w.at.y + 0.025, w.at.z);
            int light = Theme.fade(color.argb(), fade), glow = Theme.fade(second.argb(), fade);
            double first = r * out;
            // The light trails behind the first ring.
            WorldShapes.disc(c, p, first * 0.62, first, glow & 0xFFFFFF, Theme.fade(glow, 0.55f));
            WorldShapes.disc(c, p, first, first * 1.10, Theme.fade(glow, 0.40f), glow & 0xFFFFFF);
            WorldShapes.ring(c, p, first, 0.035, light);
            double later = Math.max(0, (t - 0.10) / 0.90);
            if (later > 0) WorldShapes.ring(c, p, r * 0.74 * (1 - Math.pow(1 - later, 3)), 0.022, Theme.fade(light, 0.7f));
            // The disc in the middle turns slowly while it opens.
            double disc = r * 0.34 * Math.min(1, out * 1.5), turn = w.turn + out * 1.2;
            WorldShapes.disc(c, p, 0, disc, Theme.fade(0xB0080B12, fade), Theme.fade(0x60080B12, fade));
            WorldShapes.ring(c, p, disc, 0.03, light);
            WorldShapes.ticks(c, p, disc * 1.12, disc * 1.26, 0.022, 8, turn, light);
            if (moon.get()) WorldShapes.moon(c, p, disc * 0.52, turn * 0.4, light);
        }
    }

    /** Waves under way at the moment. */
    public int count() {
        return waves.size();
    }
}

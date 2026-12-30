package unity.modules.render;

import net.minecraft.resources.Identifier;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.Movement;
import unity.rendering.pictures.Painted;
import unity.rendering.wear.Flight;
import unity.rendering.wear.WingKind;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "wings", name = "Wings", category = Category.RENDER, icon = "feather", since = "2.0", description = "Wings on your back that fold when you stand, beat when you jump and spread when you glide: angel, dragon, butterfly, fairy, energy or crystal. Only on your screen, and they don't make you fly.")
public final class Wings extends Module {
    /** How they're drawn in this frame. */
    public record Look(WingKind kind, Identifier paint, Flight flight, float size, boolean bright, float time) {}

    private record Wish(WingKind kind, int first, int second) {}

    private static final Painted<Wish> PAINTED = new Painted<>("wings", 6, w -> new Painted.Pixels(WingKind.SIZE, WingKind.SIZE, w.kind.paint(w.first, w.second)));

    private final ModeSetting<WingKind> kind = add(new ModeSetting<>("Kind", "Which ones.", WingKind.DRAGON));
    private final BoolSetting own = add(new BoolSetting("Own colours", "Instead of the ones they come with.", false));
    private final ColorSetting first = add(Setting.when(own::get, new ColorSetting("Colour", "The main one.", 0xFF2589FF)));
    private final ColorSetting second = add(Setting.when(own::get, new ColorSetting("Second colour", "The other one.", 0xFF0B1024)));
    private final NumberSetting size = add(new NumberSetting("Size", "How large they are.", 100, 50, 160, 5, "%"));
    private final NumberSetting beat = add(new NumberSetting("Beating", "How quickly they beat.", 100, 25, 250, 5, "%"));
    private final BoolSetting bright = add(new BoolSetting("Bright in the dark", "Fairy, energy and crystal ones always are.", false));
    private final BoolSetting covers = add(new BoolSetting("In place of the elytra", "The elytra you wear isn't drawn under them.", true));

    private final Flight flight = new Flight();
    private final Movement movement = new Movement();
    private float time;

    public boolean covers() {
        return isEnabled() && covers.get();
    }

    /** The wings in this frame, or null while they're off or being painted the first time. */
    public Look look() {
        if (!isEnabled()) return null;
        WingKind k = kind.get();
        Identifier paint = PAINTED.get(new Wish(k, own.get() ? first.get() : k.first, own.get() ? second.get() : k.second));
        if (paint == null) paint = PAINTED.like(w -> w.kind == k);
        if (paint == null) return null;
        Movement.Now now = movement.next();
        if (now != null && now.dt() > 0) {
            float dt = Math.min(now.dt(), 0.1f);
            time += dt;
            boolean ground = mc.player.onGround() || mc.player.isInWater() || mc.player.isPassenger() || mc.player.onClimbable();
            flight.move(dt, new Flight.Doing(ground, mc.player.isFallFlying(), mc.player.isCrouching(), -now.down(), (float) Math.hypot(now.left(), now.back())), k.beat * beat.f() / 100);
        }
        return new Look(k, paint, flight, size.f() / 100, bright.get(), time);
    }

    public Flight flight() {
        return flight;
    }
}

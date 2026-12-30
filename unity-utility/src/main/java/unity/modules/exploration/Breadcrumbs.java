package unity.modules.exploration;

import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "breadcrumbs", name = "Breadcrumbs", category = Category.EXPLORATION, icon = "waypoints", description = "A trail along the way you came, so you can find your way back.")
public final class Breadcrumbs extends Module {
    private static final int MAX = 20_000;

    private final ColorSetting color = add(ColorSetting.accent("Colour", "Of the newest part.", 0xE0));
    private final NumberSetting width = add(new NumberSetting("Width", "In pixels on a 1080p screen.", 2, 1, 6, 0.5, " px"));
    private final NumberSetting length = add(new NumberSetting("Length", "How much of the trail is kept, in points a block or so apart.", 2000, 100, MAX, 100, ""));
    private final NumberSetting range = add(new NumberSetting("Draw distance", "Only draws the parts this close to you.", 160, 16, 512, 16, " m"));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Also shows the trail behind blocks.", true));
    // A ring of points; a NaN starts a new stretch (after a teleport).
    private final float[] xs = new float[MAX], ys = new float[MAX], zs = new float[MAX];
    private int start, count;
    private String place = "";

    public Breadcrumbs() {
        add(new ActionSetting("Trail", "Forgets the way you came.", "Clear", () -> count = 0));
        on(Events.Tick.class, e -> {
            String here = UnityClient.get().session.place() + UnityClient.get().session.dimension();
            if (!here.equals(place)) {
                place = here;
                count = 0;
            }
            Vec3 p = mc.player.position();
            if (count > 0) {
                int last = (start + count - 1) % MAX;
                double d = square(xs[last] - p.x) + square(ys[last] - p.y) + square(zs[last] - p.z);
                if (d < 0.8) return;
                if (d > 100) push(Float.NaN, 0, 0);
            }
            push((float) p.x, (float) p.y + 0.08f, (float) p.z);
            while (count > length.i()) {
                start = (start + 1) % MAX;
                count--;
            }
        });
        on(Events.WorldRender.class, e -> {
            e.canvas().throughWalls(walls.get());
            Vec3 eye = e.canvas().camera();
            double max = range.get() * range.get();
            for (int i = 1; i < count; i++) {
                int a = (start + i - 1) % MAX, b = (start + i) % MAX;
                if (Float.isNaN(xs[a]) || Float.isNaN(xs[b]) || square(xs[b] - eye.x) + square(ys[b] - eye.y) + square(zs[b] - eye.z) > max) continue;
                float age = 0.25f + 0.75f * i / count;
                e.canvas().line(xs[a], ys[a], zs[a], xs[b], ys[b], zs[b], width.f(), Theme.fade(color.argb(), age));
            }
        });
    }

    private void push(float x, float y, float z) {
        int at = (start + count) % MAX;
        xs[at] = x;
        ys[at] = y;
        zs[at] = z;
        if (count < MAX) count++;
        else start = (start + 1) % MAX;
    }

    private static double square(double v) {
        return v * v;
    }

    /** Points in the trail. */
    public int points() {
        return count;
    }
}

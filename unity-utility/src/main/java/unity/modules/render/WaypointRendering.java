package unity.modules.render;

import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.rendering.Projector;
import unity.rendering.WorldLabels;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.world.waypoints.Portals;
import unity.world.waypoints.Waypoint;
import unity.world.waypoints.WaypointManager;

@ModuleInfo(id = "waypoint-rendering", name = "Waypoint Rendering", category = Category.RENDER, icon = "map-pin", description = "Shows your waypoints in the world, with a beam and a label.", enabled = true)
public final class WaypointRendering extends Module {
    private final BoolSetting beams = add(new BoolSetting("Beams", "A column of light at each waypoint.", true));
    private final BoolSetting distance = add(new BoolSetting("Distance label", "How far away it is.", true));
    private final NumberSetting scale = add(new NumberSetting("Scale", "Size of the labels.", 1, 0.5, 2.5, 0.1, "x"));
    private final NumberSetting range = add(new NumberSetting("Range", "Hides waypoints further away than this. At the top value there's no limit.", 20000, 100, 20000, 100, " m"));
    private final BoolSetting convert = add(new BoolSetting("Convert dimensions", "In the Nether, shows where Overworld waypoints would be, and the other way round.", true));
    private final BoolSetting edges = add(new BoolSetting("Keep on screen", "Waypoints outside your view stay at the edge as an arrow.", false));
    private final float[] point = new float[3];

    public WaypointRendering() {
        on(Events.WorldRender.class, e -> {
            if (!beams.get()) return;
            e.canvas().throughWalls(true);
            for (Waypoint w : UnityClient.get().waypoints.all()) {
                if (!shown(w)) continue;
                double x = x(w) + 0.5, z = z(w) + 0.5, y = y(w), far = Math.hypot(x - mc.player.getX(), z - mc.player.getZ());
                // Far off waypoints are drawn on the way there, inside what the view can show.
                double k = Math.min(1, 200 / Math.max(1, far));
                x = mc.player.getX() + (x - mc.player.getX()) * k;
                z = mc.player.getZ() + (z - mc.player.getZ()) * k;
                float near = (float) Math.min(1, far / 6);
                e.canvas().beam(x, y - 2, z, 160, 3, w.color, near);
                if (far < 64) e.canvas().groundRing(x, y + 0.05, z, 0.7, 2, w.color);
            }
        });
        on(Events.HudRender.class, e -> {
            for (Waypoint w : UnityClient.get().waypoints.all()) if (shown(w)) label(e, w);
        });
    }

    private void label(Events.HudRender e, Waypoint w) {
        boolean front = Projector.project(x(w) + 0.5, y(w) + 1.6, z(w) + 0.5, e.canvas().scale(), point);
        if (!front || point[0] < 0 || point[1] < 0 || point[0] > e.width() || point[1] > e.height()) {
            if (edges.get()) arrow(e, w);
            return;
        }
        e.canvas().circle(point[0], point[1], 3, Theme.alpha(Theme.background(), 0xC0));
        e.canvas().circle(point[0], point[1], 2, w.color);
        e.labels().add(w, x(w) + 0.5, y(w) + 1.6, z(w) + 0.5, w.name, null, w.color, WorldLabels.Mark.DIAMOND, scale.f(), 0, distance.get());
    }

    private void arrow(Events.HudRender e, Waypoint w) {
        double angle = Math.toRadians(net.minecraft.util.Mth.wrapDegrees(Math.toDegrees(Math.atan2(z(w) - mc.player.getZ(), x(w) - mc.player.getX())) - 90 - mc.player.getYRot()));
        float dx = (float) Math.sin(angle), dy = (float) -Math.cos(angle), rx = e.width() / 2 - 18, ry = e.height() / 2 - 18;
        float k = Math.min(rx / Math.max(1e-3f, Math.abs(dx)), ry / Math.max(1e-3f, Math.abs(dy)));
        float x = e.width() / 2 + dx * k, y = e.height() / 2 + dy * k;
        e.canvas().line(x, y, x - dx * 6 - dy * 5, y - dy * 6 + dx * 5, 1.5f, w.color);
        e.canvas().line(x, y, x - dx * 6 + dy * 5, y - dy * 6 - dx * 5, 1.5f, w.color);
    }

    private boolean shown(Waypoint w) {
        String here = UnityClient.get().session.dimension();
        if (!w.visible || !w.dimension.equals(here) && !(convert.get() && Portals.linked(w.dimension, here))) return false;
        return range.get() >= range.max || WaypointManager.distance(w) <= range.get();
    }

    private static int x(Waypoint w) {
        return Portals.convert(w.x, w.dimension, UnityClient.get().session.dimension());
    }

    private static int z(Waypoint w) {
        return Portals.convert(w.z, w.dimension, UnityClient.get().session.dimension());
    }

    /** Converted waypoints are drawn at your own height: heights don't carry over between dimensions. */
    private static double y(Waypoint w) {
        return w.dimension.equals(UnityClient.get().session.dimension()) ? w.y : mc.player.getY();
    }
}

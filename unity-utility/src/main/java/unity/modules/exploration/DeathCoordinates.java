package unity.modules.exploration;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import unity.core.NotificationManager;
import unity.world.waypoints.Waypoint;
import unity.world.waypoints.WaypointManager;
import java.util.List;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "death-coordinates", name = "Death Coordinates", category = Category.EXPLORATION, icon = "skull", description = "Saves a waypoint where you die, and shows how far away it is and how long your items have.", enabled = true)
public final class DeathCoordinates extends TextHud {
    private static final String CATEGORY = "Deaths";
    /** Dropped items vanish five minutes after they're dropped, while their chunk is loaded. */
    private static final long ITEMS_LAST = 5 * 60_000;
    private final NumberSetting keep = add(new NumberSetting("Keep", "Older death waypoints are deleted beyond this many.", 5, 1, 20, 1, ""));
    private final NumberSetting showFor = add(new NumberSetting("Show for", "How long the panel stays after a death.", 15, 1, 120, 1, " min"));
    private boolean dead;

    public DeathCoordinates() {
        super(0.5f, 0.161f);
        on(Events.Tick.class, e -> {
            boolean now = mc.player.isDeadOrDying();
            if (now && !dead) died();
            dead = now;
        });
    }

    private void died() {
        WaypointManager waypoints = UnityClient.get().waypoints;
        BlockPos at = mc.player.blockPosition();
        UnityClient.get().events.post(new Events.Found(Events.Found.Kind.DEATH, "You died", "", at.getX(), at.getY(), at.getZ()));
        waypoints.add("Death", CATEGORY, at, UnityClient.get().session.dimension(), 0xFFF2555A);
        List<Waypoint> deaths = waypoints.all().stream().filter(w -> w.category.equals(CATEGORY)).sorted(Comparator.comparingLong(w -> -w.created)).toList();
        deaths.stream().skip(keep.i()).toList().forEach(waypoints::remove);
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "You died at " + Format.coords(at.getX(), at.getY(), at.getZ()), "Saved as a waypoint");
    }

    private Waypoint latest() {
        Waypoint latest = null;
        for (Waypoint w : UnityClient.get().waypoints.all()) if (w.category.equals(CATEGORY) && (latest == null || w.created > latest.created)) latest = w;
        return latest;
    }

    @Override
    protected boolean hasContent() {
        Waypoint w = latest();
        return w != null && System.currentTimeMillis() - w.created < showFor.get() * 60_000;
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        Waypoint w = latest();
        if (w == null) {
            out.add(new Row("Last death", "100, 64, -200"));
            out.add(new Row("Distance", "240 m"));
            return;
        }
        long age = System.currentTimeMillis() - w.created;
        out.add(new Row("Last death", Format.coords(w.x, w.y, w.z)));
        out.add(new Row("Distance", Format.distance(WaypointManager.distance(w))));
        out.add(new Row("Items", age > ITEMS_LAST ? "may be gone" : "at least " + Format.duration(ITEMS_LAST - age), age > ITEMS_LAST ? 0xFFF2555A : 0));
    }
}

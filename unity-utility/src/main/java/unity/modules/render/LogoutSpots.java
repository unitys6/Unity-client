package unity.modules.render;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.rendering.WorldLabels;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;
import unity.utils.Format;

@ModuleInfo(id = "logout-spots", name = "Logout Spots", category = Category.RENDER, icon = "door-open", description = "Marks where players were when they left the server while you could see them.")
public final class LogoutSpots extends Module {
    /** How long after someone vanishes their name has to leave the tab list for it to be a logout and not just distance. */
    private static final int GRACE = 60;

    private record Spot(String name, AABB box, float health, String dimension, long time) {}

    private record Vanished(Spot spot, int tick) {}

    private final ColorSetting color = add(new ColorSetting("Colour", "Of the outline and label.", 0xFFF2555A));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says so when somebody logs out near you.", true));
    private final NumberSetting keep = add(new NumberSetting("Keep for", "Then the marker goes away.", 30, 1, 240, 1, " min"));
    private final Map<UUID, Spot> spots = new HashMap<>();
    private final Map<UUID, Vanished> vanished = new HashMap<>();
    private String place = "";
    private int clock;

    public LogoutSpots() {
        add(new ActionSetting("Markers", "Removes every marker.", "Clear", spots::clear));
        on(Events.EntityRemoved.class, e -> {
            if (!(e.entity() instanceof Player p) || p == mc.player || mc.getConnection() == null || !p.isAlive() || mc.getConnection().getPlayerInfo(p.getUUID()) == null) return;
            vanished.put(p.getUUID(), new Vanished(new Spot(p.getGameProfile().name(), p.getBoundingBox(), p.getHealth() + p.getAbsorptionAmount(), UnityClient.get().session.dimension(), System.currentTimeMillis()), clock));
        });
        on(Events.Tick.class, e -> {
            clock++;
            if (!place.equals(UnityClient.get().session.place())) {
                place = UnityClient.get().session.place();
                spots.clear();
                vanished.clear();
            }
            if (mc.getConnection() == null) return;
            for (Iterator<Map.Entry<UUID, Vanished>> it = vanished.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                if (mc.getConnection().getPlayerInfo(entry.getKey()) == null) {
                    Spot spot = entry.getValue().spot;
                    spots.put(entry.getKey(), spot);
                    if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.INFO, spot.name + " logged out", "At " + Format.coords(spot.box.getCenter().x, spot.box.minY, spot.box.getCenter().z), color.argb(), 0);
                    it.remove();
                } else if (clock - entry.getValue().tick > GRACE) {
                    it.remove();
                }
            }
            if (clock % 20 == 0) {
                long cutoff = System.currentTimeMillis() - keep.i() * 60_000L;
                // Back online: their marker has done its job.
                spots.entrySet().removeIf(s -> s.getValue().time < cutoff || mc.getConnection().getPlayerInfo(s.getKey()) != null);
            }
        });
        on(Events.WorldRender.class, e -> {
            e.canvas().throughWalls(true);
            for (Spot spot : spots.values()) {
                if (!here(spot)) continue;
                e.canvas().fill(spot.box, Theme.fade(color.argb(), 0.22f), Theme.fade(color.argb(), 0.05f));
                e.canvas().edges(spot.box, 1.5f, color.argb());
            }
        });
        on(Events.HudRender.class, e -> {
            for (Spot spot : spots.values()) {
                if (here(spot)) e.labels().add(spot, spot.box.getCenter().x, spot.box.maxY + 0.4, spot.box.getCenter().z, spot.name, "logged out " + Format.ago(spot.time) + " \u00b7 " + Math.round(spot.health) + " hp", color.argb(), WorldLabels.Mark.DOT, 1, 1);
            }
        });
    }

    private static boolean here(Spot spot) {
        return spot.dimension.equals(UnityClient.get().session.dimension());
    }

    @Override
    public String status() {
        return spots.isEmpty() ? null : String.valueOf(spots.size());
    }

    @Override
    protected void onDisable() {
        vanished.clear();
    }
}

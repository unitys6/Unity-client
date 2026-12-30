package unity.modules.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.modules.render.LinesOff;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.utils.Format;

/** Finds pearls that stay where they are, as in a stasis chamber, and remembers where they were. Yours are left out. */
@ModuleInfo(id = "pearl-finder", name = "Pearl Finder", category = Category.WORLD, icon = "orbit", since = "1.6", enabled = true, description = "A column of light where somebody's ender pearl waits in a stasis chamber. Servers only show pearls when you're fairly close, and one that isn't sent can't be found.")
public final class PearlFinder extends Module {
    /** How long a pearl has to stay in its column, and how far it may drift from it. */
    private static final int WAITS = 60;
    private static final double DRIFT = 0.4, HIGH = 180;
    /** This near a pearl would be sent if it were still there. */
    private static final double SHOWN = 40;

    private final ColorSetting color = add(new ColorSetting("Colour", "Of the column.", 0xFF36D6B5));
    private final NumberSetting width = add(new NumberSetting("Beam width", "Across, in blocks.", 0.6, 0.1, 3, 0.1, " m"));
    private final NumberSetting solid = add(new NumberSetting("Solidity", "How much of what's behind it the beam hides.", 30, 5, 100, 5, "%"));
    private final BoolSetting labels = add(new BoolSetting("Label", "Says \"Pearl detected\" and where.", true));
    private final BoolSetting notify = add(new BoolSetting("Notify", "A message and a sound for each new one.", true));

    private static final class Watched {
        double x, z;
        int since;

        Watched(double x, double z, int since) {
            this.x = x;
            this.z = z;
            this.since = since;
        }
    }

    /** @param owner who threw it, or null when the server didn't say */
    public record Pearl(UUID id, double x, double y, double z, String owner) {}

    private final Map<UUID, Watched> watched = new HashMap<>();
    private final Map<UUID, Pearl> found = new HashMap<>();
    private final Map<UUID, Integer> missing = new HashMap<>();
    private final Set<UUID> mine = new HashSet<>(), told = new HashSet<>();
    private int clock;

    public PearlFinder() {
        on(Events.WorldChange.class, e -> {
            // Another dimension has its own. Which ones are yours stays true.
            watched.clear();
            found.clear();
            missing.clear();
        });
        on(Events.Tick.class, e -> look());
        on(Events.WorldRender.class, e -> {
            e.canvas().throughWalls(true);
            float beat = 0.9f + 0.1f * (float) Math.sin(System.currentTimeMillis() % 2600 / 2600.0 * Math.PI * 2);
            for (Pearl p : found.values()) glass(e.canvas(), p, beat);
        });
        on(Events.HudRender.class, e -> {
            if (labels.get()) for (Pearl p : found.values()) e.labels().add(p.id, p.x, p.y + 1, p.z, "Pearl detected", (p.owner == null ? "" : p.owner + ", ") + coords(p), color.argb(), WorldLabels.Mark.DIAMOND, 1, 1);
        });
    }

    /** Like the light of a beacon seen through glass: three columns inside each other, all of them let you see through. */
    private void glass(WorldCanvas c, Pearl p, float beat) {
        if (LinesOff.away().contains(LinesOff.BEAMS)) return;
        double r = width.get() / 2;
        float much = solid.f() / 100 * beat;
        int own = color.argb();
        for (int i = 0; i < 3; i++) {
            double w = r * (1 - i * 0.32);
            int from = Theme.fade(i == 2 ? Theme.mix(own, 0xFFFFFFFF, 0.45f) : own, much * (0.45f + i * 0.4f));
            // The upper part fades out into the sky.
            c.column(p.x, p.z, p.y, p.y + HIGH * 0.4, w, from, from);
            c.column(p.x, p.z, p.y + HIGH * 0.4, p.y + HIGH, w, from, Theme.fade(own, 0));
        }
        c.groundRing(p.x, p.y, p.z, r * 1.6, 2, Theme.fade(own, 0.8f));
    }

    private void look() {
        clock++;
        Set<UUID> here = new HashSet<>();
        boolean threw = mc.player.getCooldowns().isOnCooldown(new ItemStack(Items.ENDER_PEARL));
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl pearl)) continue;
            UUID id = pearl.getUUID();
            here.add(id);
            Entity owner = pearl.getOwner();
            Watched w = watched.get(id);
            // Not every server says whose it is. One that turns up beside you as you throw is yours.
            if (owner == mc.player || w == null && owner == null && threw && pearl.distanceTo(mc.player) < 8) mine.add(id);
            if (mine.contains(id)) {
                found.remove(id);
                continue;
            }
            if (w == null || Math.hypot(pearl.getX() - w.x, pearl.getZ() - w.z) > DRIFT) {
                watched.put(id, new Watched(pearl.getX(), pearl.getZ(), clock));
                found.remove(id);
                continue;
            }
            if (clock - w.since < WAITS) continue;
            Pearl last = found.get(id);
            String name = owner instanceof Player p ? p.getGameProfile().name() : last == null ? null : last.owner;
            Pearl now = new Pearl(id, w.x, last == null ? pearl.getY() : last.y, w.z, name);
            found.put(id, now);
            if (!told.add(id)) continue;
            UnityClient.get().events.post(new Events.Found(Events.Found.Kind.PEARL, "Pearl detected", name == null ? "Waiting in place" : "Thrown by " + name, (int) Math.floor(now.x), (int) Math.floor(now.y), (int) Math.floor(now.z)));
            if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Pearl detected", "At " + coords(now) + (name == null ? "" : ", thrown by " + name), color.argb(), 0);
        }
        watched.keySet().retainAll(here);
        gone(here);
    }

    /** Far away the server stops showing them. One that's missing while you're beside it has been used. */
    private void gone(Set<UUID> here) {
        for (Iterator<Pearl> it = found.values().iterator(); it.hasNext(); ) {
            Pearl p = it.next();
            if (here.contains(p.id) || mc.player.distanceToSqr(p.x, p.y, p.z) > SHOWN * SHOWN) missing.remove(p.id);
            else if (missing.merge(p.id, 1, Integer::sum) > 40) {
                missing.remove(p.id);
                it.remove();
            }
        }
    }

    private static String coords(Pearl p) {
        return Format.coords(p.x, p.y, p.z);
    }

    /** What's marked now. */
    public List<Pearl> found() {
        return new ArrayList<>(found.values());
    }

    @Override
    protected void onDisable() {
        watched.clear();
        found.clear();
        missing.clear();
    }

    @Override
    public String status() {
        return found.isEmpty() ? null : String.valueOf(found.size());
    }
}

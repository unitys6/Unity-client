package unity.players;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.waypoints.TrackedWaypoint;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.mixin.LocatorChunkAccessor;
import unity.mixin.LocatorSpotAccessor;
import unity.mixin.LocatorWayAccessor;

/**
 * Reads the game's own locator bar. Unless a server switches it off, it tells every client where the other players of
 * the dimension are: the block for those in loaded chunks, the chunk up to 332 blocks away, and only the direction for
 * those further off. Whoever sneaks or wears a pumpkin or a head isn't on it.
 */
public final class LocatorBar {
    public enum Kind { SPOT, CHUNK, WAY }

    /**
     * @param x   NaN while only the direction is known
     * @param y   NaN unless the block is known
     * @param off how many blocks away from there they may be
     * @param yaw towards them in radians, as Minecraft counts, for {@link Kind#WAY}
     */
    public record Located(UUID id, String name, Kind kind, double x, double y, double z, double off, double yaw) {
        public boolean known() {
            return !Double.isNaN(x);
        }

        /** Over the ground, or endless while only the direction is known. */
        public double away(Entity from) {
            return known() ? Math.hypot(x - from.getX(), z - from.getZ()) : Double.POSITIVE_INFINITY;
        }
    }

    private static final int EVERY = 4;
    /** So long they must be out of view. Whoever logs off is gone from the world a moment before they're off the bar. */
    private static final long HIDDEN = 1000;
    private final Map<UUID, Long> inView = new HashMap<>();
    private final Map<UUID, Bearings> bearings = new HashMap<>();
    private List<Located> found = List.of();
    private int clock;

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> {
            bearings.clear();
            inView.clear();
            found = List.of();
        });
        events.on(Events.Tick.class, e -> {
            if (clock++ % EVERY == 0) read();
        });
    }

    private void read() {
        var mc = UnityClient.mc();
        if (mc.player == null || mc.getConnection() == null || !mc.getConnection().getWaypointManager().hasWaypoints()) {
            if (!bearings.isEmpty()) bearings.clear();
            found = List.of();
            return;
        }
        List<Located> out = new ArrayList<>();
        Set<UUID> far = new HashSet<>();
        long now = System.currentTimeMillis();
        mc.getConnection().getWaypointManager().forEachWaypoint(mc.player, w -> {
            UUID id = w.id().left().orElse(null);
            // Datapacks can put a cow on it, too.
            if (id == null || id.equals(mc.player.getUUID()) || mc.level.getEntity(id) instanceof Entity e && !(e instanceof Player)) return;
            PlayerInfo info = mc.getConnection().getPlayerInfo(id);
            Located l = locate(w, id, info == null ? "Somebody" : info.getProfile().name(), now);
            if (l == null) return;
            if (l.kind == Kind.WAY) far.add(id);
            out.add(l);
        });
        bearings.keySet().retainAll(far);
        for (Located l : out) if (mc.level.getEntity(l.id) instanceof Player) inView.put(l.id, now);
        inView.values().removeIf(t -> now - t > HIDDEN);
        found = out;
    }

    private Located locate(TrackedWaypoint w, UUID id, String name, long now) {
        if (w instanceof LocatorSpotAccessor spot) {
            Vec3i at = spot.unity$vector();
            return new Located(id, name, Kind.SPOT, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1, 0);
        }
        if (w instanceof LocatorChunkAccessor chunk) {
            ChunkPos at = chunk.unity$chunkPos();
            return new Located(id, name, Kind.CHUNK, at.getMiddleBlockX(), Double.NaN, at.getMiddleBlockZ(), 12, 0);
        }
        if (!(w instanceof LocatorWayAccessor way)) return null;
        var me = UnityClient.mc().player;
        Bearings seen = bearings.computeIfAbsent(id, k -> new Bearings());
        seen.add(me.getX(), me.getZ(), way.unity$angle(), now);
        Bearings.Spot spot = seen.spot(now);
        // It would have come as a chunk if they were nearer.
        if (spot != null && Math.hypot(spot.x() - me.getX(), spot.z() - me.getZ()) < 280) spot = null;
        return new Located(id, name, Kind.WAY, spot == null ? Double.NaN : spot.x(), Double.NaN, spot == null ? Double.NaN : spot.z(), spot == null ? 0 : spot.off(), way.unity$angle());
    }

    /** Everybody on it but you, whether or not they're in view as well. */
    public List<Located> all() {
        return found;
    }

    /** Those the server doesn't show you as a player. */
    public List<Located> unseen() {
        var level = UnityClient.mc().level;
        if (level == null || found.isEmpty()) return List.of();
        return found.stream().filter(l -> !(level.getEntity(l.id) instanceof Player) && !inView.containsKey(l.id)).toList();
    }

    public Located of(UUID id) {
        for (Located l : found) if (l.id.equals(id)) return l;
        return null;
    }
}

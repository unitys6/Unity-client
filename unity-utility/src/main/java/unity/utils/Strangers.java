package unity.utils;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;

/** Other players the server shows, without the ones to be ignored and without server NPCs. */
public final class Strangers {
    /** How far somebody who isn't in the tab list must have walked to be taken for a player. */
    private static final double WALKED = 1.5;
    /** Those who aren't in the tab list: where they stood at first, or null once they've walked. Forgotten with the entity. */
    private static final Map<AbstractClientPlayer, Vec3> UNLISTED = new WeakHashMap<>();

    private Strangers() {}

    public static List<AbstractClientPlayer> within(double range, boolean friends, String ignored) {
        var mc = UnityClient.mc();
        if (mc.level == null || mc.player == null || mc.getConnection() == null) return List.of();
        return mc.level.players().stream().filter(p -> p != mc.player && !p.isSpectator() && person(p) && p.distanceTo(mc.player) <= range
            && !(friends && UnityClient.get().players.friend(p.getUUID()))
            && !ignored(p.getGameProfile().name(), ignored)).toList();
    }

    /** Whether a name is in a list like "Steve, Alex". */
    public static boolean ignored(String name, String list) {
        return !list.isBlank() && Arrays.stream(list.split("[,\\s]+")).anyMatch(name::equalsIgnoreCase);
    }

    /**
     * Whether it's a player and not one of the figures servers put up in shops, which are sent as players too. Whoever is in
     * the tab list is one. Some servers take players off that list, so those count as well as soon as they walk: figures
     * have made-up names or ids, or stay where they are. Call it often, on the client thread.
     */
    public static boolean person(AbstractClientPlayer p) {
        var connection = UnityClient.mc().getConnection();
        if (connection == null) return false;
        PlayerInfo info = connection.getPlayerInfo(p.getUUID());
        if (info != null && connection.getListedOnlinePlayers().contains(info)) return true;
        int version = p.getUUID().version();
        if (version != 3 && version != 4 || !p.getGameProfile().name().matches("[A-Za-z0-9_]{3,16}")) return false;
        if (!UNLISTED.containsKey(p)) UNLISTED.put(p, p.position());
        Vec3 from = UNLISTED.get(p);
        if (from == null) return true;
        if (p.position().distanceToSqr(from) < WALKED * WALKED) return false;
        UNLISTED.put(p, null);
        return true;
    }
}

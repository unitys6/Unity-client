package unity.modules.exploration;

import java.util.*;
import java.util.ArrayList;
import net.minecraft.client.player.AbstractClientPlayer;
import unity.UnityClient;
import unity.core.*;
import unity.events.Events;
import unity.modules.*;
import unity.modules.Module;
import unity.players.LocatorBar;
import unity.setting.*;
import unity.utils.Leave;
import unity.utils.Strangers;

@ModuleInfo(id = "player-detection", name = "Player Detection", category = Category.EXPLORATION, icon = "users", since = "1.6", enabled = true, description = "Says when another player comes near, and can leave the server for you. Knows only players the server shows you.")
public final class PlayerDetection extends Module {
    private static final String TOAST = "Notification", CHAT = "Chat";
    private final NumberSetting range = add(new NumberSetting("Range", "How near they have to be. Servers often show players only up to a shorter distance.", 256, 8, 512, 8, " m"));
    private final MultiSetting tell = add(new MultiSetting("Tell me by", "Chat messages are for you only.", List.of(TOAST, CHAT), Set.of(TOAST)));
    private final BoolSetting depth = add(new BoolSetting("Height difference", "Show how far above or below you they are, only when their height is known.", false));
    private final BoolSetting friends = add(new BoolSetting("Ignore friends", "Those marked as a friend on the Players page.", true));
    private final TextSetting ignored = add(new TextSetting("Ignore names", "Separated by commas.", "", 400));
    private final BoolSetting leave = add(new BoolSetting("Leave the server", "Disconnects as soon as somebody is in range.", false));
    private final BoolSetting locator = add(new BoolSetting("Locator bar", "Also players the server doesn't show you, as long as the game's own locator bar gives their place away.", true));
    private Set<UUID> near = Set.of();

    /** @param y NaN when only the chunk is known */
    private record Somebody(UUID id, String name, double x, double y, double z, double away, boolean shown) {}

    public PlayerDetection() {
        on(Events.WorldChange.class, e -> near = Set.of());
        on(Events.Tick.class, e -> {
            Set<UUID> now = new HashSet<>();
            Somebody first = null;
            for (Somebody p : around()) {
                now.add(p.id);
                if (near.contains(p.id)) continue;
                if (first == null) first = p;
                tell(p);
            }
            near = now;
            if (first != null && leave.get()) Leave.server("Unity Client left: " + first.name + " came near");
        });
    }

    private List<Somebody> around() {
        List<Somebody> out = new ArrayList<>();
        for (AbstractClientPlayer p : Strangers.within(range.get(), friends.get(), ignored.get())) out.add(new Somebody(p.getUUID(), p.getGameProfile().name(), p.getX(), p.getY(), p.getZ(), p.distanceTo(mc.player), true));
        if (locator.get()) for (LocatorBar.Located l : UnityClient.get().locator.unseen()) {
            if (l.away(mc.player) > range.get() || friends.get() && UnityClient.get().players.friend(l.id()) || Strangers.ignored(l.name(), ignored.get())) continue;
            out.add(new Somebody(l.id(), l.name(), l.x(), l.y(), l.z(), l.away(mc.player), false));
        }
        return out;
    }

    private void tell(Somebody p) {
        boolean flat = Double.isNaN(p.y);
        int x = (int) Math.floor(p.x), y = (int) Math.floor(flat ? mc.player.getY() : p.y), z = (int) Math.floor(p.z);
        String coords = flat ? x + " " + z : x + " " + y + " " + z, how = p.shown ? "" : flat ? ", somewhere in the chunk at " : ", not shown, at ";
        long metres = Math.round(p.away);
        String height = "";
        if (!flat && depth.get()) {
            long delta = Math.round(p.y - mc.player.getY());
            height = delta == 0 ? ", same height" : ", " + Math.abs(delta) + (delta < 0 ? " m below" : " m above");
        }
        UnityClient.get().events.post(new Events.Found(Events.Found.Kind.PLAYER, p.name + " is near", metres + " m away from you", x, y, z));
        if (tell.has(TOAST)) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, p.name + " is near", metres + " m away" + height + (how.isEmpty() ? ", at " : how) + coords);
        if (tell.has(CHAT)) CommandManager.say(p.name + " is " + metres + " m away" + height + (how.isEmpty() ? ", at " : how), coords, "");
    }

    /** Whether it says so itself when somebody comes this near. */
    public boolean covers(double away) {
        return isEnabled() && locator.get() && away <= range.get();
    }

    @Override
    protected void onDisable() {
        near = Set.of();
    }

    @Override
    public String status() {
        return near.isEmpty() ? null : near.size() + " near";
    }
}

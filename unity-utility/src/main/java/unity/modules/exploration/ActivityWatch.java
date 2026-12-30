package unity.modules.exploration;

import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.ActivityWindow;
import unity.setting.BoolSetting;
import unity.world.sound.SoundTrace.Heard;

/** Keep uncertain sound and tab observations out of Player Detection and auto-leave. */
@ModuleInfo(id = "activity-watch", name = "Activity Watch", category = Category.EXPLORATION, icon = "users", since = "2.6",
    description = "Flags changes between nearby players and Tab. With Sound Debug, pairs footsteps with nearby interactions.")
public final class ActivityWatch extends Module {
    private final BoolSetting tab = add(new BoolSetting("Tab changes", "A player stays in view after leaving Tab. Server settings can cause this.", true));
    private final BoolSetting ranks = add(new BoolSetting("Rank hints", "Look for a staff rank in a visible Tab label. A label alone proves no permissions.", false));
    private final BoolSetting sounds = add(new BoolSetting("Paired sounds", "Needs Sound Debug. Unassigned steps near building or interaction sounds in five seconds.", true));
    private static final Pattern ROLE = Pattern.compile("(?i)\\b(admin|moderator|mod|staff|helper)\\b");
    private final ActivityWindow window = new ActivityWindow();
    private final Set<UUID> seen = new HashSet<>(), ranked = new HashSet<>();
    private final Map<UUID, Integer> absent = new HashMap<>();
    private int clock;
    private BlockPos last;
    private long until;

    public ActivityWatch() {
        on(Events.WorldChange.class, e -> clear());
        on(Events.Tick.class, e -> {
            if (++clock % 10 == 0) checkTab();
            if (last != null && System.currentTimeMillis() >= until) last = null;
        });
        on(Heard.class, h -> {
            if (!sounds.get() || !window.matches(h)) return;
            BlockPos pos = BlockPos.containing(h.x(), h.y(), h.z());
            if (!mc.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return;
            if (last == null || last.distSqr(pos) > 144) note("Possible activity", "Steps and interaction near " + pos.toShortString());
            last = pos;
            until = h.time() + 8000;
        });
        on(Events.HudRender.class, e -> {
            if (last != null && sounds.get() && mc.level != null && mc.level.getChunkSource().hasChunk(last.getX() >> 4, last.getZ() >> 4))
                e.labels().add("activity-watch", last.getX()+0.5, last.getY()+1, last.getZ()+0.5,
                    "Possible activity", "Steps + interaction", 0xFFFFBD62, unity.rendering.WorldLabels.Mark.DIAMOND, 0.9f, 1);
        });
    }

    private void checkTab() {
        var connection = mc.getConnection();
        if (connection == null || mc.level == null || mc.player == null) return;
        Set<UUID> listed = new HashSet<>();
        for (var info : connection.getListedOnlinePlayers()) {
            var profile = info.getProfile();
            if (profile.id().equals(mc.player.getUUID())) continue;
            listed.add(profile.id());
            var label = info.getTabListDisplayName();
            if (ranks.get() && label != null && !ranked.contains(profile.id())
                    && ROLE.matcher(label.getString().replace(profile.name(), "")).find()) {
                if (ranked.add(profile.id())) note("Possible staff rank", profile.name() + " · Tab label");
            }
        }
        ranked.retainAll(listed);
        Set<UUID> nearby = new HashSet<>();
        for (var p : mc.level.players()) {
            UUID id = p.getUUID();
            if (p == mc.player || !tab.get()) continue;
            nearby.add(id);
            if (listed.contains(id)) {
                seen.add(id);
                absent.remove(id);
            } else if (seen.contains(id) && absent.merge(id, 1, Integer::sum) == 4) {
                note("Left Tab, still in view", p.getGameProfile().name() + " · reason unknown");
            }
        }
        seen.retainAll(nearby);
        absent.keySet().retainAll(nearby);
    }

    private static void note(String title, String detail) {
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, title, detail);
    }

    private void clear() {
        window.clear();
        seen.clear();
        ranked.clear();
        absent.clear();
        last = null;
    }

    @Override protected void onDisable() { clear(); }
    @Override public String status() { return last == null ? null : "possible activity"; }
}

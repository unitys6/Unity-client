package unity.modules.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.multiplayer.PlayerInfo;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.MultiSetting;

@ModuleInfo(id = "world-alerts", name = "World Alerts", category = Category.WORLD, icon = "cloud-rain", description = "A message when it starts to rain or thunder, when night falls, and when friends come and go.")
public final class WorldAlerts extends Module {
    private static final String RAIN = "Rain", THUNDER = "Thunder", CLEAR = "Clear skies", NIGHT = "Nightfall", DAY = "Sunrise", FRIENDS = "Friends coming and going", EVERYONE = "Everyone coming and going";
    private final MultiSetting about = add(new MultiSetting("Tell me about", "What gets a message.", List.of(RAIN, THUNDER, CLEAR, NIGHT, DAY, FRIENDS, EVERYONE), Set.of(RAIN, THUNDER, CLEAR, NIGHT, FRIENDS)));
    private final Map<UUID, String> online = new HashMap<>();
    /** What was true at the last look; nothing is announced on the first. */
    private Boolean rain, thunder, night;
    private int clock;

    public WorldAlerts() {
        on(Events.WorldChange.class, e -> forget());
        on(Events.Tick.class, e -> {
            if (++clock % 10 != 0) return;
            weather();
            if (clock % 40 == 0) players();
        });
    }

    private void forget() {
        rain = thunder = night = null;
        online.clear();
    }

    private static void say(String title, String text) {
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, title, text);
    }

    private void weather() {
        boolean raining = mc.level.isRaining(), thundering = mc.level.isThundering();
        if (thunder != null && thundering && !thunder && about.has(THUNDER)) say("Weather", "A thunderstorm is starting");
        else if (rain != null && raining && !rain && about.has(RAIN)) say("Weather", "It started raining");
        else if (rain != null && !raining && rain && about.has(CLEAR)) say("Weather", "The sky is clearing up");
        rain = raining;
        thunder = thundering;
        if (!mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasFixedTime()) return;
        long time = Math.floorMod(mc.level.getDayTime(), 24000L);
        // Monsters can spawn in the open between these.
        boolean dark = time >= 13188 && time <= 22812;
        if (night != null && dark && !night && about.has(NIGHT)) say("Nightfall", "Monsters can appear outside now");
        if (night != null && !dark && night && about.has(DAY)) say("Sunrise", "Day " + (mc.level.getDayTime() / 24000 + 1) + " begins");
        night = dark;
    }

    private void players() {
        if (mc.getConnection() == null || !about.has(FRIENDS) && !about.has(EVERYONE)) return;
        Map<UUID, String> now = new HashMap<>();
        for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) now.put(info.getProfile().id(), info.getProfile().name());
        if (!online.isEmpty()) {
            now.forEach((id, name) -> {
                if (!online.containsKey(id)) came(id, name, " joined the server");
            });
            online.forEach((id, name) -> {
                if (!now.containsKey(id)) came(id, name, " left the server");
            });
        }
        online.clear();
        online.putAll(now);
    }

    private void came(UUID id, String name, String what) {
        boolean friend = UnityClient.get().players.friend(id);
        if (friend ? about.has(FRIENDS) || about.has(EVERYONE) : about.has(EVERYONE)) say(friend ? "Friend" : "Player", name + what);
    }

    @Override
    protected void onEnable() {
        forget();
    }
}

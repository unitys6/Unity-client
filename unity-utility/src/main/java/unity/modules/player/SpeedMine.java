package unity.modules.player;

import java.util.UUID;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.NumberSetting;

/** Shorten the pause after a break. Only a local world's owner gets a mining attribute. */
@ModuleInfo(id = "speed-mine", name = "Speed Mine", category = Category.PLAYER, icon = "pickaxe", since = "2.6",
    description = "Shortens the pause between blocks. In your own singleplayer world it can also speed up mining.")
public final class SpeedMine extends Module {
    private final NumberSetting pause = add(new NumberSetting("Break pause", "Ticks between blocks while mining. Five is normal.", 0, 0, 5, 1, " ticks"));
    private final NumberSetting boost = add(new NumberSetting("Solo boost", "Extra mining speed in singleplayer. Stops when you open to LAN.", 50, 0, 200, 5, "%"));
    private static final Identifier BONUS = UnityClient.id("solo_mining");
    private IntegratedServer server;
    private UUID owner;
    private int applied;

    public SpeedMine() {
        on(Events.Tick.class, e -> sync());
        on(Events.WorldChange.class, e -> reset());
        on(Events.NewBody.class, e -> reset());
    }

    public int pauseTicks() {
        return pause.i();
    }

    private void sync() {
        IntegratedServer local = mc.getSingleplayerServer();
        if (local == null || local.isPublished() || mc.player == null || mc.player.isCreative()
                || mc.player.isSpectator() || boost.i() == 0) {
            reset();
            return;
        }
        UUID id = mc.player.getUUID();
        if (server != local || !id.equals(owner)) reset();
        if (applied == boost.i()) return;
        server = local;
        owner = id;
        applied = boost.i();
        update(local, id, applied);
    }

    private static void update(IntegratedServer local, UUID id, int percent) {
        local.execute(() -> {
            var player = local.getPlayerList().getPlayer(id);
            if (player == null) return;
            var speed = player.getAttribute(Attributes.BLOCK_BREAK_SPEED);
            if (speed == null) return;
            speed.removeModifier(BONUS);
            if (percent > 0 && !local.isPublished())
                speed.addTransientModifier(new AttributeModifier(BONUS, percent / 100.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        });
    }

    private void reset() {
        if (server != null && !server.isStopped()) update(server, owner, 0);
        server = null;
        owner = null;
        applied = 0;
    }

    @Override
    protected void onDisable() {
        reset();
    }
}

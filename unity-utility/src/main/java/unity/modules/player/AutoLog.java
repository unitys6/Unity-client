package unity.modules.player;

import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.item.Items;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.utils.Leave;

@ModuleInfo(id = "auto-log", name = "Auto Log", category = Category.PLAYER, icon = "door-open", since = "1.9", description = "Leaves the server before you die. Some servers kill whoever leaves in the middle of a fight, so look up the rules of yours first.")
public final class AutoLog extends Module {
    private final NumberSetting health = add(new NumberSetting("Health", "Leaves with this many hearts left or fewer, golden ones counted. 0 to not look at health.", 4, 0, 10, 0.5, " hearts"));
    private final BoolSetting totem = add(Setting.when(() -> health.get() > 0, new BoolSetting("Trust a totem", "Doesn't leave over low health while you hold a totem of undying.", true)));
    private final BoolSetting totems = add(new BoolSetting("Running out of totems", "Leaves once so many have been used that only a few are left.", false));
    private final NumberSetting left = add(Setting.when(totems::get, new NumberSetting("Totems left", "Leaves when a totem is used and this many remain.", 1, 0, 10, 1, "")));
    private final BoolSetting fall = add(new BoolSetting("Falling out of the world", "Leaves when you fall below the lowest block. Totems don't help there.", true));
    private final BoolSetting once = add(new BoolSetting("Then switch off", "So that you can come back without being thrown out again right away.", true));
    /** Ticks in which the inventory may still catch up with a totem that was used. */
    private int used;
    private boolean gone;

    public AutoLog() {
        on(Events.WorldChange.class, e -> {
            used = 0;
            gone = false;
        });
        on(Events.PacketIn.class, e -> {
            if (e.packet() instanceof ClientboundEntityEventPacket p && p.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) mc.execute(() -> {
                if (mc.level != null && p.getEntity(mc.level) == mc.player) used = 10;
            });
        });
        on(Events.Tick.class, e -> look());
    }

    private void look() {
        if (used > 0) used--;
        // Dead already, or nothing that can happen to you.
        if (gone || mc.hasSingleplayerServer() || !mc.player.isAlive() || mc.player.isSpectator() || mc.player.getAbilities().invulnerable) return;
        float hearts = (mc.player.getHealth() + mc.player.getAbsorptionAmount()) / 2;
        boolean holding = mc.player.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        if (fall.get() && mc.player.getY() < mc.level.getMinY() - 6 && mc.player.getDeltaMovement().y < 0) go("you fell out of the world");
        // Health of nothing at all is what's there before the server has said what it is.
        else if (health.get() > 0 && hearts > 0 && hearts <= health.get() && !(totem.get() && holding)) go("only " + tidy(hearts) + (hearts == 1 ? " heart" : " hearts") + " left");
        else if (totems.get() && used > 0 && TotemCounter.count() <= left.i()) go(switch (TotemCounter.count()) {
            case 0 -> "that was your last totem";
            case 1 -> "only one totem left";
            default -> "only " + TotemCounter.count() + " totems left";
        });
    }

    private static String tidy(float hearts) {
        // Rounded up: a sliver of health is still some.
        double half = Math.ceil(hearts * 2) / 2;
        return half == Math.rint(half) ? String.valueOf((int) half) : String.valueOf(half);
    }

    private void go(String why) {
        gone = true;
        Leave.server("Unity Client left: " + why);
        if (once.get()) setEnabled(false);
    }

    /** It isn't told about the world changing while it's off, which it is after leaving. */
    @Override
    protected void onEnable() {
        used = 0;
        gone = false;
    }
}

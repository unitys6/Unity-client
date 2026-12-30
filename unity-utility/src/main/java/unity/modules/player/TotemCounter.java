package unity.modules.player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.core.NotificationManager;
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

@ModuleInfo(id = "totem-counter", name = "Totem Counter", category = Category.PLAYER, icon = "heart-pulse", description = "Totems you're carrying, and how many you and others have used.")
public final class TotemCounter extends HudModule {
    private final NumberSetting low = add(new NumberSetting("Low at", "Turns red and warns when you have this few left.", 2, 0, 10, 1, ""));
    private final BoolSetting others = add(new BoolSetting("Announce pops", "Says when a player near you uses one, and how many so far.", true));
    private final Map<UUID, Integer> pops = new HashMap<>();
    private int lastCount = -1;

    public TotemCounter() {
        super(0.5f, 0.8602f);
        on(Events.PacketIn.class, e -> {
            if (e.packet() instanceof ClientboundEntityEventPacket p && p.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) mc.execute(() -> popped(p));
        });
        on(Events.WorldChange.class, e -> pops.clear());
        on(Events.EntityRemoved.class, e -> {
            if (e.entity() instanceof Player p && !p.isAlive()) pops.remove(p.getUUID());
        });
        on(Events.Tick.class, e -> {
            int count = count();
            if (lastCount > low.i() && count <= low.i()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Totems low", count == 0 ? "That was your last one" : count + " left");
            lastCount = count;
        });
    }

    private void popped(ClientboundEntityEventPacket packet) {
        if (mc.level == null || !(packet.getEntity(mc.level) instanceof Player player)) return;
        int n = pops.merge(player.getUUID(), 1, Integer::sum);
        if (others.get() && player != mc.player) UnityClient.get().notifications.post(NotificationManager.Type.INFO, player.getGameProfile().name() + " used a totem", n == 1 ? "Their first since you saw them" : n + " since you saw them");
    }

    public static int count() {
        int n = 0;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) n += stack.getCount();
        }
        return n;
    }

    public int pops(Player player) {
        return pops.getOrDefault(player.getUUID(), 0);
    }

    @Override
    protected boolean hasContent() {
        return count() > 0 || pops(mc.player) > 0;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = 16 + pad() * 3 + c.width(face(), 10, String.valueOf(count()));
        height = 16 + pad() * 2 - 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        c.item(new ItemStack(Items.TOTEM_OF_UNDYING), pad(), pad() - 1, 16, false);
        int n = count();
        c.textMid(face(), 10, String.valueOf(n), 16 + pad() * 2, height / 2, n <= low.i() ? 0xFFF2555A : text());
    }

    @Override
    protected void onEnable() {
        lastCount = -1;
    }
}

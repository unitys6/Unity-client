package unity.modules.combat;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.utils.Behind;
import unity.utils.Clicks;

/**
 * Puts a totem in the offhand the way you would: opens the inventory, presses the offhand key over a totem, and closes it
 * again. With the inventory open Minecraft lets go of the movement keys, so you stand still for the click, and servers
 * that refuse clicks from anybody who moves take it.
 */
@ModuleInfo(id = "auto-totem", name = "Auto Totem", category = Category.COMBAT, icon = "heart-pulse", since = "1.6", enabled = true, description = "Keeps a totem of undying in your offhand: opens your inventory, takes one out and closes it again.")
public final class AutoTotem extends Module {
    /** Hearts can go up and down around the limit; only this far above it the other item comes back. */
    private static final int CLEAR = 4;
    /** By then the server has answered. */
    private static final int SETTLED = 20;

    public enum How { OPEN_INVENTORY, DIRECT }

    /** Ticks to stand still in the open inventory before the click, and to look at it afterwards. */
    private static final int LAND = 3, SEE = 3;
    /** Falling or on ice there's no standing still. Then it clicks anyway. */
    private static final int PATIENCE = 30;

    private final ModeSetting<How> how = add(new ModeSetting<>("How", "Open inventory: opens it, takes the totem out and closes it, as you would. Works on servers that refuse clicks while you move. Direct: without opening anything, faster.", How.OPEN_INVENTORY));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Wait this long before and between swaps.", 2, 0, 20, 1, " ticks"));
    private final NumberSetting health = add(new NumberSetting("Only below health", "Leaves your offhand alone while you have more, absorption included. 20 is full health. 0 always keeps a totem there.", 0, 0, 20, 1, ""));
    private final BoolSetting back = add(new BoolSetting("Put back", "Returns what was in your offhand once you're well above that health, or out of totems.", true));
    private final BoolSetting warn = add(new BoolSetting("Warn", "Says when you've used your last one.", true));
    private ItemStack before = ItemStack.EMPTY;
    private int waited, used, swaps;
    /** Ticks since a totem was put there, or -1; and whether the server took one back while you moved. */
    private int since = -1;
    private boolean refused;
    /** The inventory it opened itself, and for how long. */
    private InventoryScreen opened;
    private int open;
    private boolean clicked;

    public AutoTotem() {
        on(Events.WorldChange.class, e -> reset());
        on(Events.PacketIn.class, e -> {
            if (e.packet() instanceof ClientboundEntityEventPacket p && p.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) mc.execute(() -> {
                if (mc.level != null && p.getEntity(mc.level) == mc.player) {
                    used = 10;
                    // Gone because it worked, not because the server took it back.
                    since = -1;
                }
            });
        });
        on(Events.Tick.class, e -> {
            // The inventory follows a moment after the totem goes off.
            if (used > 0 && --used == 0 && left() == 0 && warn.get()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "No totems left", "That was your last one");
            refusal();
            if (opened != null) {
                inside();
                return;
            }
            int from = wanted();
            if (from < 0) {
                waited = 0;
                return;
            }
            boolean opens = how.get() == How.OPEN_INVENTORY && !(mc.screen instanceof InventoryScreen);
            // A chest is yours, and in the chat you type.
            if (!free() || opens && Behind.busy() || !opens && refused && !Clicks.still() || waited++ < delay.i()) return;
            waited = 0;
            if (opens) {
                open = 0;
                clicked = false;
                opened = Behind.inventory();
            } else swap(from);
        });
    }

    /** In the inventory it opened: waits until you stand, takes the totem, and closes it again. */
    private void inside() {
        open++;
        // You closed it, or something else came up. Your own clicks in it come first too.
        if (mc.screen != opened || !free()) {
            if (mc.screen != opened || open > PATIENCE * 2) opened = null;
            return;
        }
        if (!clicked) {
            boolean stands = Clicks.still() && (mc.player.onGround() ? mc.player.getDeltaMovement().horizontalDistance() < 0.01 : mc.player.isFallFlying());
            if (open < LAND + delay.i() || !stands && open < PATIENCE) return;
            int from = wanted();
            if (from >= 0) swap(from);
            clicked = true;
            open = 0;
            return;
        }
        if (open < SEE) return;
        Behind.uncover(opened);
        opened = null;
    }

    /**
     * A server may undo the swap: Grim does for anybody who moves. Trying again every other tick changes nothing then,
     * so from there on it waits until you stand still, and says so: you're not protected meanwhile.
     */
    private void refusal() {
        if (since < 0) return;
        boolean back = !mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        if (back && !refused && !Clicks.still()) {
            refused = true;
            UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "No totem while you move", "This server refuses the swap. Stand still for a moment to get one");
        }
        if (back || ++since > SETTLED) since = -1;
    }

    /** The inventory slot to swap with the offhand, or -1 when it holds what it should. */
    private int wanted() {
        if (!mc.player.isAlive()) return -1;
        boolean holding = mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        float now = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        boolean needed = health.get() == 0 || now < health.f() || holding && now < health.f() + CLEAR;
        if (!holding && needed) {
            int totem = find(new ItemStack(Items.TOTEM_OF_UNDYING), true);
            if (totem >= 0) return totem;
        }
        if (!back.get() || before.isEmpty() || holding && needed) return -1;
        // You've put something else there yourself.
        if (!holding && !mc.player.getOffhandItem().isEmpty()) {
            before = ItemStack.EMPTY;
            return -1;
        }
        return find(before, false);
    }

    /** The rest of the inventory before the hotbar, and what's in your hand last. */
    private static int find(ItemStack like, boolean anyKind) {
        Inventory inventory = mc.player.getInventory();
        int held = inventory.getSelectedSlot();
        for (int i = 9; i < 46; i++) {
            int slot = i == 45 ? held : i % 36;
            if (i < 45 && slot == held) continue;
            ItemStack stack = inventory.getItem(slot);
            if (anyKind ? stack.is(like.getItem()) : ItemStack.isSameItemSameComponents(stack, like)) return slot;
        }
        return -1;
    }

    /** Whether a click now is one in your own inventory, with nothing on the cursor. */
    private static boolean free() {
        return mc.player.containerMenu == mc.player.inventoryMenu && mc.player.inventoryMenu.getCarried().isEmpty() && !(mc.screen instanceof CreativeModeInventoryScreen) && !mc.player.isSpectator();
    }

    private void swap(int slot) {
        ItemStack off = mc.player.getOffhandItem();
        boolean totem = mc.player.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING);
        if (totem && !off.isEmpty()) before = off.copy();
        else if (!totem) before = ItemStack.EMPTY;
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, slot < 9 ? 36 + slot : slot, Inventory.SLOT_OFFHAND, ClickType.SWAP, mc.player);
        swaps++;
        if (totem) since = 0;
    }

    /** Totems you carry, the one in your offhand included. */
    public int left() {
        Inventory inventory = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i).is(Items.TOTEM_OF_UNDYING)) n += inventory.getItem(i).getCount();
        return n;
    }

    /** Swaps made so far, both ways. */
    public int swaps() {
        return swaps;
    }

    private void reset() {
        before = ItemStack.EMPTY;
        waited = used = 0;
        since = -1;
        refused = false;
        opened = null;
    }

    @Override
    protected void onDisable() {
        if (opened != null) Behind.uncover(opened);
        reset();
    }

    @Override
    public String status() {
        return mc.player == null ? null : refused && wanted() >= 0 ? "stand still" : String.valueOf(left());
    }
}

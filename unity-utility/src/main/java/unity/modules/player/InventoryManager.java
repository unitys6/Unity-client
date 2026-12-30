package unity.modules.player;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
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

@ModuleInfo(id = "inventory-manager", name = "Inventory Manager", category = Category.PLAYER, icon = "backpack", description = "Free space and supplies at a glance, warnings before you run out, and hotbar refills.")
public final class InventoryManager extends TextHud {
    private final BoolSetting full = add(new BoolSetting("Full warning", "Tells you when the last slot fills up.", true));
    private final NumberSetting food = add(new NumberSetting("Food warning", "Tells you when you're down to this much food. 0 turns it off.", 8, 0, 64, 1, ""));
    private final BoolSetting held = add(new BoolSetting("Held item count", "How many of what you're holding you carry in all.", true));
    private final BoolSetting refill = add(new BoolSetting("Refill hotbar", "When a stack in your hand runs out, brings another from your inventory.", false));
    private boolean wasFull, wasHungry, first = true;
    private ItemStack last = ItemStack.EMPTY;
    private int lastSlot = -1, refills;

    public InventoryManager() {
        super(1, 0.8419f, true);
        on(Events.Tick.class, e -> {
            boolean isFull = free() == 0, hungry = food() <= food.i() && food.get() > 0;
            if (!first && isFull && !wasFull && full.get()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Inventory full", "New items will stay on the ground");
            if (!first && hungry && !wasHungry) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Food running low", food() == 0 ? "Nothing left to eat" : food() + " left");
            wasFull = isFull;
            wasHungry = hungry;
            first = false;
            if (refill.get()) refill();
        });
    }

    /** Uses an ordinary inventory swap, the same as pressing a number key over the stack. */
    private void refill() {
        Inventory inventory = mc.player.getInventory();
        int slot = inventory.getSelectedSlot();
        ItemStack now = inventory.getItem(slot);
        if (now.isEmpty() && slot == lastSlot && last.getMaxStackSize() > 1 && last.getCount() == 1 && mc.screen == null && mc.options.keyUse.isDown()) {
            // Servers with Grim refuse clicks from anybody who moves: it waits for you to stand still.
            if (!Clicks.still()) return;
            for (int i = 9; i < 36; i++) {
                if (!ItemStack.isSameItemSameComponents(inventory.getItem(i), last)) continue;
                mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, i, slot, ClickType.SWAP, mc.player);
                refills++;
                break;
            }
        }
        last = inventory.getItem(slot).copy();
        lastSlot = slot;
    }

    public static int free() {
        int n = 0;
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).isEmpty()) n++;
        return n;
    }

    public static int food() {
        int n = 0;
        for (int i = 0; i < 41; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.has(DataComponents.FOOD)) n += stack.getCount();
        }
        return n;
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        int free = free(), food = food();
        out.add(new Row("Free slots", String.valueOf(free), free == 0 ? 0xFFF2555A : 0));
        out.add(new Row("Food", String.valueOf(food), wasHungry ? 0xFFF5B83D : 0));
        ItemStack stack = mc.player.getMainHandItem();
        if (held.get() && !stack.isEmpty()) {
            int n = 0;
            for (int i = 0; i < 41; i++) if (ItemStack.isSameItem(mc.player.getInventory().getItem(i), stack)) n += mc.player.getInventory().getItem(i).getCount();
            out.add(new Row(stack.getHoverName().getString(), String.valueOf(n), accent.argb()));
        }
    }

    /** Stacks brought to the hotbar so far. */
    public int refills() {
        return refills;
    }

    @Override
    protected void onEnable() {
        first = true;
    }
}

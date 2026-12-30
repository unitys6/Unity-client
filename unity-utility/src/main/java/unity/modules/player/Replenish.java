package unity.modules.player;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.Behind;
import unity.utils.Clicks;
import unity.utils.LowStack;

@ModuleInfo(id = "replenish", name = "Replenish", category = Category.PLAYER, icon = "refresh-cw", since = "1.7", description = "Fills up a stack on your hotbar from the same items in your inventory before it runs out: blocks, food, pearls, rockets. The Inventory Manager's \"Refill hotbar\" only brings a new stack once your hand is empty.")
public final class Replenish extends Module {
    private final NumberSetting at = add(new NumberSetting("Refill at", "How much of a full stack is left when it's filled up. 25 % is 16 blocks or 4 pearls.", 25, 1, 90, 1, " %"));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Wait this long before and between refills.", 4, 0, 20, 1, " ticks"));
    private final BoolSetting moving = add(new BoolSetting("While moving", "Also while you walk. Servers with Grim or a similar anti-cheat refuse inventory clicks from anybody who moves, so on those leave it off: then it waits until you stand still.", false));
    private int waited, refills;

    public Replenish() {
        on(Events.WorldChange.class, e -> waited = 0);
        on(Events.Tick.class, e -> tick());
    }

    private void tick() {
        if (Behind.busy() || mc.player.isUsingItem() || !Clicks.free() || !moving.get() && !Clicks.still()) return;
        AutoEat eat = UnityClient.get().modules.get(AutoEat.class);
        // It has something of yours in the inventory for a moment.
        if (eat.isEnabled() && eat.busy()) return;
        Inventory all = mc.player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = all.getItem(i);
            if (!LowStack.low(stack.getCount(), stack.getMaxStackSize(), at.i())) continue;
            int from = source(all, stack);
            if (from < 0) continue;
            if (waited++ < delay.i()) return;
            waited = 0;
            Clicks.topUp(from, i);
            refills++;
            return;
        }
        waited = 0;
    }

    /** The smallest stack of the same, so that the leftovers go first. */
    private static int source(Inventory all, ItemStack like) {
        int best = -1;
        for (int i = 9; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = all.getItem(i);
            if (ItemStack.isSameItemSameComponents(stack, like) && (best < 0 || stack.getCount() < all.getItem(best).getCount())) best = i;
        }
        return best;
    }

    /** Refills so far. */
    public int refills() {
        return refills;
    }
}

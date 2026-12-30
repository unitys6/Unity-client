package unity.modules.combat;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.KeySetting;
import unity.setting.NumberSetting;
import unity.utils.UseKey;

/** Takes something from the hotbar into the hand, throws it, and takes back what was there. */
@ModuleInfo(id = "quick-throw", name = "Quick Throw", category = Category.COMBAT, icon = "send", since = "2.2", description = "A key each for an ender pearl, a wind charge and experience: takes it from your hotbar, throws it and goes back to what you held.")
public final class QuickThrow extends Module {
    private enum Step { NONE, TAKE, THROW, BACK }

    private final NumberSetting stay = add(new NumberSetting("Back after", "How long it stays in your hand once it's thrown.", 2, 1, 10, 1, " ticks"));
    private final UseKey use = new UseKey();
    private Step step = Step.NONE;
    private int slot, before, clock;

    public QuickThrow() {
        add(new KeySetting("Pearl key", "Throws an ender pearl.", Keybind.NONE, () -> begin(Items.ENDER_PEARL, "ender pearl")));
        add(new KeySetting("Wind charge key", "Throws a wind charge.", Keybind.NONE, () -> begin(Items.WIND_CHARGE, "wind charge")));
        add(new KeySetting("Experience key", "Throws a bottle o' enchanting.", Keybind.NONE, () -> begin(Items.EXPERIENCE_BOTTLE, "bottle o' enchanting")));
        on(Events.WorldChange.class, e -> step = Step.NONE);
        on(Events.Tick.class, e -> tick());
    }

    private void begin(Item what, String name) {
        if (mc.player == null || step != Step.NONE || !UseKey.handsFree()) return;
        Inventory all = mc.player.getInventory();
        slot = -1;
        for (int i = 0; i < 9 && slot < 0; i++) if (all.getItem(i).is(what)) slot = i;
        if (slot < 0) {
            UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Quick Throw", "There's no " + name + " in your hotbar.");
            return;
        }
        if (mc.player.getCooldowns().isOnCooldown(all.getItem(slot))) return;
        before = all.getSelectedSlot();
        all.setSelectedSlot(slot);
        clock = 0;
        step = Step.TAKE;
    }

    private void tick() {
        if (step == Step.NONE) return;
        Inventory all = mc.player.getInventory();
        // Another slot was chosen by hand: that's what you want to hold.
        if (all.getSelectedSlot() != slot || !mc.player.isAlive()) {
            end(false);
            return;
        }
        clock++;
        switch (step) {
            case TAKE -> {
                if (!use.aim(e -> false) && clock < 5) return;
                use.press();
                clock = 0;
                step = Step.THROW;
            }
            case THROW -> {
                if (clock < 1) return;
                use.release();
                clock = 0;
                step = Step.BACK;
            }
            default -> {
                if (clock >= stay.i()) end(true);
            }
        }
    }

    private void end(boolean back) {
        use.release();
        if (back && mc.player != null) mc.player.getInventory().setSelectedSlot(before);
        step = Step.NONE;
    }

    @Override
    protected void onDisable() {
        if (step != Step.NONE) end(true);
    }
}

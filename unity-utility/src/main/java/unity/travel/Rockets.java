package unity.travel;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import unity.utils.Keys;
import unity.utils.Behind;

/** The elytra you wear and the rockets within reach, used with the ordinary use key. */
public final class Rockets {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Under this many uses left nobody should take off. */
    public static final int FRESH = 60;
    private int before = -1, pressed, boost;

    /** One that boosts and doesn't blow up in your face. */
    public static boolean good(ItemStack stack) {
        if (!stack.is(Items.FIREWORK_ROCKET)) return false;
        Fireworks what = stack.get(DataComponents.FIREWORKS);
        return what == null || what.explosions().isEmpty();
    }

    /** Those within reach: in the hotbar and the other hand. */
    public static int count() {
        Inventory all = mc.player.getInventory();
        int n = good(mc.player.getOffhandItem()) ? mc.player.getOffhandItem().getCount() : 0;
        for (int i = 0; i < 9; i++) if (good(all.getItem(i))) n += all.getItem(i).getCount();
        return n;
    }

    /** All you carry. */
    public static int carried() {
        int n = count();
        for (int i = 9; i < Inventory.INVENTORY_SIZE; i++) if (good(mc.player.getInventory().getItem(i))) n += mc.player.getInventory().getItem(i).getCount();
        return n;
    }

    /** Uses the elytra has left before it stops carrying you, or 0 without one. */
    public static int wear() {
        return wear(mc.player.getItemBySlot(EquipmentSlot.CHEST));
    }

    public static int wear(ItemStack worn) {
        if (!LivingEntity.canGlideUsing(worn, EquipmentSlot.CHEST)) return 0;
        return worn.isDamageableItem() ? worn.getMaxDamage() - worn.getDamageValue() - 1 : Integer.MAX_VALUE;
    }

    boolean boosting() {
        return boost > 0;
    }

    /** Ticks the last one still pushes for. */
    int left() {
        return boost;
    }

    void tick() {
        if (boost > 0) boost--;
        // A tick to press it, a tick for the game to see it.
        if (pressed > 0 && --pressed == 0) Keys.set(mc.options.keyUse, false);
        // Minecraft lets go of every key when a window opens, and then the rocket wouldn't go off.
        else if (pressed > 0 && !mc.options.keyUse.isDown()) {
            Keys.set(mc.options.keyUse, true);
            pressed = 2;
        }
    }

    boolean fire() {
        if (boost > 0 || pressed > 0 || Behind.busy() || mc.player.isUsingItem()) return false;
        Inventory all = mc.player.getInventory();
        int slot = -1, empty = -1;
        for (int i = 8; i >= 0; i--) {
            if (good(all.getItem(i))) slot = i;
            if (all.getItem(i).isEmpty()) empty = i;
        }
        ItemStack used = slot >= 0 ? all.getItem(slot) : mc.player.getOffhandItem();
        if (!good(used)) return false;
        // From the other hand, so that what's in this one isn't used instead.
        if (slot < 0) slot = empty >= 0 ? empty : all.getSelectedSlot();
        if (before < 0) before = all.getSelectedSlot();
        all.setSelectedSlot(slot);
        Keys.set(mc.options.keyUse, true);
        pressed = 2;
        Fireworks what = used.get(DataComponents.FIREWORKS);
        boost = 10 * ((what == null ? 1 : what.flightDuration()) + 1) + 8;
        return true;
    }

    /** Lets go of the key and takes what you had in hand before. */
    void done() {
        if (pressed > 0) Keys.set(mc.options.keyUse, false);
        if (before >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(before);
        before = -1;
        pressed = boost = 0;
    }
}

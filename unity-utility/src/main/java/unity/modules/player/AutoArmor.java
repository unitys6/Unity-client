package unity.modules.player;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.ArmorWorth;
import unity.utils.Behind;
import unity.utils.Clicks;

@ModuleInfo(id = "auto-armor", name = "Auto Armor", category = Category.PLAYER, icon = "shirt", since = "1.7", description = "Wears the best armor you carry, by its armor, toughness and enchantments. Changes a piece only when another is really better, and never while you glide.")
public final class AutoArmor extends Module {
    /** The slots of the inventory screen, from the top. */
    private static final EquipmentSlot[] PLACES = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** A piece that comes off again this soon was taken off by you or the server, and is left alone for a while. */
    private static final int REFUSED = 100, LEAVE = 600;

    private final NumberSetting delay = add(new NumberSetting("Delay", "Wait this long before and between changes.", 4, 0, 20, 1, " ticks"));
    private final BoolSetting elytra = add(new BoolSetting("Keep elytra", "Doesn't change an elytra you're wearing for a chestplate.", true));
    private final BoolSetting cursed = add(new BoolSetting("Leave cursed", "Doesn't put on armor with a curse: with Binding it can't be taken off again.", true));
    private final BoolSetting moving = add(new BoolSetting("While moving", "Also while you walk. Servers with Grim or a similar anti-cheat refuse inventory clicks from anybody who moves, so on those leave it off: then it waits until you stand still.", false));
    private final ItemStack[] put = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    private final int[] since = new int[4], leave = new int[4];
    private int waited, changes;

    public AutoArmor() {
        on(Events.WorldChange.class, e -> reset());
        on(Events.Tick.class, e -> tick());
    }

    private void tick() {
        for (int i = 0; i < 4; i++) {
            since[i]++;
            if (leave[i] > 0) leave[i]--;
        }
        if (Behind.busy() || mc.player.isUsingItem() || mc.player.isFallFlying() || !Clicks.free() || !moving.get() && !Clicks.still()) return;
        for (int i = 0; i < 4; i++) {
            int from = leave[i] > 0 ? -1 : better(PLACES[i]);
            if (from < 0) continue;
            if (waited++ < delay.i()) return;
            waited = 0;
            ItemStack piece = mc.player.getInventory().getItem(from);
            if (since[i] < REFUSED && ItemStack.isSameItemSameComponents(piece, put[i])) {
                leave[i] = LEAVE;
                return;
            }
            put[i] = piece.copy();
            since[i] = 0;
            Clicks.wear(from, InventoryMenu.ARMOR_SLOT_START + i);
            changes++;
            return;
        }
        waited = 0;
    }

    /** The inventory slot of something better than what's worn there, or -1. */
    private int better(EquipmentSlot place) {
        ItemStack worn = mc.player.getItemBySlot(place);
        if (EnchantmentHelper.has(worn, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) return -1;
        if (elytra.get() && worn.has(DataComponents.GLIDER)) return -1;
        int best = -1;
        double most = worth(worn, place);
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            Equippable fits = stack.get(DataComponents.EQUIPPABLE);
            if (fits == null || fits.slot() != place || !fits.canBeEquippedBy(mc.player.getType())) continue;
            if (cursed.get() && stack.getEnchantments().keySet().stream().anyMatch(e -> e.is(EnchantmentTags.CURSE))) continue;
            double w = worth(stack, place);
            if (ArmorWorth.better(w, most)) {
                best = i;
                most = w;
            }
        }
        return best;
    }

    private static double worth(ItemStack stack, EquipmentSlot place) {
        if (stack.isEmpty()) return 0;
        ItemAttributeModifiers gives = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        int protection = 0, special = 0, extras = 0;
        for (var e : stack.getEnchantments().entrySet()) {
            Holder<Enchantment> kind = e.getKey();
            if (kind.is(EnchantmentTags.CURSE)) continue;
            if (kind.is(Enchantments.PROTECTION)) protection += e.getIntValue();
            else if (kind.is(Enchantments.FIRE_PROTECTION) || kind.is(Enchantments.BLAST_PROTECTION) || kind.is(Enchantments.PROJECTILE_PROTECTION)) special += e.getIntValue();
            else extras += e.getIntValue();
        }
        double armor = gives.compute(Attributes.ARMOR, 0, place);
        // A pumpkin or a head with an enchantment still isn't armor.
        return armor <= 0 ? 0 : ArmorWorth.of(armor, gives.compute(Attributes.ARMOR_TOUGHNESS, 0, place), gives.compute(Attributes.KNOCKBACK_RESISTANCE, 0, place), protection, special, extras);
    }

    private void reset() {
        for (int i = 0; i < 4; i++) {
            put[i] = ItemStack.EMPTY;
            leave[i] = 0;
            since[i] = REFUSED;
        }
        waited = 0;
    }

    /** Pieces put on so far. */
    public int changes() {
        return changes;
    }

    @Override
    protected void onEnable() {
        reset();
    }
}

package unity.modules.player;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.modules.combat.AutoTotem;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.utils.Behind;
import unity.utils.Clicks;
import unity.utils.Foods;
import unity.utils.Keys;
import unity.utils.UseKey;

@ModuleInfo(id = "auto-eat", name = "Auto Eat", category = Category.PLAYER, icon = "drumstick", since = "1.7", enabled = true, description = "Eats when you get hungry: the food that helps most without going to waste. Holds the use key until it's eaten, then goes back to what was in your hand. Leaves anything harmful alone, and food with a name of its own.")
public final class AutoEat extends Module {
    private static final Set<Item> NEVER = Set.of(Items.CHORUS_FRUIT, Items.PUFFERFISH, Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO, Items.SUSPICIOUS_STEW, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);
    /** From here down you can't sprint. */
    private static final int STARVING = 6;
    /** How long after a hit you count as fighting, in ticks. */
    private static final int FIGHT = 40;

    private enum Step { IDLE, READY, EATING, DONE }

    private final NumberSetting hunger = add(new NumberSetting("Eat at", "Eats once your hunger bar is down to this. 20 is full.", 14, 1, 19, 1, ""));
    private final NumberSetting health = add(new NumberSetting("Or at health", "Also eats when you're down to this much health and food would bring it back. 20 is full, 0 never.", 10, 0, 19, 1, ""));
    private final NumberSetting golden = add(new NumberSetting("Golden apple at health", "Eats a golden apple once you're down to this, unless the last one still works. 0 never.", 8, 0, 19, 1, ""));
    private final BoolSetting enchanted = add(Setting.when(() -> golden.get() > 0, new BoolSetting("Enchanted ones too", "Uses an enchanted golden apple when there's no ordinary one.", false)));
    private final BoolSetting inventory = add(new BoolSetting("From the inventory", "With no food on the hotbar, swaps some into your hand and swaps it back after.", true));
    private final BoolSetting moving = add(Setting.when(inventory::get, new BoolSetting("Swap while moving", "Takes food from the inventory while you walk, too. Servers with Grim or a similar anti-cheat refuse that, so with this off it waits until you stand still.", false)));
    private final UseKey key = new UseKey();
    /** The hotbar slot that's eaten with, the one from before, and the inventory slot the food came from (or -1). */
    private int slot, before, borrowed = -1;
    private ItemStack lent = ItemStack.EMPTY;
    private int waited, patience, pause, fighting, swaps, swapping, meals;
    /** Read on the network thread as well. */
    private volatile Step step = Step.IDLE;
    private boolean swallowed, urgent;
    private String waiting;

    /** @param slot in the inventory, or the offhand */
    private record Meal(int slot, ItemStack stack, boolean urgent) {}

    public AutoEat() {
        on(Events.WorldChange.class, e -> forget());
        on(Events.Attack.class, e -> fighting = FIGHT);
        // Swallowed. The key comes up before Minecraft looks at it again, or it would work whatever is in the crosshair.
        on(Events.PacketIn.class, e -> {
            if (step == Step.EATING && e.packet() instanceof ClientboundEntityEventPacket p && p.getEventId() == EntityEvent.USE_ITEM_COMPLETE) mc.execute(() -> {
                if (step != Step.EATING || mc.level == null || p.getEntity(mc.level) != mc.player) return;
                swallowed = true;
                key.release();
            });
        });
        on(Events.Tick.class, e -> tick());
    }

    private void tick() {
        if (pause > 0) pause--;
        if (fighting > 0) fighting--;
        totems();
        if (!mc.player.isAlive()) {
            forget();
            return;
        }
        waiting = null;
        switch (step) {
            case IDLE -> {
                Meal meal = pause > 0 ? null : meal();
                if (meal != null && clear(meal)) begin(meal);
            }
            case READY -> ready();
            case EATING -> eat();
            case DONE -> {
                // The new hunger follows a moment after.
                if (++waited < 6) return;
                Meal more = pause > 0 ? null : meal();
                if (more != null && inHand(more) && clear(more)) {
                    urgent = more.urgent;
                    go(Step.READY);
                } else back();
            }
        }
    }

    // ---- What to eat ----

    private Meal meal() {
        if (!mc.gameMode.canHurtPlayer()) return null;
        var food = mc.player.getFoodData();
        float now = mc.player.getHealth();
        if (now <= golden.f() && mc.player.getAbsorptionAmount() <= 0 && !mc.player.hasEffect(MobEffects.REGENERATION)) {
            Meal apple = find(Items.GOLDEN_APPLE);
            if (apple == null && enchanted.get()) apple = find(Items.ENCHANTED_GOLDEN_APPLE);
            if (apple != null) return apple;
        }
        int level = food.getFoodLevel();
        boolean hurt = now <= health.f() && Foods.heals(level, food.getSaturationLevel());
        if (level >= Foods.FULL || level > hunger.i() && !hurt) return null;
        return find(null);
    }

    /** What to eat: the offhand's first, then the hotbar's, then the inventory's. @param only this, or null for the best food */
    private Meal find(Item only) {
        boolean urgent = only != null || mc.player.getFoodData().getFoodLevel() <= STARVING || mc.player.getHealth() <= health.f();
        int found = best(Inventory.SLOT_OFFHAND, Inventory.SLOT_OFFHAND + 1, only);
        if (found >= 0 && plainHand() < 0) found = -1;
        if (found < 0) found = best(0, 9, only);
        if (found < 0 && inventory.get()) found = best(9, 36, only);
        return found < 0 ? null : new Meal(found, mc.player.getInventory().getItem(found), urgent);
    }

    private int best(int from, int to, Item only) {
        var data = mc.player.getFoodData();
        int best = -1;
        double worth = 0;
        for (int i = from; i < to; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food == null || !stack.has(DataComponents.CONSUMABLE) || mc.player.getCooldowns().isOnCooldown(stack)) continue;
            if (only != null ? !stack.is(only) : !good(stack)) continue;
            double w = Foods.worth(data.getFoodLevel(), data.getSaturationLevel(), food.nutrition(), food.saturation());
            // What's in the hand already wins a draw.
            if (best < 0 || w > worth || w == worth && i == mc.player.getInventory().getSelectedSlot()) {
                best = i;
                worth = w;
            }
        }
        return best;
    }

    /** Ordinary food: nothing that harms or moves you, no golden apples, and nothing somebody has named. */
    private static boolean good(ItemStack stack) {
        if (NEVER.contains(stack.getItem()) || stack.has(DataComponents.CUSTOM_NAME)) return false;
        Consumable how = stack.get(DataComponents.CONSUMABLE);
        return how.onConsumeEffects().stream().allMatch(e -> !(e instanceof ApplyStatusEffectsConsumeEffect apply) || apply.effects().stream().allMatch(i -> i.getEffect().value().isBeneficial()));
    }

    // ---- Whether now is a good time ----

    private boolean clear(Meal meal) {
        if (!UseKey.handsFreeBehind() || mc.options.keyUse.isDown() || swapping > 0 || mc.player.containerMenu != mc.player.inventoryMenu) return false;
        SpawnerProtect protect = UnityClient.get().modules.get(SpawnerProtect.class);
        if (protect.isEnabled() && "Saving spawners".equals(protect.status())) return false;
        if (!meal.urgent && (fighting > 0 || mc.options.keyAttack.isDown() || mc.gameMode.isDestroying())) return false;
        // The totem in your hand is worth more than a meal, unless there's one in the offhand as well.
        ItemStack held = mc.player.getMainHandItem();
        if (meal.slot != Inventory.SLOT_OFFHAND && held.is(Items.TOTEM_OF_UNDYING) && !mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && mc.player.getHealth() <= health.f()) return wait("keeps your totem in hand");
        if (mc.hitResult instanceof EntityHitResult hit && !through(hit.getEntity(), meal.urgent)) return wait("look away to eat");
        if (plants(meal.stack)) return wait("look away to eat");
        if (meal.slot < 9 || meal.slot == Inventory.SLOT_OFFHAND) return true;
        return moving.get() || Clicks.still() ? Clicks.free() : wait("stand still to eat");
    }

    private boolean wait(String why) {
        waiting = why;
        return false;
    }

    /** Monsters don't mind being offered food. Animals eat it, villagers trade, and a player may be a server's shopkeeper. */
    private static boolean through(Entity entity, boolean urgent) {
        return entity instanceof Enemy || urgent && entity instanceof Player;
    }

    /** Whether it would be planted where you're looking, as a carrot on farmland. */
    private static boolean plants(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item) || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) return false;
        BlockPos at = mc.level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
        return mc.level.getBlockState(at).canBeReplaced() && item.getBlock().defaultBlockState().canSurvive(mc.level, at);
    }

    /** Auto Totem goes first: nothing is started just as it swaps. */
    private void totems() {
        AutoTotem totem = UnityClient.get().modules.get(AutoTotem.class);
        if (swapping > 0) swapping--;
        if (totem.swaps() != swaps) swapping = 5;
        swaps = totem.swaps();
    }

    // ---- Eating ----

    private void begin(Meal meal) {
        Inventory all = mc.player.getInventory();
        before = all.getSelectedSlot();
        urgent = meal.urgent;
        borrowed = -1;
        if (meal.slot == Inventory.SLOT_OFFHAND) slot = plainHand();
        else if (meal.slot < 9) slot = meal.slot;
        else {
            slot = before;
            borrowed = meal.slot;
            lent = all.getItem(slot).copy();
            Clicks.swap(Clicks.menu(borrowed), slot);
        }
        all.setSelectedSlot(slot);
        go(Step.READY);
    }

    private void go(Step next) {
        step = next;
        waited = patience = 0;
        swallowed = false;
    }

    /** What's in the hand gets the click before the offhand does, so it has to be something that has no use of its own. */
    private static int plainHand() {
        Inventory all = mc.player.getInventory();
        if (plain(all.getItem(all.getSelectedSlot()))) return all.getSelectedSlot();
        for (int i = 0; i < 9; i++) if (plain(all.getItem(i))) return i;
        return -1;
    }

    private static boolean plain(ItemStack stack) {
        return stack.isEmpty() || stack.is(ItemTags.SWORDS) && !stack.has(DataComponents.BLOCKS_ATTACKS) || stack.is(ItemTags.PICKAXES) || stack.is(Items.TOTEM_OF_UNDYING);
    }

    /** Whether this meal is the one in the hand that eats now. */
    private boolean inHand(Meal meal) {
        return mine() && (meal.slot == slot || meal.slot == Inventory.SLOT_OFFHAND && plain(mc.player.getMainHandItem()));
    }

    /** Whether the slot is still the one this chose. */
    private boolean mine() {
        return mc.player.getInventory().getSelectedSlot() == slot;
    }

    private void ready() {
        if (mc.player.isUsingItem()) {
            key.stand();
            go(Step.EATING);
            eat();
            return;
        }
        if (!mine() || Behind.busy() || ++waited > 20 || !urgent && mc.options.keyAttack.isDown()) {
            // Something is in the way, or you've begun something else. Once more in a while.
            pause = 40;
            finish();
            return;
        }
        if (mc.options.keyAttack.isDown()) {
            // Minecraft can't eat while it mines.
            Keys.set(mc.options.keyAttack, false);
            return;
        }
        if (waited >= 2 && !plants(mc.player.getInventory().getItem(slot)) && key.aim(e -> through(e, true))) key.press();
    }

    private void eat() {
        if (swallowed || !mc.player.isUsingItem()) {
            if (swallowed) meals++;
            else pause = 10;
            finish();
        } else if (!mine() || mc.player.getTicksUsingItem() > length() + 60) {
            // You've changed slots, or the server doesn't let you eat here.
            pause = 100;
            finish();
        } else if (!Behind.busy()) key.press();
    }

    private static int length() {
        Consumable how = mc.player.getUseItem().get(DataComponents.CONSUMABLE);
        return how == null ? 32 : how.consumeTicks();
    }

    private void finish() {
        key.release();
        if (Keys.held(mc.options.keyAttack) && mc.screen == null) Keys.set(mc.options.keyAttack, true);
        go(Step.DONE);
    }

    /** Puts everything back where it was. */
    private void back() {
        Inventory all = mc.player.getInventory();
        if (borrowed >= 0) {
            // A while of walking is fine; for ever isn't, or your own item never comes back.
            if (!Clicks.free() || !moving.get() && !Clicks.still() && ++patience < 200) return;
            // Unless somebody has moved it since.
            if (ItemStack.isSameItemSameComponents(all.getItem(borrowed), lent)) Clicks.swap(Clicks.menu(borrowed), slot);
        }
        if (mine()) all.setSelectedSlot(before);
        forget();
    }

    private void forget() {
        key.release();
        borrowed = -1;
        lent = ItemStack.EMPTY;
        go(Step.IDLE);
    }

    /** Meals finished so far. */
    public int meals() {
        return meals;
    }

    public boolean busy() {
        return step != Step.IDLE;
    }

    @Override
    protected void onDisable() {
        if (mc.player == null || step == Step.IDLE) return;
        key.release();
        back();
        forget();
    }

    @Override
    public String status() {
        return step == Step.READY || step == Step.EATING ? "eating" : waiting;
    }
}

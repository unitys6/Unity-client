package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import unity.UnityClient;
import unity.modules.player.AutoArmor;
import unity.modules.player.AutoEat;
import unity.modules.player.AutoFish;
import unity.modules.player.Replenish;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;

/** Eating, dressing, fishing and refilling, each as the server sees it. */
@SuppressWarnings("UnstableApiUsage")
final class LifeSuite {
    private LifeSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            commands(world, "gamerule spawn_mobs false", "difficulty easy", "gamemode survival Player0", "clear Player0", "tp Player0 0.5 -60 0.5 0 5");
            d.disable("auto-eat", "auto-totem");
            d.check("Auto Eat picks good food, and goes back", () -> eat(d, world));
            d.check("Auto Eat leaves harmful food and golden apples alone", () -> harmful(d, world));
            d.check("Auto Eat saves golden apples for low health", () -> golden(d, world));
            d.check("Auto Eat brings food from the inventory and puts it back", () -> borrowed(d, world));
            d.check("Auto Eat uses the offhand, and doesn't open the chest in front", () -> offhand(d, world));
            d.check("Auto Eat waits for your own mining and screens", () -> polite(d, world));
            d.check("Auto Armor", () -> armor(d, world));
            d.check("Replenish", () -> replenish(d, world));
            d.check("Auto Fish", () -> fish(d, world));
        }
    }

    // ---- Eating ----

    private static void eat(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "item replace entity Player0 hotbar.0 with diamond_pickaxe", "item replace entity Player0 hotbar.3 with cookie 5", "item replace entity Player0 hotbar.5 with cooked_beef 5", "item replace entity Player0 hotbar.6 with bread 5");
        hungry(d, world, 8);
        int before = meals();
        d.enable("auto-eat");
        until(d, world, "eaten", 200, me -> me.getFoodData().getFoodLevel() >= 16);
        settled(d);
        same(4, count(world, Items.COOKED_BEEF), "steaks left");
        same(5, count(world, Items.BREAD), "bread left");
        same(5, count(world, Items.COOKIE), "cookies left");
        same(0, held(world), "slot in the hand");
        same(before + 1, meals(), "meals");
        that(!d.ask(() -> UnityClient.mc().options.keyUse.isDown() || UnityClient.mc().options.keyShift.isDown()), "a key is still down");
        // Not hungry enough for another.
        d.game.waitTicks(60);
        same(before + 1, meals(), "meals a while later");
        d.disable("auto-eat");
    }

    private static void harmful(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        Item[] bad = {Items.CHORUS_FRUIT, Items.PUFFERFISH, Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO, Items.SUSPICIOUS_STEW, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.CHICKEN};
        for (int i = 0; i < bad.length; i++) commands(world, "item replace entity Player0 hotbar." + i + " with " + name(bad[i]));
        commands(world, "item replace entity Player0 inventory.0 with bread[custom_name='Lucky bread'] 3");
        hungry(d, world, 5);
        int before = meals();
        d.enable("auto-eat");
        d.game.waitTicks(120);
        for (Item i : bad) same(1, count(world, i), name(i));
        same(3, count(world, Items.BREAD), "named bread");
        same(before, meals(), "meals");
        // Something decent among it all is found.
        commands(world, "item replace entity Player0 inventory.1 with bread 1");
        until(d, world, "bread eaten", 200, me -> me.getFoodData().getFoodLevel() >= 8);
        settled(d);
        for (Item i : bad) same(1, count(world, i), name(i));
        same(3, count(world, Items.BREAD), "named bread");
        d.disable("auto-eat");
    }

    private static void golden(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "item replace entity Player0 hotbar.2 with golden_apple 3", "item replace entity Player0 hotbar.3 with enchanted_golden_apple 2", "gamerule natural_health_regeneration false");
        d.enable("auto-eat");
        d.game.waitTicks(40);
        same(3, count(world, Items.GOLDEN_APPLE), "golden apples at full health");
        commands(world, "damage Player0 14 generic");
        until(d, world, "a golden apple eaten", 200, me -> me.getAbsorptionAmount() > 0);
        d.game.waitTicks(80);
        same(2, count(world, Items.GOLDEN_APPLE), "golden apples left while the first one works");
        d.disable("auto-eat");
        commands(world, "effect clear Player0", "clear Player0 golden_apple");
        hurt(d, world, 6);
        d.enable("auto-eat");
        d.game.waitTicks(80);
        same(2, count(world, Items.ENCHANTED_GOLDEN_APPLE), "enchanted ones, not allowed");
        d.<BoolSetting>set("auto-eat", "Enchanted ones too", s -> s.set(true));
        until(d, world, "an enchanted golden apple eaten", 200, me -> me.getAbsorptionAmount() > 0);
        settled(d);
        same(1, count(world, Items.ENCHANTED_GOLDEN_APPLE), "enchanted ones left");
        d.<BoolSetting>set("auto-eat", "Enchanted ones too", s -> s.set(false));
        d.disable("auto-eat");
        commands(world, "gamerule natural_health_regeneration true", "effect clear Player0");
    }

    private static void borrowed(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "item replace entity Player0 hotbar.0 with diamond_sword", "item replace entity Player0 inventory.10 with bread 2");
        for (int i = 1; i < 9; i++) commands(world, "item replace entity Player0 hotbar." + i + " with cobblestone 64");
        d.<BoolSetting>set("auto-eat", "From the inventory", s -> s.set(false));
        hungry(d, world, 12);
        d.enable("auto-eat");
        d.game.waitTicks(60);
        same(2, count(world, Items.BREAD), "bread, not allowed");
        d.<BoolSetting>set("auto-eat", "From the inventory", s -> s.set(true));
        until(d, world, "bread eaten", 200, me -> me.getFoodData().getFoodLevel() >= 15);
        settled(d);
        that(ask(world, me -> me.getInventory().getItem(0).is(Items.DIAMOND_SWORD)), "the sword isn't back in the hand");
        that(ask(world, me -> me.getInventory().getItem(19).is(Items.BREAD) && me.getInventory().getItem(19).getCount() == 1), "the bread isn't back in its slot");
        that(ask(world, me -> me.containerMenu.getCarried().isEmpty()), "something is on the cursor");
        d.disable("auto-eat");
    }

    private static void offhand(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        // The chest is what a click would open. Rods have a use of their own, so another slot has to be in hand.
        commands(world, "setblock 0 -59 2 chest[facing=north]", "tp Player0 0.5 -60 0.5 0 15", "item replace entity Player0 weapon.offhand with cooked_porkchop 3", "item replace entity Player0 hotbar.0 with fishing_rod", "item replace entity Player0 hotbar.4 with diamond_pickaxe");
        d.until("the chest in the crosshair", 60, () -> UnityClient.mc().hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && UnityClient.mc().level.getBlockState(hit.getBlockPos()).is(Blocks.CHEST));
        hungry(d, world, 8);
        d.enable("auto-eat");
        for (int i = 0; i < 120 && ask(world, me -> me.getFoodData().getFoodLevel()) < 16; i++) {
            d.game.waitTick();
            that(d.ask(() -> UnityClient.mc().screen == null), "a screen opened");
        }
        settled(d);
        same(2, count(world, Items.COOKED_PORKCHOP), "porkchops left");
        same(0, held(world), "slot in the hand");
        that(!d.ask(() -> UnityClient.mc().options.keyShift.isDown() || UnityClient.mc().player.isShiftKeyDown()), "still sneaking");
        that(world.getServer().computeOnServer(s -> ChestBlockEntity.getOpenCount(s.overworld(), new net.minecraft.core.BlockPos(0, -59, 2)) == 0), "the chest is open");
        d.disable("auto-eat");
        commands(world, "setblock 0 -59 2 air");
    }

    private static void polite(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "item replace entity Player0 hotbar.1 with bread 9", "setblock 0 -59 2 obsidian", "tp Player0 0.5 -60 0.5 0 15");
        hungry(d, world, 12);
        d.game.getInput().holdKey(o -> o.keyAttack);
        d.game.waitTicks(5);
        that(d.ask(() -> UnityClient.mc().gameMode.isDestroying()), "nothing is being mined");
        d.enable("auto-eat");
        d.game.waitTicks(60);
        same(9, count(world, Items.BREAD), "bread while mining");
        that(d.ask(() -> UnityClient.mc().gameMode.isDestroying()), "the mining stopped");
        d.game.getInput().releaseKey(o -> o.keyAttack);
        d.tell(() -> UnityClient.mc().setScreen(new InventoryScreen(UnityClient.mc().player)));
        d.game.waitTicks(60);
        same(9, count(world, Items.BREAD), "bread with the inventory open");
        d.tell(() -> UnityClient.mc().player.closeContainer());
        until(d, world, "bread eaten", 200, me -> me.getFoodData().getFoodLevel() >= 15);
        settled(d);
        // In need it doesn't wait.
        d.disable("auto-eat");
        hungry(d, world, 4);
        d.game.getInput().holdKey(o -> o.keyAttack);
        d.game.waitTicks(5);
        int left = count(world, Items.BREAD);
        d.enable("auto-eat");
        until(d, world, "bread eaten in need", 200, me -> me.getFoodData().getFoodLevel() >= 9);
        that(count(world, Items.BREAD) < left, "no bread is gone");
        d.game.getInput().releaseKey(o -> o.keyAttack);
        d.disable("auto-eat");
        commands(world, "setblock 0 -59 2 air");
    }

    // ---- Armor ----

    private static void armor(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "item replace entity Player0 hotbar.0 with diamond_sword", "item replace entity Player0 hotbar.4 with leather_helmet", "item replace entity Player0 inventory.3 with iron_helmet", "item replace entity Player0 inventory.4 with iron_chestplate[enchantments={protection:4}]", "item replace entity Player0 inventory.5 with diamond_chestplate",
                "item replace entity Player0 armor.legs with diamond_leggings", "item replace entity Player0 inventory.6 with netherite_leggings[enchantments={binding_curse:1}]", "item replace entity Player0 inventory.7 with golden_boots", "item replace entity Player0 inventory.8 with iron_boots");
        d.enable("auto-armor");
        until(d, world, "dressed", 200, me -> worn(me, EquipmentSlot.HEAD, Items.IRON_HELMET) && worn(me, EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE) && worn(me, EquipmentSlot.FEET, Items.IRON_BOOTS));
        int changes = d.ask(() -> unity().modules.get(AutoArmor.class).changes());
        d.game.waitTicks(60);
        same(changes, d.ask(() -> unity().modules.get(AutoArmor.class).changes()), "changes once dressed");
        that(ask(world, me -> worn(me, EquipmentSlot.LEGS, Items.DIAMOND_LEGGINGS)), "put on cursed leggings");
        that(ask(world, me -> me.getInventory().getItem(0).is(Items.DIAMOND_SWORD) && me.containerMenu.getCarried().isEmpty()), "the hand or the cursor has changed");
        for (Item i : new Item[] {Items.LEATHER_HELMET, Items.IRON_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.GOLDEN_BOOTS}) same(1, count(world, i), name(i));
        d.<BoolSetting>set("auto-armor", "Leave cursed", s -> s.set(false));
        until(d, world, "the cursed ones, once allowed", 100, me -> worn(me, EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS));
        d.<BoolSetting>set("auto-armor", "Leave cursed", s -> s.set(true));
        // What the elytra replaced is in the inventory again.
        commands(world, "item replace entity Player0 armor.chest with elytra", "item replace entity Player0 inventory.9 with diamond_chestplate");
        d.game.waitTicks(60);
        that(ask(world, me -> worn(me, EquipmentSlot.CHEST, Items.ELYTRA)), "the elytra was taken off");
        d.<BoolSetting>set("auto-armor", "Keep elytra", s -> s.set(false));
        until(d, world, "a chestplate for the elytra", 100, me -> worn(me, EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE));
        same(1, count(world, Items.ELYTRA), "elytra");
        d.<BoolSetting>set("auto-armor", "Keep elytra", s -> s.set(true));
        d.disable("auto-armor");
    }

    private static boolean worn(ServerPlayer me, EquipmentSlot slot, Item item) {
        return me.getItemBySlot(slot).is(item);
    }

    // ---- Refilling ----

    private static void replenish(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "item replace entity Player0 hotbar.1 with cobblestone 17", "item replace entity Player0 hotbar.2 with ender_pearl 4", "item replace entity Player0 hotbar.3 with bread 3", "item replace entity Player0 inventory.5 with cobblestone 64", "item replace entity Player0 inventory.6 with cobblestone 20", "item replace entity Player0 inventory.7 with ender_pearl 16",
                "item replace entity Player0 inventory.8 with bread[custom_name='Other'] 60");
        d.enable("replenish");
        // Servers with an anti-cheat refuse clicks from somebody who walks: nothing until you stand.
        d.game.getInput().holdKeyFor(o -> o.keyDown, 30);
        same(4, ask(world, me -> me.getInventory().getItem(2).getCount()), "pearls while walking");
        until(d, world, "the pearls", 100, me -> me.getInventory().getItem(2).getCount() == 16);
        d.game.waitTicks(20);
        same(4, ask(world, me -> me.getInventory().getItem(16).getCount()), "pearls left behind");
        same(17, ask(world, me -> me.getInventory().getItem(1).getCount()), "cobblestone that isn't low yet");
        same(3, ask(world, me -> me.getInventory().getItem(3).getCount()), "bread that's different from the rest");
        // One less, as if you'd placed it.
        commands(world, "item modify entity Player0 hotbar.1 {function:'minecraft:set_count',count:16}");
        until(d, world, "the cobblestone", 100, me -> me.getInventory().getItem(1).getCount() == 36);
        d.game.waitTicks(20);
        same(64, ask(world, me -> me.getInventory().getItem(14).getCount()), "the full stack, which goes last");
        same(100, count(world, Items.COBBLESTONE), "cobblestone in all");
        same(20, count(world, Items.ENDER_PEARL), "pearls in all");
        same(2, d.ask(() -> unity().modules.get(Replenish.class).refills()), "refills");
        that(ask(world, me -> me.containerMenu.getCarried().isEmpty()), "something is on the cursor");
        d.disable("replenish");
    }

    // ---- Fishing ----

    private static void fish(Driver d, TestSingleplayerContext world) {
        fresh(d, world);
        commands(world, "fill -6 -64 4 6 -61 16 water", "tp Player0 0.5 -60 0.5 0 5", "item replace entity Player0 hotbar.0 with fishing_rod[enchantments={lure:3}]");
        d.<NumberSetting>set("auto-fish", "Cast again after", s -> s.set(5.0));
        d.enable("auto-fish");
        d.until("the bobber", 60, () -> UnityClient.mc().player.fishing != null);
        d.game.waitTicks(30);
        d.shot("auto-fish");
        // With the best lure a bite takes 5 to 15 seconds at most. The catch flies over and is picked up.
        until(d, world, "two catches", 1200, me -> things(me) >= 2);
        that(caught(d) >= 2, "reeled in " + caught(d));
        // Nearly broken: what's out comes in, and that's it.
        commands(world, "item modify entity Player0 hotbar.0 {function:'minecraft:set_damage',damage:0.1}");
        d.until("the stop", 700, () -> "the rod is nearly broken".equals(unity().modules.get(AutoFish.class).halted()));
        d.game.waitTicks(60);
        that(d.ask(() -> UnityClient.mc().player.fishing == null), "still fishing with a rod that's nearly broken");
        that(ask(world, me -> me.getInventory().getItem(0).is(Items.FISHING_ROD)), "the rod is gone");
        // A new rod, but nowhere to put a fish.
        for (int i = 1; i < 36; i++) commands(world, "item replace entity Player0 " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with dirt 64");
        commands(world, "item replace entity Player0 hotbar.0 with fishing_rod");
        d.until("the stop with a full inventory", 60, () -> "your inventory is full".equals(unity().modules.get(AutoFish.class).halted()));
        commands(world, "item replace entity Player0 inventory.4 with air");
        d.until("casting again", 100, () -> UnityClient.mc().player.fishing != null);
        d.disable("auto-fish");
    }

    private static int caught(Driver d) {
        return d.ask(() -> unity().modules.get(AutoFish.class).caught());
    }

    /** Slots in use, without the rod. */
    private static int things(ServerPlayer me) {
        int n = 0;
        for (int i = 1; i < 36; i++) n += me.getInventory().getItem(i).getCount();
        return n;
    }

    // ---- Helpers ----

    private static void fresh(Driver d, TestSingleplayerContext world) {
        commands(world, "effect clear Player0", "clear Player0", "effect give Player0 instant_health 1 5", "effect give Player0 saturation 1 20", "tp Player0 0.5 -60 0.5 0 5");
        d.tell(() -> UnityClient.mc().player.getInventory().setSelectedSlot(0));
        d.game.waitTicks(5);
    }

    /** Down to this much hunger by the hunger effect, as in play, with no saturation left. */
    private static void hungry(Driver d, TestSingleplayerContext world, int level) {
        commands(world, "effect give Player0 hunger 60 255");
        until(d, world, "hunger", 1200, me -> me.getFoodData().getFoodLevel() <= level);
        commands(world, "effect clear Player0");
        world.getServer().runOnServer(s -> {
            ServerPlayer me = s.getPlayerList().getPlayerByName("Player0");
            me.getFoodData().setFoodLevel(level);
            me.getFoodData().setSaturation(0);
        });
        d.until("the client to know", 40, () -> UnityClient.mc().player.getFoodData().getFoodLevel() == level);
    }

    private static void hurt(Driver d, TestSingleplayerContext world, float health) {
        world.getServer().runOnServer(s -> {
            ServerPlayer me = s.getPlayerList().getPlayerByName("Player0");
            me.setAbsorptionAmount(0);
            me.setHealth(health);
        });
        d.until("the client to know", 40, () -> UnityClient.mc().player.getHealth() == health);
    }

    private static void settled(Driver d) {
        d.until("Auto Eat to be done", 60, () -> !unity().modules.get(AutoEat.class).busy());
        d.game.waitTicks(3);
    }

    private static int meals() {
        return unity().modules.get(AutoEat.class).meals();
    }

    private static int held(TestSingleplayerContext world) {
        return ask(world, me -> me.getInventory().getSelectedSlot());
    }

    private static int count(TestSingleplayerContext world, Item item) {
        return ask(world, me -> {
            int n = 0;
            for (int i = 0; i < me.getInventory().getContainerSize(); i++) {
                ItemStack stack = me.getInventory().getItem(i);
                if (stack.is(item)) n += stack.getCount();
            }
            return n;
        });
    }

    private static String name(Item item) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
    }

    private static <T> T ask(TestSingleplayerContext world, Function<ServerPlayer, T> question) {
        return world.getServer().computeOnServer(s -> question.apply(s.getPlayerList().getPlayerByName("Player0")));
    }

    private static void until(Driver d, TestSingleplayerContext world, String what, int ticks, Function<ServerPlayer, Boolean> question) {
        for (int i = 0; i < ticks; i++) {
            if (ask(world, question)) return;
            d.game.waitTick();
        }
        that(false, "didn't happen in " + ticks + " ticks: " + what);
    }

    private static void commands(TestSingleplayerContext world, String... all) {
        for (String c : all) world.getServer().runCommand(c);
    }
}

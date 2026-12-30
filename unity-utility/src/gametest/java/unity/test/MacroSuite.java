package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import unity.UnityClient;
import unity.modules.combat.AnchorMacro;
import unity.modules.combat.CrystalMacro;
import unity.setting.*;

/** Crystals, anchors and things thrown with one key, in a real fight with blocks and a zombie. */
@SuppressWarnings("UnstableApiUsage")
final class MacroSuite {
    private MacroSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamerule spawn_mobs false", "gamerule keep_inventory true", "difficulty normal", "time set noon", "kill @e[type=!player]");
            d.check("macro: crystals placed and hit while the button is held", () -> crystals(d, world));
            d.check("macro: no crystal is hit that would kill you", () -> careful(d, world));
            d.check("macro: puts obsidian down first", () -> obsidian(d, world));
            d.check("macro: anchors placed, charged and set off", () -> anchors(d, world));
            d.check("macro: crystals with its own key, on bare ground, with a sword in the hand", () -> bare(d, world));
            d.check("macro: hits the crystal although the crosshair is on the side of the obsidian", () -> side(d, world));
            d.check("macro: anchors with its own key", () -> keyed(d, world));
            d.check("macro: says what's in the way", () -> reasons(d, world));
            d.check("macro: throws with one key and comes back to the slot", () -> thrown(d, world));
            d.check("macro: says what a crystal would do", () -> says(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    /** Stands before a block of obsidian three away, looking at its top. */
    private static void stand(Driver d, TestSingleplayerContext world, String base) {
        run(world, "gamemode survival Player0", "clear Player0", "fill -8 -61 -8 8 -61 8 bedrock", "fill -8 -60 -8 8 -52 8 air", "kill @e[type=!player]", "effect clear Player0", "effect give Player0 instant_health 1 10 true",
            // A nook to stand in: every blast would throw you out of reach otherwise.
            "fill -1 -60 -1 1 -58 -1 bedrock", "fill -1 -60 0 -1 -58 0 bedrock", "fill 1 -60 0 1 -58 0 bedrock", "setblock 0 -58 0 bedrock",
            "setblock 0 -61 3 " + base, "tp Player0 0.5 -60 0.5 0 27");
        d.game.waitTicks(15);
    }

    private static void use(Driver d, boolean down) {
        if (down) d.game.getInput().holdKey(o -> o.keyUse);
        else d.game.getInput().releaseKey(o -> o.keyUse);
    }

    private static void crystals(Driver d, TestSingleplayerContext world) {
        stand(d, world, "obsidian");
        run(world, "item replace entity Player0 hotbar.0 with end_crystal 64", "effect give Player0 resistance 60 4 true");
        d.tell(() -> UnityClient.mc().player.getInventory().setSelectedSlot(0));
        d.enable("crystal-macro");
        d.game.waitTicks(5);
        int before = d.ask(() -> unity().modules.get(CrystalMacro.class).hits());
        use(d, true);
        d.game.waitTicks(20);
        d.shot("macro-crystal");
        d.game.waitTicks(80);
        use(d, false);
        d.game.waitTicks(5);
        int hits = d.ask(() -> unity().modules.get(CrystalMacro.class).hits()) - before, left = d.ask(() -> UnityClient.mc().player.getInventory().countItem(Items.END_CRYSTAL));
        LOG.info("MEASURE crystals in 5 seconds: {} hit, {} used", hits, 64 - left);
        that(hits >= 8 && 64 - left >= 8, hits + " hit, " + (64 - left) + " used");
        that(hits <= 34, hits + " in 100 ticks is more than was set");
        // Without the button nothing goes on.
        d.game.waitTicks(20);
        that(d.ask(() -> UnityClient.mc().player.getInventory().countItem(Items.END_CRYSTAL)) == left, "goes on without the button");
    }

    private static void careful(Driver d, TestSingleplayerContext world) {
        stand(d, world, "obsidian");
        run(world, "item replace entity Player0 hotbar.0 with end_crystal 64");
        d.game.waitTicks(5);
        int before = d.ask(() -> unity().modules.get(CrystalMacro.class).hits());
        use(d, true);
        d.game.waitTicks(40);
        use(d, false);
        that(d.ask(() -> unity().modules.get(CrystalMacro.class).hits()) == before, "hits a crystal that kills without armour");
        that(d.ask(() -> UnityClient.mc().player.isAlive() && UnityClient.mc().player.getHealth() >= 19), "got hurt");
        // With a totem in the other hand it's worth it.
        run(world, "item replace entity Player0 weapon.offhand with totem_of_undying");
        d.game.waitTicks(5);
        use(d, true);
        d.game.waitTicks(8);
        use(d, false);
        that(d.ask(() -> unity().modules.get(CrystalMacro.class).hits()) > before, "doesn't hit with a totem in the hand");
    }

    private static void obsidian(Driver d, TestSingleplayerContext world) {
        stand(d, world, "stone");
        run(world, "fill -8 -61 -8 8 -61 8 stone", "item replace entity Player0 hotbar.0 with end_crystal 64", "item replace entity Player0 hotbar.4 with obsidian 64", "effect give Player0 resistance 60 4 true");
        d.set("crystal-macro", "Lays obsidian", (BoolSetting b) -> b.set(true));
        d.game.waitTicks(5);
        int before = d.ask(() -> unity().modules.get(CrystalMacro.class).hits());
        use(d, true);
        d.game.waitTicks(4);
        // Up to its top edge, where the crystal will stand.
        d.tell(() -> UnityClient.mc().player.setXRot(15));
        d.game.waitTicks(40);
        use(d, false);
        d.game.waitTicks(3);
        that(d.ask(() -> UnityClient.mc().player.getInventory().countItem(Items.OBSIDIAN)) < 64, "no obsidian was put down");
        that(d.ask(() -> unity().modules.get(CrystalMacro.class).hits()) > before, "no crystal went off on it");
        that(d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()) == 0, "isn't back at the crystals");
        d.disable("crystal-macro");
    }

    private static void anchors(Driver d, TestSingleplayerContext world) {
        stand(d, world, "bedrock");
        run(world, "item replace entity Player0 hotbar.1 with respawn_anchor 64", "item replace entity Player0 hotbar.5 with glowstone 64", "effect give Player0 resistance 60 4 true");
        d.tell(() -> UnityClient.mc().player.getInventory().setSelectedSlot(1));
        d.enable("anchor-macro");
        d.game.waitTicks(5);
        use(d, true);
        d.game.waitTicks(100);
        d.shot("macro-anchor");
        use(d, false);
        d.game.waitTicks(3);
        int blown = d.ask(() -> unity().modules.get(AnchorMacro.class).blown()), left = d.ask(() -> UnityClient.mc().player.getInventory().countItem(Items.RESPAWN_ANCHOR)), glow = d.ask(() -> UnityClient.mc().player.getInventory().countItem(Items.GLOWSTONE));
        LOG.info("MEASURE anchors in 5 seconds: {} set off, {} used, {} glowstone", blown, 64 - left, 64 - glow);
        that(blown >= 5 && 64 - left >= 5, blown + " set off, " + (64 - left) + " used");
        that(64 - glow <= 64 - left + 1, (64 - glow) + " glowstone for " + (64 - left) + " anchors");
        that(d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()) == 1, "isn't back at the anchors");
        // In the Nether an anchor is only a bed.
        run(world, "execute in minecraft:the_nether run fill -8 99 -8 8 99 8 bedrock", "execute in minecraft:the_nether run fill -8 100 -8 8 106 8 air", "execute in minecraft:the_nether run tp Player0 0.5 100 0.5 0 27");
        d.until("the Nether", 4000, () -> UnityClient.mc().level.dimension() == Level.NETHER && UnityClient.mc().screen == null);
        d.game.waitTicks(40);
        use(d, true);
        d.game.waitTicks(30);
        use(d, false);
        that(d.ask(() -> unity().modules.get(AnchorMacro.class).blown()) == blown, "sets anchors off in the Nether");
        d.disable("anchor-macro");
        run(world, "execute in minecraft:overworld run tp Player0 0.5 -60 0.5 0 27");
        d.until("the Overworld", 4000, () -> UnityClient.mc().level.dimension() == Level.OVERWORLD && UnityClient.mc().screen == null);
        d.game.waitTicks(40);
    }

    private static final int KEY = org.lwjgl.glfw.GLFW.GLFW_KEY_V;

    /** The open ground of a fight, in the armour of one. */
    private static void open(Driver d, TestSingleplayerContext world, String... items) {
        run(world, "gamemode survival Player0", "clear Player0", "fill -8 -62 -8 8 -61 8 stone", "fill -8 -60 -8 8 -52 8 air", "kill @e[type=!player]", "effect clear Player0", "effect give Player0 instant_health 1 10 true",
            "item replace entity Player0 armor.head with netherite_helmet[enchantments={blast_protection:4}]", "item replace entity Player0 armor.chest with netherite_chestplate[enchantments={protection:4}]",
            "item replace entity Player0 armor.legs with netherite_leggings[enchantments={blast_protection:4}]", "item replace entity Player0 armor.feet with netherite_boots[enchantments={protection:4}]",
            "attribute Player0 knockback_resistance base set 1", "attribute Player0 explosion_knockback_resistance base set 1", "effect give Player0 regeneration 60 4 true", "tp Player0 0.5 -60 0.5 0 35");
        run(world, items);
        d.tell(() -> UnityClient.mc().player.getInventory().setSelectedSlot(0));
        d.game.waitTicks(15);
    }

    private static int count(Driver d, net.minecraft.world.item.Item what) {
        return d.ask(() -> UnityClient.mc().player.getInventory().countItem(what));
    }

    private static void bare(Driver d, TestSingleplayerContext world) {
        open(d, world, "item replace entity Player0 hotbar.0 with diamond_sword", "item replace entity Player0 hotbar.3 with end_crystal 64", "item replace entity Player0 hotbar.4 with obsidian 64");
        d.enable("crystal-macro");
        d.set("crystal-macro", "Key", (KeySetting k) -> k.set(KEY));
        int before = d.ask(() -> unity().modules.get(CrystalMacro.class).hits());
        d.game.getInput().holdKey(KEY);
        d.game.waitTicks(30);
        d.shot("macro-bare");
        d.game.waitTicks(70);
        d.game.getInput().releaseKey(KEY);
        d.game.waitTicks(4);
        int hits = d.ask(() -> unity().modules.get(CrystalMacro.class).hits()) - before;
        LOG.info("MEASURE own key on bare ground, 5 seconds: {} hit, {} crystals and {} obsidian used, health {}", hits, 64 - count(d, Items.END_CRYSTAL), 64 - count(d, Items.OBSIDIAN), d.ask(() -> UnityClient.mc().player.getHealth()));
        that(hits >= 8, hits + " hit");
        that(64 - count(d, Items.OBSIDIAN) <= 3, (64 - count(d, Items.OBSIDIAN)) + " obsidian used");
        that(d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()) == 0, "isn't back at the sword");
    }

    private static void side(Driver d, TestSingleplayerContext world) {
        open(d, world, "setblock 0 -60 3 obsidian", "item replace entity Player0 hotbar.0 with end_crystal 64", "tp Player0 0.5 -60 0.5 0 27");
        that(d.ask(() -> UnityClient.mc().hitResult instanceof net.minecraft.world.phys.BlockHitResult b && b.getDirection() == net.minecraft.core.Direction.NORTH), "the crosshair isn't on the side");
        int before = d.ask(() -> unity().modules.get(CrystalMacro.class).hits());
        use(d, true);
        d.game.waitTicks(60);
        use(d, false);
        int hits = d.ask(() -> unity().modules.get(CrystalMacro.class).hits()) - before;
        LOG.info("MEASURE crosshair on the side, 3 seconds: {} hit", hits);
        that(hits >= 4, hits + " hit");
        // Without the help it says what to do.
        open(d, world, "setblock 0 -60 3 obsidian", "item replace entity Player0 hotbar.0 with end_crystal 64", "tp Player0 0.5 -60 0.5 0 27");
        d.set("crystal-macro", "Aims for you", (BoolSetting b) -> b.set(false));
        use(d, true);
        d.game.waitTicks(15);
        same("look at the crystal", d.ask(() -> unity().modules.get(CrystalMacro.class).why()), "why nothing goes on");
        use(d, false);
        d.set("crystal-macro", "Aims for you", (BoolSetting b) -> b.set(true));
        d.game.waitTicks(3);
    }

    private static void keyed(Driver d, TestSingleplayerContext world) {
        d.disable("crystal-macro");
        open(d, world, "fill -8 -62 -8 8 -61 8 bedrock", "item replace entity Player0 hotbar.0 with diamond_sword", "item replace entity Player0 hotbar.3 with respawn_anchor 64", "item replace entity Player0 hotbar.4 with glowstone 64");
        d.enable("anchor-macro");
        d.set("anchor-macro", "Key", (KeySetting k) -> k.set(KEY));
        int before = d.ask(() -> unity().modules.get(AnchorMacro.class).blown());
        d.game.getInput().holdKey(KEY);
        d.game.waitTicks(100);
        d.game.getInput().releaseKey(KEY);
        d.game.waitTicks(6);
        int blown = d.ask(() -> unity().modules.get(AnchorMacro.class).blown()) - before, used = 64 - count(d, Items.RESPAWN_ANCHOR), glow = 64 - count(d, Items.GLOWSTONE);
        LOG.info("MEASURE anchors by key, 5 seconds: {} set off, {} used, {} glowstone", blown, used, glow);
        that(blown >= 5, blown + " set off");
        that(used - blown <= 1 && glow <= used, used + " used and " + glow + " glowstone for " + blown);
        that(d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()) == 0, "isn't back at the sword");
    }

    private static String held(Driver d, Class<? extends unity.modules.Module> module) {
        d.game.waitTicks(3);
        d.game.getInput().holdKey(KEY);
        d.game.waitTicks(20);
        String why = d.ask(() -> unity().modules.get(module) instanceof CrystalMacro c ? c.why() : ((AnchorMacro) unity().modules.get(module)).why());
        d.shot("macro-why");
        d.game.getInput().releaseKey(KEY);
        d.game.waitTicks(3);
        return why;
    }

    private static void reasons(Driver d, TestSingleplayerContext world) {
        open(d, world, "item replace entity Player0 hotbar.3 with respawn_anchor 64");
        same("no glowstone in your hotbar", held(d, AnchorMacro.class), "without glowstone");
        d.disable("anchor-macro");
        open(d, world, "item replace entity Player0 hotbar.0 with diamond_sword");
        d.enable("crystal-macro");
        same("no crystals in your hotbar", held(d, CrystalMacro.class), "without crystals");
        run(world, "item replace entity Player0 hotbar.3 with end_crystal 64");
        same("look at obsidian, or put some in your hotbar", held(d, CrystalMacro.class), "without obsidian");
        run(world, "setblock 0 -61 1 obsidian", "tp Player0 0.5 -60 0.9 0 60", "clear Player0 netherite_helmet", "clear Player0 netherite_chestplate", "clear Player0 netherite_leggings", "clear Player0 netherite_boots", "setblock 0 -61 3 obsidian", "tp Player0 0.5 -60 0.5 0 27");
        String deadly = held(d, CrystalMacro.class);
        that(deadly != null && deadly.contains("would kill you"), "without armour: " + deadly);
        d.disable("crystal-macro");
        d.tell(() -> {
            unity().modules.byId("crystal-macro").resetSettings();
            unity().modules.byId("anchor-macro").resetSettings();
        });
    }

    private static void thrown(Driver d, TestSingleplayerContext world) {
        stand(d, world, "bedrock");
        run(world, "item replace entity Player0 hotbar.3 with diamond_sword", "item replace entity Player0 hotbar.6 with ender_pearl 16", "item replace entity Player0 hotbar.7 with wind_charge 16", "tp Player0 0.5 -60 0.5 0 -20");
        d.tell(() -> UnityClient.mc().player.getInventory().setSelectedSlot(3));
        d.enable("quick-throw");
        d.set("quick-throw", "Pearl key", (KeySetting k) -> k.set(org.lwjgl.glfw.GLFW.GLFW_KEY_V));
        d.game.waitTicks(5);
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_V);
        d.game.waitTicks(12);
        that(d.ask(() -> UnityClient.mc().player.getInventory().countItem(Items.ENDER_PEARL)) == 15, "no pearl was thrown");
        that(d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()) == 3, "isn't back at the sword");
        d.disable("quick-throw");
    }

    /** Held against what a crystal really takes from a zombie and from you. */
    private static void says(Driver d, TestSingleplayerContext world) {
        stand(d, world, "obsidian");
        run(world, "item replace entity Player0 hotbar.0 with end_crystal 64", "item replace entity Player0 armor.chest with diamond_chestplate[enchantments={protection:4}]", "item replace entity Player0 armor.legs with netherite_leggings[enchantments={blast_protection:3}]",
            "attribute Player0 max_health base set 200", "effect give Player0 instant_health 1 10 true", "summon husk 0.5 -60 6.5 {NoAI:1b,Tags:[\"it\"],equipment:{},attributes:[{id:\"max_health\",base:200}],Health:200f}");
        d.tell(() -> UnityClient.mc().player.getInventory().setSelectedSlot(0));
        d.enable("blast-damage");
        d.set("blast-damage", "Mobs too", (BoolSetting b) -> b.set(true));
        d.game.waitTicks(30);
        d.shot("macro-blast-damage");
        net.minecraft.world.phys.Vec3 at = unity.utils.Blast.crystalOn(new net.minecraft.core.BlockPos(0, -61, 3));
        float mine = d.ask(() -> unity.utils.Blast.damage(at, unity.utils.Blast.CRYSTAL, UnityClient.mc().player));
        float theirs = d.ask(() -> unity.utils.Blast.damage(at, unity.utils.Blast.CRYSTAL, UnityClient.mc().level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class, new net.minecraft.world.phys.AABB(-8, -62, -8, 8, -50, 12)).getFirst()));
        float[] before = health(world);
        run(world, "summon end_crystal 0.5 -60 3.5 {ShowBottom:0b}");
        d.game.waitTicks(3);
        d.game.getInput().pressKey(o -> o.keyAttack);
        d.game.waitTicks(4);
        float[] after = health(world);
        LOG.info("MEASURE a crystal takes {} from you, {} from a husk; said {} and {}", before[0] - after[0], before[1] - after[1], mine, theirs);
        run(world, "attribute Player0 max_health base reset");
        that(before[0] - after[0] > 1 && Math.abs(before[0] - after[0] - mine) < 1 && Math.abs(before[1] - after[1] - theirs) < 1.5, "said " + mine + " and " + theirs + ", took " + (before[0] - after[0]) + " and " + (before[1] - after[1]));
        d.disable("blast-damage");
    }

    private static float[] health(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(s -> {
            var husks = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class, new net.minecraft.world.phys.AABB(-8, -62, -8, 8, -50, 12));
            return new float[] {s.getPlayerList().getPlayers().getFirst().getHealth(), husks.isEmpty() ? 0 : husks.getFirst().getHealth()};
        });
    }
}

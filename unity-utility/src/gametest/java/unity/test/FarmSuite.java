package unity.test;

import static unity.test.Driver.*;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.craft.Shell;
import unity.modules.player.AutoRockets;
import unity.modules.player.Encase;
import unity.modules.render.FarmBoost;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** Rockets made by themselves, a shell built around something, and big farms that don't slow the game down. */
@SuppressWarnings("UnstableApiUsage")
final class FarmSuite {
    private static final String ROCKETS = "auto-rockets", ENCASE = "encase";

    private FarmSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            // It would sort or refill what this is about.
            d.disable("auto-totem", "replenish", "auto-sort");
            d.check("rockets: from cane in the ground and gunpowder in a chest", () -> all(d, world));
            d.check("rockets: with its own crafting table, and three gunpowder each", () -> table(d, world));
            d.check("rockets: says what's missing", () -> missing(d, world));
            d.check("encase: a box around a spawner", () -> box(d, world));
            d.check("encase: a room for a mob farm, with a way in", () -> room(d, world));
            d.check("boost: a crowd is drawn in part, and all of it is still there", () -> crowd(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static LocalPlayer me() {
        return UnityClient.mc().player;
    }

    private static int count(TestSingleplayerContext world, Item item) {
        return world.getServer().computeOnServer(s -> {
            var inventory = s.getPlayerList().getPlayerByName("Player0").getInventory();
            int n = 0;
            for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i).is(item)) n += inventory.getItem(i).getCount();
            return n;
        });
    }

    private static String said(Driver d) {
        return d.ask(() -> unity().modules.get(AutoRockets.class).said());
    }

    /** Runs it until it's done with it, and writes down what it's at. */
    private static void work(Driver d, int seconds, String shots) {
        d.enable(ROCKETS);
        String last = "";
        for (int i = 0; i < seconds * 4 && d.on(ROCKETS); i++) {
            d.game.waitTicks(5);
            String now = d.ask(() -> d.module(ROCKETS).status());
            if (now != null && !now.equals(last)) {
                LOG.info("rockets: {} at {}", now, d.ask(() -> me().blockPosition().toShortString()));
                d.shot("rockets-" + shots + "-" + now.replace(' ', '-').replace("'", ""));
            }
            last = now == null ? "" : now;
        }
        that(!d.on(ROCKETS), "it's still " + last + " after " + seconds + " s");
        d.game.waitTicks(10);
    }

    private static void all(Driver d, TestSingleplayerContext world) {
        run(world, "difficulty peaceful", "gamerule random_tick_speed 0", "gamemode survival Player0", "clear Player0", "tp Player0 0.5 -60 0.5 0 5",
            // A strip of cane beside water, a wall in between, a double chest with gunpowder and other things, and a table.
            "fill 10 -61 -6 10 -61 6 water", "fill 11 -61 -6 11 -61 6 sand", "fill 11 -60 -6 11 -58 6 sugar_cane", "fill 6 -60 -2 6 -58 3 stone",
            "setblock -8 -60 4 chest[facing=east,type=left]", "setblock -8 -60 5 chest[facing=east,type=right]", "setblock 3 -60 -7 crafting_table", "setblock -5 -60 -5 barrel");
        world.getServer().runOnServer(s -> {
            var chest = (net.minecraft.world.Container) s.overworld().getBlockEntity(new net.minecraft.core.BlockPos(-8, -60, 5));
            chest.setItem(3, new net.minecraft.world.item.ItemStack(Items.GUNPOWDER, 40));
            chest.setItem(4, new net.minecraft.world.item.ItemStack(Items.BONE, 12));
            chest.setItem(9, new net.minecraft.world.item.ItemStack(Items.GUNPOWDER, 20));
        });
        d.game.waitTicks(20);
        d.tell(() -> d.module(ROCKETS).resetSettings());
        long began = System.nanoTime();
        work(d, 150, "all");
        int rockets = count(world, Items.FIREWORK_ROCKET);
        LOG.info("RESULT rockets: {} in {} s, {} gunpowder, {} paper and {} cane left; said {}", rockets, (System.nanoTime() - began) / 1_000_000_000, count(world, Items.GUNPOWDER), count(world, Items.PAPER), count(world, Items.SUGAR_CANE), said(d));
        that(rockets >= 64 && rockets <= 66, rockets + " rockets, and it said " + said(d));
        same(0, count(world, Items.BONE), "bones taken along");
        int roots = world.getServer().computeOnServer(s -> {
            int n = 0;
            for (int z = -6; z <= 6; z++) if (s.overworld().getBlockState(new net.minecraft.core.BlockPos(11, -60, z)).is(net.minecraft.world.level.block.Blocks.SUGAR_CANE)) n++;
            return n;
        });
        same(13, roots, "roots of the cane still there");
        that(d.ask(() -> UnityClient.mc().screen == null), "a window is still open");
        // It has enough: nothing happens a second time.
        d.enable(ROCKETS);
        d.until("it says it's enough", 60, () -> !d.module(ROCKETS).isEnabled());
        same(rockets, count(world, Items.FIREWORK_ROCKET), "rockets afterwards");
    }

    private static void table(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 200.5 -60 200.5 0 5", "clear Player0", "give Player0 gunpowder 64", "give Player0 oak_planks 7", "give Player0 sugar_cane 9", "item replace entity Player0 hotbar.8 with diamond_sword");
        d.game.waitTicks(40);
        d.<NumberSetting>set(ROCKETS, "Rockets", s -> s.set(27.0));
        d.<NumberSetting>set(ROCKETS, "Gunpowder in each", s -> s.set(3.0));
        work(d, 60, "table");
        same(27, count(world, Items.FIREWORK_ROCKET), "rockets");
        same(64 - 27, count(world, Items.GUNPOWDER), "gunpowder left");
        same(1, count(world, Items.CRAFTING_TABLE), "crafting tables taken along again");
        same(3, count(world, Items.OAK_PLANKS), "planks left");
        int burn = world.getServer().computeOnServer(s -> {
            var inventory = s.getPlayerList().getPlayerByName("Player0").getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i).is(Items.FIREWORK_ROCKET)) return inventory.getItem(i).get(net.minecraft.core.component.DataComponents.FIREWORKS).flightDuration();
            return 0;
        });
        same(3, burn, "how long they burn");
    }

    private static void missing(Driver d, TestSingleplayerContext world) {
        run(world, "clear Player0", "give Player0 paper 30");
        d.tell(() -> d.module(ROCKETS).resetSettings());
        d.game.waitTicks(10);
        work(d, 30, "missing");
        same("Gunpowder is missing", said(d), "what it said");
        run(world, "clear Player0", "give Player0 gunpowder 30");
        d.<BoolSetting>set(ROCKETS, "Take from chests", s -> s.set(false));
        d.game.waitTicks(10);
        work(d, 30, "missing");
        same("Paper is missing", said(d), "what it said without paper");
    }

    // ------------------------------------------------------------ building around something

    private static int missing(TestSingleplayerContext world, java.util.List<BlockPos> where, net.minecraft.world.level.block.Block what) {
        return world.getServer().computeOnServer(s -> (int) where.stream().filter(p -> !s.overworld().getBlockState(p).is(what)).count());
    }

    private static void build(Driver d, int seconds, String name) {
        long began = System.nanoTime();
        d.enable(ENCASE);
        for (int i = 0; i < seconds && d.on(ENCASE); i++) {
            d.game.waitTicks(20);
            if (i == 4 || i == 25) d.shot("encase-" + name + "-" + i);
            if (i % 3 == 0) LOG.info("encase: {}, at {}, {}", d.ask(() -> d.module(ENCASE).status()), d.ask(() -> me().position().toString()), d.ask(() -> unity.travel.Travel.get().state() + " " + unity.travel.Travel.get().reason() + " to " + unity.travel.Travel.get().target() + " missing " + unity().modules.get(Encase.class).left().stream().limit(8).map(BlockPos::toShortString).toList()));
        }
        LOG.info("RESULT encase {}: {} s, said {}, {} still missing", name, (System.nanoTime() - began) / 1_000_000_000, d.ask(() -> unity().modules.get(Encase.class).said()), d.ask(() -> unity().modules.get(Encase.class).left().size()));
    }

    private static void box(Driver d, TestSingleplayerContext world) {
        // Nothing can be placed in land the server hasn't loaded.
        run(world, "clear Player0", "gamemode survival Player0", "tp Player0 400.5 -60 400.5 0 22");
        d.game.waitTicks(40);
        run(world, "fill 396 -60 396 404 -56 404 air", "setblock 400 -60 403 spawner", "give Player0 cobblestone 64");
        d.until("the spawner", 100, () -> UnityClient.mc().level.getBlockState(new BlockPos(400, -60, 403)).is(net.minecraft.world.level.block.Blocks.SPAWNER));
        d.tell(() -> d.module(ENCASE).resetSettings());
        build(d, 60, "box");
        BlockPos middle = new BlockPos(400, -60, 403);
        // The bottom layer is the ground already.
        java.util.List<BlockPos> shell = Shell.around(middle, Shell.Shape.BOX, 0, 0, 0, null).stream().filter(p -> p.getY() > -61).toList();
        d.shot("encase-box");
        same("Built", d.ask(() -> unity().modules.get(Encase.class).said()), "what it said");
        same(0, missing(world, shell, net.minecraft.world.level.block.Blocks.COBBLESTONE), "blocks missing");
        same(64 - shell.size(), count(world, Items.COBBLESTONE), "cobblestone left");
    }

    private static void room(Driver d, TestSingleplayerContext world) {
        run(world, "clear Player0", "tp Player0 600.5 -60 604.5 180 5");
        d.game.waitTicks(40);
        run(world, "fill 590 -60 590 612 -52 612 air", "setblock 600 -59 600 spawner", "give Player0 cobblestone 256");
        d.until("the spawner", 100, () -> UnityClient.mc().level.getBlockState(new BlockPos(600, -59, 600)).is(net.minecraft.world.level.block.Blocks.SPAWNER));
        d.<ModeSetting<Shell.Shape>>set(ENCASE, "Shape", s -> s.set(Shell.Shape.ROOM));
        d.<NumberSetting>set(ENCASE, "Space to each side", s -> s.set(3.0));
        d.<NumberSetting>set(ENCASE, "Space below", s -> s.set(1.0));
        d.<NumberSetting>set(ENCASE, "Pause", s -> s.set(2.0));
        build(d, 240, "room");
        java.util.List<BlockPos> shell = Shell.around(new BlockPos(600, -59, 600), Shell.Shape.ROOM, 3, 1, 1, net.minecraft.core.Direction.SOUTH).stream().filter(p -> p.getY() > -61).toList();
        d.shot("encase-room");
        int missing = missing(world, shell, net.minecraft.world.level.block.Blocks.COBBLESTONE);
        LOG.info("RESULT encase room: {} of {} missing", missing, shell.size());
        run(world, "tp Player0 610.5 -52 610.5 135 35", "gamemode spectator Player0");
        d.game.waitTicks(20);
        d.shot("encase-room-outside");
        run(world, "gamemode survival Player0");
        same(0, missing, "blocks missing");
        int around = world.getServer().computeOnServer(s -> (int) BlockPos.betweenClosedStream(588, -60, 588, 612, -50, 612).filter(p -> s.overworld().getBlockState(p).is(net.minecraft.world.level.block.Blocks.COBBLESTONE) && !shell.contains(p)).count());
        same(0, around, "blocks left standing around it");
        that(world.getServer().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(600, -60, 604)).isAir() && s.overworld().getBlockState(new BlockPos(600, -59, 604)).isAir()), "there's no way in");
        d.tell(() -> d.module(ENCASE).resetSettings());
    }

    // ------------------------------------------------------------ farms

    private static void crowd(Driver d, TestSingleplayerContext world) {
        run(world, "difficulty normal", "time set midnight", "gamemode creative Player0", "tp Player0 800.5 -52 790.5 0 35", "fill 794 -60 794 806 -57 806 glass outline");
        for (int i = 0; i < 400; i++) run(world, "summon zombie " + (796 + i % 9) + ".5 -59 " + (796 + i / 9 % 9) + ".5 {NoAI:1b,Silent:1b,PersistenceRequired:1b}");
        run(world, "summon zombie 800.5 -55 793.5 {NoAI:1b,NoGravity:1b,Silent:1b,CustomName:\"Bob\"}");
        d.game.waitTicks(100);
        FarmBoost boost = d.ask(() -> unity().modules.get(FarmBoost.class));
        d.disable("farm-boost");
        d.game.waitTicks(20);
        double without = DownSuite.frames(d);
        d.shot("farm-without");
        d.enable("farm-boost");
        d.game.waitTicks(20);
        double with = DownSuite.frames(d);
        d.shot("farm-with");
        int hidden = d.ask(boost::hidden), there = d.ask(() -> { int n = 0; for (var e : UnityClient.mc().level.entitiesForRendering()) if (e.getType() == net.minecraft.world.entity.EntityType.ZOMBIE) n++; return n; });
        LOG.info("RESULT farm boost: {} of {} zombies left out, {} frames a second with it and {} without", hidden, there, String.format("%.1f", with), String.format("%.1f", without));
        that(there >= 390, "only " + there + " zombies are there");
        that(hidden >= there - 80 && hidden < there - 15, hidden + " of " + there + " are left out");
        that(with > without * 1.15, "it changes too little: " + without + " and " + with);
        // Bob has a name.
        that(d.ask(() -> { for (var e : UnityClient.mc().level.entitiesForRendering()) if (e.hasCustomName() && boost.hides(e)) return false; return true; }), "one with a name is left out");
        // What they drop is a crowd of its own.
        run(world, "gamerule mob_drops false", "kill @e[type=zombie]", "difficulty peaceful", "kill @e[type=item]");
        d.until("nothing left out", 200, () -> boost.hidden() == 0);
    }
}

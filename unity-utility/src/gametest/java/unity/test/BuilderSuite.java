package unity.test;

import static unity.test.Driver.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import unity.UnityClient;
import unity.builder.Bill;
import unity.builder.Builder;
import unity.builder.Library;
import unity.builder.Match;
import unity.builder.Piece;
import unity.builder.Site;
import unity.modules.player.BaseBuilder;

/** Whole designs built in survival, in a real world, with nothing but the keys. The server's blocks are what counts. */
@SuppressWarnings("UnstableApiUsage")
final class BuilderSuite {
    private static final String ID = "base-builder";
    /** So many ticks a second. */
    private static final int SECOND = 20;

    private BuilderSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            // They'd use the inventory, too.
            d.disable("auto-totem", "replenish", "auto-sort", "auto-eat", "auto-armor");
            world.getServer().runCommand("gamerule spawn_mobs false");
            world.getServer().runCommand("difficulty peaceful");
            world.getServer().runCommand("time set noon");
            d.check("builder: the page", () -> page(d, world));
            d.check("builder: a hut, from the ground to the roof", () -> starter(d, world, "Starter hut", 400, 0, 5, 420));
            d.check("builder: repairs the ridge of a roof", () -> repair(d, world, "Starter hut", 300, i -> i.getY() >= 6));
            d.check("builder: repairs the top of a tower", () -> repair(d, world, "Watchtower", 350, i -> i.getY() >= 10));
            // From inside, the edge of the roof can't be seen over the walls.
            d.check("builder: shut in below its own roof", () -> repair(d, world, "Bunker", 250, i -> i.getY() == 5 && (i.getX() % 8 == 0 || i.getZ() % 8 == 0 || i.getX() == 1 && i.getZ() == 4) || i.equals(new BlockPos(8, 4, 0)), new BlockPos(3, 1, 4)));
            d.check("builder: goes on after blocks were missing", () -> missing(d, world));
            d.check("builder: a storage room, turned", () -> starter(d, world, "Storage room", 600, 1, 10, 500));
            d.check("builder: a bunker, closed all around", () -> starter(d, world, "Bunker", 700, 0, 10, 600));
            d.check("builder: a tower far above the ground", () -> starter(d, world, "Watchtower", 800, 2, 10, 700));
            d.check("builder: a closed box, and it gets out again", () -> box(d, world));
            d.check("builder: clears what's in the way", () -> clears(d, world));
            String real = System.getenv("UNITY_DESIGNS");
            if (real != null) {
                int at = 1200;
                for (String name : System.getenv("UNITY_DESIGN_NAMES").split(",")) {
                    int x = at += 100;
                    d.check("builder: real file " + name, () -> file(d, world, Path.of(real), name, x));
                }
            }
        }
        d.check("builder: remembers a build, and goes on with it", () -> returns(d));
    }

    /** Leaves in the middle of it, comes back, and has it go on. */
    private static void returns(Driver d) {
        net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave save;
        int[] before = new int[1];
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            save = world.getWorldSave();
            clean(d, world, 20);
            choose(d, "starter:Starter hut");
            d.tell(() -> {
                module().speed.set(10.0);
                module().turn();
                module().place(new BlockPos(20, -60, 0));
            });
            for (Bill.Line l : bill(d)) give(world, l.item(), l.need());
            d.game.waitTicks(10);
            d.tell(() -> module().start());
            d.until("some of it standing", 1200, () -> builder().progress().done() >= 20);
            before[0] = d.ask(() -> builder().progress().done());
        }
        try (TestSingleplayerContext world = save.open()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.until("the build back", 400, () -> builder().site() != null && builder().progress().done() >= before[0]);
            LOG.info("MEASURE builder came back: {} before, {} now, {}, turned {}", before[0], d.ask(() -> builder().progress().done()), d.ask(() -> builder().state()), d.ask(() -> builder().site().turns));
            same(Builder.State.PAUSED, d.ask(() -> builder().state()), "it doesn't begin by itself");
            same(1, d.ask(() -> builder().site().turns), "how it's turned");
            d.tell(() -> module().start());
            d.until("more of it standing", 1200, () -> builder().progress().done() >= before[0] + 20);
            d.disable(ID);
        }
    }

    private static BaseBuilder module() {
        return unity().modules.get(BaseBuilder.class);
    }

    private static Builder builder() {
        return module().builder;
    }

    private static void command(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    /** An empty place on flat ground, with you beside it. */
    private static void clean(Driver d, TestSingleplayerContext world, int x) {
        d.disable(ID);
        command(world, "clear Player0", "gamemode survival Player0", "tp Player0 " + (x - 3) + ".5 -60 -3.5 0 10");
        d.game.waitTicks(60);
        command(world, "effect give Player0 minecraft:saturation infinite 1 true", "kill @e[type=item]");
        d.tell(() -> d.module(ID).resetSettings());
    }

    private static void choose(Driver d, String key) {
        d.enable(ID);
        d.game.waitTicks(3);
        d.tell(() -> {
            if (UnityClient.mc().screen != null) UnityClient.mc().screen.onClose();
            module().choose(key);
        });
        d.until("the design", 200, () -> module().design() != null || module().problem() != null);
        that(d.ask(() -> module().problem()) == null, "the design: " + d.ask(() -> module().problem()));
    }

    private static List<Bill.Line> bill(Driver d) {
        return d.ask(() -> Bill.of(builder().site(), i -> false, item -> 0));
    }

    private static void give(TestSingleplayerContext world, Item item, int n) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        for (int left = n; left > 0; left -= 64) command(world, "give Player0 " + id + " " + Math.min(64, left));
    }

    /** What isn't as the design wants it, as the server sees it. */
    private static List<String> wrong(Driver d, TestSingleplayerContext world) {
        Site site = d.ask(() -> builder().site());
        return world.getServer().computeOnServer(s -> {
            List<String> out = new ArrayList<>();
            for (int i = 0; i < site.size(); i++) {
                Piece p = site.piece(i);
                BlockState there = s.overworld().getBlockState(site.pos(i));
                if (p.placed() ? Match.of(there, p.want()) != Match.SAME : p.kind() == Piece.Kind.AIR && !there.canBeReplaced()) out.add(site.pos(i).toShortString() + " wants " + p.want() + " has " + there);
            }
            return out;
        });
    }

    /** Lets it build until it's through or says why not. */
    private static void build(Driver d, String name, int seconds) {
        long began = System.nanoTime();
        d.tell(() -> module().start());
        String last = "";
        int same = 0, second = 0;
        java.util.Map<String, Integer> spent = new java.util.TreeMap<>();
        for (; second < seconds; second++) {
            for (int t = 0; t < SECOND / 2; t++) {
                d.game.waitTicks(2);
                spent.merge(d.ask(() -> builder().doing().replaceAll("(Placing|Going up|Taking out|Out of).*", "$1")), 1, Integer::sum);
            }
            String now = d.ask(() -> builder().progress().done() + "/" + builder().progress().all() + ", " + builder().state() + ": " + builder().doing() + ", at " + UnityClient.mc().player.blockPosition().toShortString() + ", next " + builder().next() + ", helpers " + builder().helpers().size() + ", failed " + builder().failures());
            if (second % 5 == 0) LOG.info("builder {} {} s: {}", name, second, now);
            if (second == 12 || second == 40 || second == 90) d.shot("builder-" + name + "-" + second);
            if (d.ask(() -> builder().state()) != Builder.State.BUILDING) break;
            String at = now.split(",")[0] + now.substring(now.indexOf("at "), now.indexOf(", next"));
            same = at.equals(last) ? same + 1 : 0;
            last = at;
            if (same > 45) break;
        }
        LOG.info("RESULT builder {}: {} s in the game, {} s real, {} of {}, {} clicks, {} failed, {}, {}", name, second, (System.nanoTime() - began) / 1_000_000_000, d.ask(() -> builder().progress().done()), d.ask(() -> builder().progress().all()), d.ask(() -> builder().placed()), d.ask(() -> builder().failures()), d.ask(() -> builder().state()), d.ask(() -> builder().doing()));
        LOG.info("RESULT builder {} spent, in tenths of a second: {}", name, spent);
    }

    private static void show(Driver d, TestSingleplayerContext world, String name, int x) {
        Site s = d.ask(() -> builder().site());
        d.disable(ID);
        command(world, "gamemode spectator Player0", "tp Player0 " + (x - s.wide * 0.5 - 2) + " " + (-60 + s.high + 2) + " " + (-s.deep * 0.4 - 4) + " facing " + (x + s.wide / 2.0) + " " + (-60 + s.high / 2.5) + " " + s.deep / 2.0);
        d.game.waitTicks(30);
        d.shot("builder-" + name + "-done");
    }

    private static void starter(Driver d, TestSingleplayerContext world, String name, int x, int turns, double speed, int seconds) {
        clean(d, world, x);
        choose(d, "starter:" + name);
        d.tell(() -> {
            module().speed.set(speed);
            for (int i = module().turns(); (i & 3) != turns; i++) module().turn();
            module().place(new BlockPos(x, -60, 0));
        });
        for (Bill.Line l : bill(d)) give(world, l.item(), l.need());
        command(world, "give Player0 dirt 40", "give Player0 iron_shovel", "give Player0 iron_pickaxe");
        d.game.waitTicks(10);
        build(d, name.replace(' ', '-'), seconds);
        List<String> wrong = wrong(d, world);
        LOG.info("builder {}: {} wrong: {}", name, wrong.size(), wrong.stream().limit(12).toList());
        int stands = d.ask(() -> builder().helpers().size());
        String state = d.ask(() -> builder().state() + ": " + builder().doing());
        show(d, world, name.replace(' ', '-'), x);
        same(0, wrong.size(), "blocks that aren't right on the server");
        same(0, stands, "helper blocks left");
        that(state.startsWith("DONE"), "it said " + state);
    }

    /** What you see before, while and after it builds. */
    private static void page(Driver d, TestSingleplayerContext world) {
        clean(d, world, 200);
        d.enable(ID);
        d.game.waitTicks(10);
        that(d.ask(() -> UnityClient.mc().screen instanceof unity.gui.clickgui.UnityScreen), "no page opened");
        d.shot("builder-page-0");
        for (var e : d.ask(Library::all)) {
            d.tell(() -> module().choose(e.key()));
            d.game.waitTicks(25);
            d.shot("builder-page-" + e.name().replace(' ', '-'));
        }
        d.tell(() -> {
            module().choose("starter:Starter hut");
            module().place(new BlockPos(200, -60, 0));
        });
        for (Bill.Line l : bill(d)) if (l.need() > 5) give(world, l.item(), l.need());
        Site site = d.ask(() -> builder().site());
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < site.size() * 2 / 5; i++) if (site.piece(i).kind() != Piece.Kind.AIR) s.overworld().setBlock(site.pos(i), site.piece(i).want(), 2 | 16);
        });
        d.game.waitTicks(40);
        d.shot("builder-page-placed");
        d.tell(() -> {
            UnityClient.mc().screen.onClose();
            module().start();
        });
        d.game.waitTicks(160);
        d.tell(() -> unity.gui.clickgui.UnityScreen.open("builder"));
        d.game.waitTicks(40);
        d.shot("builder-page-building");
        d.tell(() -> UnityClient.mc().screen.onClose());
        d.disable(ID);
    }

    /** Everything stands already but some of it, counted from the corner. */
    private static void repair(Driver d, TestSingleplayerContext world, String name, int x, java.util.function.Predicate<BlockPos> gone) {
        repair(d, world, name, x, gone, null);
    }

    /** @param within where it stands, with everything there is its own work, or null */
    private static void repair(Driver d, TestSingleplayerContext world, String name, int x, java.util.function.Predicate<BlockPos> gone, BlockPos within) {
        clean(d, world, x);
        choose(d, "starter:" + name);
        d.tell(() -> {
            module().speed.set(10.0);
            for (int i = module().turns(); (i & 3) != 0; i++) module().turn();
            module().place(new BlockPos(x, -60, 0));
        });
        Site site = d.ask(() -> builder().site());
        java.util.Map<Item, Integer> needs = new java.util.HashMap<>();
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < site.size(); i++) {
                Piece p = site.piece(i);
                if (p.kind() == Piece.Kind.AIR) continue;
                if (gone.test(site.pos(i).subtract(site.corner))) {
                    if (p.placed()) needs.merge(p.item(), p.amount(), Integer::sum);
                } else s.overworld().setBlock(site.pos(i), p.want(), 2 | 16);
            }
        });
        needs.forEach((item, n) -> give(world, item, n));
        command(world, "give Player0 dirt 60", "give Player0 iron_shovel");
        if (within != null) {
            BlockPos at = site.corner.offset(within);
            command(world, "give Player0 iron_pickaxe", "tp Player0 " + (at.getX() + 0.5) + " " + at.getY() + " " + (at.getZ() + 0.5));
        }
        d.game.waitTicks(20);
        if (within != null) d.tell(() -> own(site));
        build(d, "repair-" + name.replace(' ', '-'), 200);
        List<String> wrong = wrong(d, world);
        LOG.info("builder repair {}: {} wrong: {}", name, wrong.size(), wrong.stream().limit(12).toList());
        int stands = d.ask(() -> builder().helpers().size());
        show(d, world, "repair-" + name.replace(' ', '-'), x);
        same(0, wrong.size(), "blocks that aren't right on the server");
        same(0, stands, "helper blocks left");
    }

    /** As if it had built all that stands there. Beginning forgets that, so it begins and pauses first. */
    private static void own(Site site) {
        module().start();
        try {
            var field = Builder.class.getDeclaredField("digger");
            field.setAccessible(true);
            Object digger = field.get(builder());
            var placed = digger.getClass().getDeclaredMethod("placed", BlockPos.class);
            placed.setAccessible(true);
            for (int i = 0; i < site.size(); i++) if (!UnityClient.mc().level.getBlockState(site.pos(i)).isAir()) placed.invoke(digger, site.pos(i));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void missing(Driver d, TestSingleplayerContext world) {
        clean(d, world, 500);
        choose(d, "starter:Starter hut");
        d.tell(() -> {
            module().speed.set(10.0);
            for (int i = module().turns(); (i & 3) != 0; i++) module().turn();
            module().place(new BlockPos(500, -60, 0));
        });
        List<Bill.Line> bill = bill(d);
        for (Bill.Line l : bill) if (!l.name().equals("Oak Planks")) give(world, l.item(), l.need());
        command(world, "give Player0 oak_planks 20", "give Player0 dirt 30", "give Player0 cobblestone 5");
        d.game.waitTicks(10);
        build(d, "missing", 150);
        same(Builder.State.PAUSED, d.ask(() -> builder().state()), "what it does without planks");
        that(d.ask(() -> builder().doing()).contains("Planks"), "it says " + d.ask(() -> builder().doing()));
        int before = d.ask(() -> builder().progress().done());
        command(world, "give Player0 oak_planks 128");
        d.until("it goes on by itself", 200, () -> builder().state() == Builder.State.BUILDING);
        // Somebody takes a block out again meanwhile.
        command(world, "setblock 503 -60 3 air");
        d.game.waitTicks(200);
        that(d.ask(() -> builder().progress().done()) > before, "only " + d.ask(() -> builder().progress().done()) + " after " + before + ": " + d.ask(() -> builder().doing()));
        // And a pause is a pause.
        d.tell(() -> module().startOrPause());
        d.game.waitTicks(40);
        int paused = d.ask(() -> builder().progress().done());
        d.game.waitTicks(60);
        same(paused, d.ask(() -> builder().progress().done()), "blocks after a pause");
        build(d, "missing-rest", 300);
        same(List.of(), wrong(d, world), "what isn't right on the server");
    }

    private static void box(Driver d, TestSingleplayerContext world) {
        clean(d, world, 900);
        d.enable(ID);
        d.tell(() -> {
            if (UnityClient.mc().screen != null) UnityClient.mc().screen.onClose();
            module().speed.set(10.0);
            var m = new unity.builder.Design.Maker(5, 5, 5);
            m.fill(0, 0, 0, 4, 4, 4, net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
            m.fill(1, 1, 1, 3, 3, 3, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            m.set(2, 1, 2, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            m.set(2, 3, 2, net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING, true));
            builder().set(new Site(m.make("Box", ""), new BlockPos(900, -60, 0), 0, false));
        });
        for (Bill.Line l : bill(d)) give(world, l.item(), l.need());
        command(world, "give Player0 dirt 30", "give Player0 iron_pickaxe", "give Player0 iron_shovel");
        d.game.waitTicks(10);
        build(d, "box", 200);
        List<String> wrong = wrong(d, world);
        BlockPos me = d.ask(() -> UnityClient.mc().player.blockPosition());
        show(d, world, "box", 900);
        same(List.of(), wrong, "what isn't right on the server");
        that(me.getX() < 900 || me.getX() > 904 || me.getZ() < 0 || me.getZ() > 4 || me.getY() > -57, "it's still inside, at " + me.toShortString());
    }

    private static void clears(Driver d, TestSingleplayerContext world) {
        clean(d, world, 1000);
        command(world, "fill 1000 -60 0 1008 -58 6 dirt", "fill 1002 -60 2 1003 -57 3 stone");
        choose(d, "starter:Starter hut");
        d.tell(() -> {
            module().speed.set(10.0);
            for (int i = module().turns(); (i & 3) != 0; i++) module().turn();
            module().place(new BlockPos(1000, -60, 0));
            d.module(ID).settings().stream().filter(o -> o.name.equals("Clear the space")).forEach(o -> ((unity.setting.BoolSetting) o).set(true));
        });
        for (Bill.Line l : bill(d)) give(world, l.item(), l.need());
        command(world, "give Player0 dirt 40", "give Player0 iron_shovel", "give Player0 iron_pickaxe");
        d.game.waitTicks(10);
        build(d, "clears", 900);
        List<String> wrong = wrong(d, world);
        show(d, world, "clears", 1000);
        same(List.of(), wrong, "what isn't right on the server");
    }

    private static void file(Driver d, TestSingleplayerContext world, Path from, String name, int x) {
        clean(d, world, x);
        Path[] found = new Path[1];
        try (var files = Files.walk(from)) {
            found[0] = files.filter(p -> p.getFileName().toString().startsWith(name)).findFirst().orElseThrow();
            Files.createDirectories(Library.folder());
            Files.copy(found[0], Library.folder().resolve(found[0].getFileName().toString()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        choose(d, found[0].getFileName().toString());
        d.tell(() -> {
            module().speed.set(10.0);
            for (int i = module().turns(); (i & 3) != 0; i++) module().turn();
            module().place(new BlockPos(x, -60, 0));
        });
        // More kinds than fit into one inventory: whatever is asked for comes as it's needed.
        command(world, "give Player0 dirt 128", "give Player0 iron_shovel", "give Player0 iron_pickaxe");
        String[] short_ = {name.length() > 18 ? name.substring(0, 18) : name};
        for (int round = 0; round < 60; round++) {
            build(d, short_[0], 900);
            if (d.ask(() -> builder().state()) != Builder.State.PAUSED || d.ask(() -> builder().needs().isEmpty())) break;
            int n = 0;
            for (Item item : d.ask(() -> List.copyOf(builder().needs()))) {
                if (n++ >= 8) break;
                command(world, "give Player0 " + BuiltInRegistries.ITEM.getKey(item) + " " + Math.min(64, item.getDefaultMaxStackSize()));
            }
            d.game.waitTicks(15);
        }
        List<String> wrong = wrong(d, world);
        LOG.info("RESULT builder real {}: {} wrong: {}", name, wrong.size(), wrong.stream().limit(25).toList());
        show(d, world, short_[0], x);
        that(wrong.size() * 50 < d.ask(() -> builder().site() == null ? 1 : builder().site().size()), wrong.size() + " aren't right");
    }
}

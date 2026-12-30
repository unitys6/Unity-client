package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import com.google.gson.JsonElement;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.gui.clickgui.UnityScreen;
import unity.modules.render.BlockEsp;
import unity.modules.world.HoleEsp;
import unity.setting.BlocksSetting;
import unity.setting.BoolSetting;
import unity.setting.KeySetting;
import unity.setting.NumberSetting;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;

/** Hole ESP, Block ESP and the plants Sus Chunk looks at, in real terrain. */
@SuppressWarnings("UnstableApiUsage")
final class MarkSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    /** The corner of four chunks, inside solid rock put there first. */
    private static final int X = 320, Z = 320;

    private MarkSuite() {}

    private static HoleEsp holes() {
        return unity().modules.get(HoleEsp.class);
    }

    private static BlockEsp blocks() {
        return unity().modules.get(BlockEsp.class);
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static List<HoleEsp.Found> here(Driver d) {
        return d.ask(() -> holes().found().stream().filter(f -> Math.abs(f.x0() - X) < 20 && Math.abs(f.z0() - Z) < 20 && f.y0() > -50).toList());
    }

    private static HoleEsp.Found at(List<HoleEsp.Found> all, int x, int z) {
        return all.stream().filter(f -> f.x0() == x && f.z0() == z).findFirst().orElse(null);
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule spawn_mobs false", "gamerule random_tick_speed 0", "time set noon", "gamemode spectator Player0", "forceload add 280 280 380 380", "tp Player0 340 60 300 40 35");
            d.until("the ground there", 1200, () -> UnityClient.mc().level.getChunkSource().hasChunk(X >> 4, Z >> 4) && UnityClient.mc().level.getChunkSource().hasChunk((X >> 4) - 2, (Z >> 4) + 1));
            d.game.waitTicks(40);
            for (int y = -40; y < 40; y += 20) run(world, "fill " + (X - 18) + " " + y + " " + (Z - 18) + " " + (X + 18) + " " + (y + 19) + " " + (Z + 18) + " stone");
            d.game.waitTicks(20);
            d.check("marks: holes, across chunk borders and under a lid", () -> holes(d, world));
            d.check("marks: a hole that's filled in is gone", () -> filled(d, world));
            d.check("marks: how deep and how wide it looks, and what it leaves out", () -> choices(d));
            d.check("marks: a hole filled back up, with cobble or with anything else", () -> cobbled(d, world));
            d.check("marks: a geode that has grown, and no other", () -> geodes(d, world));
            d.check("marks: any block you pick", () -> blocks(d, world));
            d.check("marks: blocks are picked by name in the window", () -> window(d));
            d.check("marks: blocks are picked with the key, and remembered", () -> key(d, world));
            d.check("marks: arrows from the crosshair to players and to bases", () -> arrows(d, world));
            d.check("marks: bamboo and berries somebody planted make a chunk stand out", () -> plants(d, world));
        }
    }

    private static void holes(Driver d, TestSingleplayerContext world) {
        that(d.on("hole-esp"), "off in a fresh install");
        run(world,
            // One by one, right on the border of four chunks, 30 deep, open into a small room on top.
            "fill 320 0 320 320 29 320 air", "fill 317 30 317 323 33 323 air",
            // One by three, with a lid of stone.
            "fill 308 -10 330 308 12 332 air",
            // Two by two and full of water.
            "fill 330 5 308 331 24 309 water",
            // Too shallow, too wide, and with a hole in its side.
            "fill 312 20 312 312 25 312 air", "fill 326 0 326 330 20 330 air", "fill 312 -30 320 312 -11 320 air", "setblock 313 -20 320 air",
            // A ladder doesn't fill one up.
            "fill 334 -20 320 334 10 320 ladder[facing=west]");
        d.until("the holes", 400, () -> holes().found().stream().filter(f -> Math.abs(f.x0() - X) < 20 && Math.abs(f.z0() - Z) < 20).count() >= 4);
        d.game.waitTicks(40);
        List<HoleEsp.Found> all = here(d);
        LOG.info("RESULT holes: {}", all);
        var border = at(all, 320, 320);
        that(border != null && border.depth() == 30 && !border.covered() && border.size().equals("1\u00d71") && border.y0() == 0, "the one on the border: " + border);
        var lid = at(all, 308, 330);
        that(lid != null && lid.depth() == 23 && lid.covered() && lid.size().equals("1\u00d73"), "the covered one: " + lid);
        var water = at(all, 330, 308);
        that(water != null && water.flooded() && water.size().equals("2\u00d72") && water.depth() == 20, "the flooded one: " + water);
        var ladder = at(all, 334, 320);
        that(ladder != null && ladder.depth() == 31, "the one with a ladder: " + ladder);
        that(at(all, 312, 312) == null, "the shallow one is marked");
        that(all.stream().noneMatch(f -> f.x0() >= 326 && f.x0() <= 330 && f.z0() >= 326 && f.z0() <= 330), "the wide one is marked");
        // The hole in its side splits it into two short ones of ten and nine.
        that(all.stream().filter(f -> f.x0() == 312 && f.z0() == 320).allMatch(f -> f.depth() <= 10), "the one with a gap counts as one");
        d.enable("fullbright");
        run(world, "tp Player0 341 48 341 135 45");
        d.game.waitTicks(20);
        d.shot("hole-esp");
        long far = d.ask(() -> holes().found().stream().filter(f -> Math.abs(f.x0() - X) >= 20 || Math.abs(f.z0() - Z) >= 20).count());
        LOG.info("RESULT {} other holes marked in the untouched land around: {}", far, d.ask(() -> holes().found().stream().filter(f -> Math.abs(f.x0() - X) >= 20 || Math.abs(f.z0() - Z) >= 20).toList()));
        that(far <= 3, far + " holes in untouched land");
    }

    private static void filled(Driver d, TestSingleplayerContext world) {
        run(world, "fill 320 0 320 320 29 320 stone");
        d.until("it to go", 100, () -> holes().found().stream().noneMatch(f -> f.x0() == 320 && f.z0() == 320));
        run(world, "fill 320 0 320 320 29 320 air");
        d.until("it to come back", 100, () -> holes().found().stream().anyMatch(f -> f.x0() == 320 && f.z0() == 320));
    }

    /** Two shafts in untouched land, one filled with cobblestone and one with lime concrete, and nothing else for hundreds of metres. */
    private static void cobbled(Driver d, TestSingleplayerContext world) {
        int x = 1000, z = 1000;
        run(world, "forceload add 992 992 1040 1040");
        d.game.waitTicks(60);
        int[] top = world.getServer().computeOnServer(s -> new int[] {s.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z) - 1, s.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x + 28, z + 20) - 1});
        run(world, "fill 1000 -20 1000 1000 " + top[0] + " 1000 cobblestone", "fill 1028 -10 1020 1029 " + top[1] + " 1021 lime_concrete", "tp Player0 970 " + (Math.max(top[0], top[1]) + 45) + " 970 -45 50");
        d.until("the land around", 2400, () -> unity().world.report(62, 62) != null && unity().world.reports().size() > 200 && unity().world.waiting() == 0);
        d.enable("fullbright");
        d.until("both of them", 600, () -> fills().size() >= 2);
        d.game.waitTicks(60);
        List<String> all = d.ask(() -> fills().stream().map(f -> f.title() + " " + java.util.Arrays.toString(f.box())).toList());
        LOG.info("RESULT filled holes in {} chunks: {}", d.ask(() -> unity().world.reports().size()), all);
        d.shot("filled-holes");
        that(d.ask(() -> fills().stream().anyMatch(f -> f.box()[0] == 1000 && f.box()[2] == 1000)), "the cobbled one isn't marked: " + all);
        that(d.ask(() -> fills().stream().anyMatch(f -> f.box()[0] == 1028 && f.box()[2] == 1020)), "the lime one isn't marked: " + all);
        same(2, all.size(), "filled holes, " + all + ", altogether");
        run(world, "tp Player0 1014 " + (Math.max(top[0], top[1]) + 12) + " 985 0 45");
        d.game.waitTicks(30);
        d.shot("filled-holes-near");
    }

    private static List<unity.world.analysis.RegionAnalyzer.Finding> fills() {
        return unity().world.findings().stream().filter(f -> f.kind() == unity.world.analysis.Evidence.Kind.FILLED).toList();
    }

    /** Two rooms with budding amethyst in the middle: around one every side has its full crystal, around the other just one has. */
    private static void geodes(Driver d, TestSingleplayerContext world) {
        for (int x : new int[] {1000, 1030}) {
            run(world, "fill " + (x - 4) + " -24 1006 " + (x + 4) + " -16 1014 smooth_basalt", "fill " + (x - 3) + " -23 1007 " + (x + 3) + " -17 1013 air", "fill " + (x - 1) + " -21 1009 " + (x + 1) + " -19 1011 budding_amethyst");
            if (x == 1030) run(world, "setblock 1030 -18 1010 amethyst_cluster[facing=up]", "setblock 1030 -22 1010 small_amethyst_bud[facing=down]");
            else run(world, "fill 999 -18 1009 1001 -18 1011 amethyst_cluster[facing=up]", "fill 999 -22 1009 1001 -22 1011 amethyst_cluster[facing=down]", "fill 1002 -21 1009 1002 -19 1011 amethyst_cluster[facing=east]",
                "fill 998 -21 1009 998 -19 1011 amethyst_cluster[facing=west]", "fill 999 -21 1012 1001 -19 1012 amethyst_cluster[facing=south]");
        }
        unity.modules.world.AmethystFinder finder = d.ask(() -> unity().modules.get(unity.modules.world.AmethystFinder.class));
        d.until("the grown one", 600, () -> !finder.geodes().isEmpty());
        d.game.waitTicks(60);
        List<String> all = d.ask(() -> finder.geodes().stream().map(g -> g.grown() + "% " + g.box().getCenter()).toList());
        LOG.info("RESULT geodes: {}", all);
        same(1, all.size(), "geodes, " + all + ", altogether");
        that(d.ask(() -> finder.geodes().getFirst().box().getCenter().closerThan(new net.minecraft.world.phys.Vec3(1000.5, -19.5, 1010.5), 2) && finder.geodes().getFirst().grown() > 75), "it's " + all);
        run(world, "tp Player0 1004 -8 990 15 25");
        d.game.waitTicks(40);
        d.shot("geode-grown");
        // The other checks go on where they were.
        run(world, "tp Player0 341 48 341 135 45");
        d.until("the ground there again", 1200, () -> UnityClient.mc().level.getChunkSource().hasChunk(X >> 4, Z >> 4) && holes().found().stream().anyMatch(f -> Math.abs(f.x0() - X) < 20 && Math.abs(f.z0() - Z) < 20));
        d.game.waitTicks(40);
    }

    private static void choices(Driver d) {
        d.set("hole-esp", "Least depth", (NumberSetting n) -> n.set(5.0));
        d.game.waitTicks(12);
        that(at(here(d), 312, 312) != null, "the one of six isn't marked at five");
        d.set("hole-esp", "Least depth", (NumberSetting n) -> n.set(25.0));
        d.set("hole-esp", "Widest", (NumberSetting n) -> n.set(1.0));
        d.game.waitTicks(12);
        same(2L, here(d).stream().filter(f -> f.depth() >= 25).count(), "holes of 25 and more, one wide");
        same(2, here(d).size(), "all that's left");
        d.tell(() -> d.module("hole-esp").resetSettings());
        d.set("hole-esp", "Names", (BoolSetting b) -> b.set(true));
        d.game.waitTicks(15);
        d.shot("hole-esp-names");
        d.tell(() -> d.module("hole-esp").resetSettings());
    }

    private static void blocks(Driver d, TestSingleplayerContext world) {
        d.disable("hole-esp");
        run(world, "setblock 312 34 330 beacon", "setblock 316 10 316 enchanting_table", "fill 326 34 318 328 34 318 crying_obsidian", "setblock 320 -5 335 crying_obsidian");
        d.set("block-esp", "Blocks", (BlocksSetting b) -> b.set(Set.of("minecraft:beacon", "minecraft:crying_obsidian")));
        d.enable("block-esp");
        d.until("the blocks", 300, () -> blocks().found().size() >= 5);
        d.game.waitTicks(30);
        List<BlockEsp.Found> found = d.ask(() -> blocks().found().stream().filter(f -> Math.abs(f.pos().getX() - X) < 20 && Math.abs(f.pos().getZ() - Z) < 20).toList());
        LOG.info("RESULT blocks: {}", found);
        same(5, found.size(), "blocks marked");
        that(found.stream().anyMatch(f -> f.block() == Blocks.BEACON && f.pos().equals(new BlockPos(312, 34, 330))), "the beacon isn't");
        d.shot("block-esp");
        run(world, "setblock 312 34 330 air", "setblock 320 36 320 beacon");
        d.until("the beacon to have moved", 100, () -> blocks().found().stream().filter(f -> f.block() == Blocks.BEACON).map(f -> f.pos()).toList().equals(List.of(new BlockPos(320, 36, 320))));
        // Something there's a lot of: the nearest are marked, and it says how many there are.
        d.set("block-esp", "Blocks", (BlocksSetting b) -> b.set(Set.of("minecraft:stone")));
        d.game.waitTicks(200);
        String status = d.ask(() -> blocks().status());
        that(d.ask(() -> blocks().found().size()) == 500 && status.startsWith("500 of "), "says " + status);
        d.game.waitTicks(20);
        long start = System.nanoTime();
        d.game.waitTicks(40);
        LOG.info("MEASURE 40 ticks with 500 boxes in {} ms, {}", (System.nanoTime() - start) / 1_000_000, status);
    }

    private static void window(Driver d) {
        d.set("block-esp", "Blocks", (BlocksSetting b) -> b.set(Set.of("minecraft:beacon")));
        d.open("render");
        d.reveal("card/block-esp");
        d.click("card/block-esp");
        d.settle();
        d.click("set/block-esp/blocks/find");
        d.game.getInput().typeChars("crying");
        d.settle();
        d.shot("block-esp-search");
        d.click("set/block-esp/blocks/add/minecraft:crying_obsidian");
        d.settle();
        same(List.of("minecraft:beacon", "minecraft:crying_obsidian"), d.ask(() -> List.copyOf(blocks().settings().stream().filter(s -> s instanceof BlocksSetting).map(s -> ((BlocksSetting) s).get()).findFirst().orElseThrow())), "after clicking the found one");
        d.click("set/block-esp/blocks/find");
        d.game.getInput().typeChars("diamond ore");
        d.game.waitTicks(3);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        d.settle();
        d.click("set/block-esp/blocks/minecraft:beacon");
        d.settle();
        d.shot("block-esp-window");
        same(List.of("minecraft:crying_obsidian", "minecraft:diamond_ore"), d.ask(() -> List.copyOf(((BlocksSetting) blocks().settings().getFirst()).get())), "after Enter and taking one out");
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
        d.close();
    }

    private static void key(Driver d, TestSingleplayerContext world) {
        run(world, "fill 319 43 319 321 47 325 air", "setblock 320 45 326 lapis_block", "tp Player0 320 44 320 0 0");
        d.game.waitTicks(20);
        d.enable("block-esp");
        d.set("block-esp", "Pick key", (KeySetting k) -> k.set(GLFW.GLFW_KEY_J));
        d.game.getInput().pressKey(GLFW.GLFW_KEY_J);
        d.game.waitTicks(3);
        that(d.ask(() -> ((BlocksSetting) blocks().settings().getFirst()).has("minecraft:lapis_block")), "the block looked at wasn't added");
        d.until("it's marked", 200, () -> blocks().found().stream().anyMatch(f -> f.block() == Blocks.LAPIS_BLOCK));
        JsonElement saved = d.ask(() -> blocks().settings().getFirst().save());
        d.tell(() -> blocks().resetSettings());
        that(!d.ask(() -> ((BlocksSetting) blocks().settings().getFirst()).has("minecraft:lapis_block")), "still there after a reset");
        that(d.ask(() -> blocks().settings().getFirst().load(saved)), "doesn't load what it saved");
        that(d.ask(() -> ((BlocksSetting) blocks().settings().getFirst()).has("minecraft:lapis_block")), "not there after loading");
        d.set("block-esp", "Pick key", (KeySetting k) -> k.reset());
        d.tell(() -> blocks().resetSettings());
        d.disable("block-esp");
        d.enable("hole-esp");
    }

    private static List<String> pointing(Driver d) {
        return d.ask(() -> unity().modules.get(unity.modules.render.Arrows.class).pointing());
    }

    private static void arrows(Driver d, TestSingleplayerContext world) {
        that(d.on("arrows"), "off in a fresh install");
        run(world, "tp Player0 341 70 341 180 0", "gamerule spawn_mobs false");
        d.disable("hole-esp", "world-finds", "chunk-sleuth");
        var anna = Worlds.join(world.getServer(), "Anna");
        var bert = Worlds.join(world.getServer(), "Bert");
        world.getServer().runOnServer(s -> {
            for (var p : List.of(anna, bert)) p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            anna.getAbilities().flying = bert.getAbilities().flying = true;
            anna.setNoGravity(true);
            bert.setNoGravity(true);
        });
        // One ahead and to the right, one behind you.
        run(world, "tp Anna 355 72 321", "tp Bert 338 70 371", "tp Player0 341 70 341 180 0");
        d.until("both arrows", 200, () -> unity().modules.get(unity.modules.render.Arrows.class).pointing().size() >= 2);
        d.game.waitTicks(40);
        List<String> now = pointing(d);
        LOG.info("RESULT arrows {}", now);
        d.shot("arrows");
        String a = now.stream().filter(l -> l.startsWith("Players Anna ")).findFirst().orElse(""), b = now.stream().filter(l -> l.startsWith("Players Bert ")).findFirst().orElse("");
        that(!a.isEmpty() && Math.abs(Integer.parseInt(a.split(" ")[2])) < 30, "Anna is ahead to the right, the arrow says " + a);
        // Behind and a little to the left as one looks north: that's left on the screen.
        that(!b.isEmpty(), "none for the one behind you");
        run(world, "tp Player0 341 70 341 205 0");
        d.game.waitTicks(30);
        LOG.info("RESULT arrows after turning right: {}", pointing(d));
        d.shot("arrows-turned");
        run(world, "tp Bert 341 70 351", "tp Player0 341 70 341 90 0");
        d.game.waitTicks(30);
        String left = pointing(d).stream().filter(l -> l.startsWith("Players Bert ")).findFirst().orElse("");
        that(!left.isEmpty() && Math.abs(Math.abs(Integer.parseInt(left.split(" ")[2])) - 180) < 25, "Bert is to the left, the arrow says " + left);
        d.shot("arrows-left");
        d.set("arrows", "Point to", (unity.setting.MultiSetting m) -> m.toggle("Players"));
        d.game.waitTicks(30);
        that(pointing(d).stream().noneMatch(l -> l.startsWith("Players ")), "still points at players");
        d.tell(() -> d.module("arrows").resetSettings());
        world.getServer().runOnServer(s -> {
            for (var p : List.of(anna, bert)) p.connection.disconnect(net.minecraft.network.chat.Component.literal("bye"));
        });
        // A base: a room with what only players place.
        run(world, "fill 300 20 300 309 24 309 stone_bricks hollow", "setblock 303 21 302 crafting_table", "setblock 306 21 306 ender_chest", "setblock 305 21 305 anvil", "setblock 304 21 304 enchanting_table", "tp Player0 341 70 341 180 0");
        d.until("the arrow to the base", 1200, () -> unity().modules.get(unity.modules.render.Arrows.class).pointing().stream().anyMatch(l -> l.startsWith("Bases ")));
        d.game.waitTicks(20);
        LOG.info("RESULT arrows with a base: {}", pointing(d));
        d.shot("arrows-base");
        d.enable("hole-esp", "world-finds", "chunk-sleuth");
    }

    private static void plants(Driver d, TestSingleplayerContext world) {
        // Somewhere you haven't been yet: what's there when a chunk comes in is what counts.
        int cx = 130, cz = 130, x = cx * 16, z = cz * 16;
        run(world, "forceload add " + x + " " + z);
        d.game.waitTicks(100);
        run(world, "fill " + x + " 150 " + z + " " + (x + 9) + " 150 " + (z + 9) + " grass_block");
        for (int i = 0; i < 9; i++) run(world, "setblock " + (x + 1 + i % 3 * 2) + " 151 " + (z + 1 + i / 3 * 2) + " bamboo[stage=0]", "setblock " + (x + 1 + i % 3 * 2) + " 152 " + (z + 1 + i / 3 * 2) + " bamboo[stage=" + (i < 6 ? 0 : 1) + "]");
        run(world, "setblock " + (x + 8) + " 151 " + (z + 1) + " sweet_berry_bush[age=0]", "setblock " + (x + 8) + " 151 " + (z + 3) + " sweet_berry_bush[age=1]", "setblock " + (x + 8) + " 151 " + (z + 5) + " sweet_berry_bush[age=3]");
        run(world, "tp Player0 " + (x + 20) + " 160 " + (z - 6) + " 45 30");
        d.until("the plants in its report", 1200, () -> unity().world.report(cx, cz) instanceof ChunkReport r && r.has(Evidence.Kind.TENDED));
        ChunkReport r = d.ask(() -> unity().world.report(cx, cz));
        Evidence e = r.evidence.stream().filter(k -> k.kind() == Evidence.Kind.TENDED).findFirst().orElseThrow();
        LOG.info("RESULT scores {}: {} {}", r.score, e.title(), e.detail());
        same("7 plants somebody cut or planted", e.title(), "what it says");
        that(r.score >= 30, "scores " + r.score);
        d.game.waitTicks(40);
        d.shot("sus-plants");
    }
}

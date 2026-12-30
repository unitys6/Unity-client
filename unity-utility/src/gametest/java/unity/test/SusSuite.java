package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.modules.world.BunnyDebug;
import unity.modules.world.ChunkSleuth;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.world.analysis.ChunkReport;
import unity.world.predictions.SusChunks;

/** Sus Chunk: the sheets over chunks that stand out, how they come and go. */
@SuppressWarnings("UnstableApiUsage")
final class SusSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final int X = 320, Z = 320, CX = X >> 4, CZ = Z >> 4;

    private SusSuite() {}

    private static ChunkSleuth module() {
        return unity().modules.get(ChunkSleuth.class);
    }

    private static List<String> shown(Driver d) {
        return d.ask(() -> module().shown());
    }

    private static List<String> only(List<String> lines, String what) {
        return lines.stream().filter(l -> l.startsWith(what + " ")).toList();
    }

    /** A stone room at y 20 with things only players place. */
    private static void base(TestSingleplayerContext world, int cx, int cz) {
        int x = cx * 16 + 3, z = cz * 16 + 3;
        var server = world.getServer();
        server.runCommand("fill " + x + " 20 " + z + " " + (x + 9) + " 24 " + (z + 9) + " minecraft:stone_bricks hollow");
        server.runCommand("setblock " + (x + 3) + " 21 " + (z + 2) + " minecraft:crafting_table");
        server.runCommand("setblock " + (x + 6) + " 21 " + (z + 6) + " minecraft:ender_chest");
        server.runCommand("setblock " + (x + 5) + " 21 " + (z + 5) + " minecraft:torch");
    }

    private static void look(Driver d, TestSingleplayerContext world, double x, double y, double z, int pitch) {
        world.getServer().runCommand("tp Player0 " + x + " " + y + " " + z + " 0 " + pitch);
        d.game.waitTicks(12);
    }

    static void run(Driver d) {
        d.check("is a module in a client that keeps its own name and look", () -> {
            that(d.on("chunk-sleuth"), "off in a fresh install");
            same("Sus Chunk", d.module("chunk-sleuth").name, "the module");
            same("Midnight", d.ask(() -> Theme.palette().name()), "the theme");
        });
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            var server = world.getServer();
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("time set noon");
            server.runCommand("gamemode spectator Player0");
            server.runCommand("forceload add " + (X - 32) + " " + (Z - 32) + " " + (X + 90) + " " + (Z + 60));
            look(d, world, X + 24, 110, Z + 24, -90);
            d.game.waitTicks(40);
            // Three in a corner, and one on its own further off.
            base(world, CX, CZ);
            base(world, CX + 1, CZ);
            base(world, CX + 1, CZ + 1);
            base(world, CX + 4, CZ);
            d.set("chunk-sleuth", "Rescan every", (NumberSetting n) -> n.set(n.min));
            d.until("the four bases to be found", 1600, () -> {
                for (int[] c : new int[][] {{0, 0}, {1, 0}, {1, 1}, {4, 0}}) {
                    ChunkReport r = unity().world.report(CX + c[0], CZ + c[1]);
                    if (r == null || r.score < 60) return false;
                }
                return true;
            });
            d.check("turns the chunks of bases plain red, and no other", () -> red(d, world));
            d.set("chunk-sleuth", "Look", (ModeSetting<ChunkSleuth.Look> s) -> s.set(ChunkSleuth.Look.GLOWING));
            d.until("their sheets", 200, () -> only(module().shown(), "sheet").stream().filter(l -> l.contains(" 100 ")).count() >= 4);

            d.check("lays a sheet over every chunk that stands out, and no other", () -> {
                // Chunks are still being looked at, and a sheet follows its report within half a second.
                d.until("sheets and scores to agree", 200, () -> wanted().equals(sheets()));
                LOG.info("RESULT sheets: {}", shown(d));
                // Water and sand that got going by themselves nearby are nobody's base.
                same(new TreeSet<>(List.of(CX + " " + CZ, CX + 1 + " " + CZ, CX + 1 + " " + (CZ + 1), CX + 4 + " " + CZ)), d.ask(SusSuite::sheets), "the chunks with a sheet");
            });
            d.check("boxes what players placed there, and calls it a likely base", () -> {
                var places = d.ask(() -> module().places());
                for (int[] at : new int[][] {{0, 0}, {1, 0}, {1, 1}, {4, 0}}) {
                    ChunkReport r = places.stream().filter(p -> p.x == CX + at[0] && p.z == CZ + at[1]).findFirst().orElse(null);
                    that(r != null, "base " + at[0] + " " + at[1] + " isn't marked");
                    that(r.spots.stream().anyMatch(s -> s.block().equals("ender_chest") && s.y() == 21), "its chest isn't boxed: " + r.spots);
                    that(ChunkSleuth.name(r).endsWith("base"), "it's called " + ChunkSleuth.name(r));
                }
                for (ChunkReport r : places) that(!r.spots.isEmpty(), "chunk " + r.x + " " + r.z + " has nothing to box");
            });
            d.check("melts chunks that touch into one shape at one height", () -> {
                // They glide there, a few frames a second on this machine.
                d.until("one height", 200, () -> {
                    List<String> now = module().shown();
                    return height(now, CX, CZ).equals(height(now, CX + 1, CZ)) && height(now, CX, CZ).equals(height(now, CX + 1, CZ + 1));
                });
                List<String> lines = shown(d);
                String a = height(lines, CX, CZ), b = height(lines, CX + 1, CZ), c = height(lines, CX + 1, CZ + 1);
                that(a.equals(b) && b.equals(c) && !a.equals("none"), "heights " + a + ", " + b + ", " + c);
                that(only(lines, "group").stream().anyMatch(l -> Integer.parseInt(l.split(" ")[3]) >= 3), "no shape of three chunks or more: " + lines);
                d.set("chunk-sleuth", "Height", (ModeSetting<ChunkSleuth.Height> s) -> s.set(ChunkSleuth.Height.FIXED));
                d.set("chunk-sleuth", "Sheet height", (NumberSetting n) -> n.set(90.0));
                d.game.waitTicks(60);
                for (String l : only(shown(d), "sheet")) that(l.endsWith(" 90.10"), "not at the height that was set: " + l);
                d.set("chunk-sleuth", "Height", (ModeSetting<ChunkSleuth.Height> s) -> s.reset());
                d.game.waitTicks(60);
            });
            d.check("shows from above and through nothing, in its own colour", () -> {
                look(d, world, X + 24, 120, Z + 16, 90);
                d.game.waitTicks(20);
                d.enable("fullbright");
                double with = purple(shot(d, "sus-chunk"));
                d.set("chunk-sleuth", "Heatmap in the world", (BoolSetting b) -> b.set(false));
                d.game.waitTicks(40);
                double without = purple(shot(d, "sus-chunk-off"));
                LOG.info("RESULT purple pixels: {} with, {} without", with, without);
                that(with > 0.03 && without < 0.01, "purple: " + with + " with it, " + without + " without");
                that(only(shown(d), "sheet").isEmpty(), "sheets are left: " + shown(d));
                d.set("chunk-sleuth", "Heatmap in the world", (BoolSetting b) -> b.set(true));
                d.game.waitTicks(40);
                d.set("chunk-sleuth", "Shape", (ModeSetting<ChunkSleuth.Shape> s) -> s.set(ChunkSleuth.Shape.GROUND));
                d.game.waitTicks(10);
                double ground = purple(shot(d, "sus-chunk-ground"));
                that(ground > 0.025, "purple over the ground: " + ground);
                d.set("chunk-sleuth", "Shape", (ModeSetting<ChunkSleuth.Shape> s) -> s.reset());
            });
            d.check("remembers where you've been", () -> {
                that(only(shown(d), "seen").stream().noneMatch(l -> l.equals("seen " + (CX + 4) + " " + CZ)), "already seen: " + shown(d));
                look(d, world, X + 72, 100, Z + 8, 60);
                d.game.waitTicks(50);
                that(shown(d).contains("seen " + (CX + 4) + " " + CZ), "not marked: " + shown(d));
                d.shot("sus-chunk-visited");
            });
            d.check("fades out when it's switched off, and leaves nothing behind", () -> {
                d.disable("chunk-sleuth");
                int left = d.ask(() -> unity().events.size());
                // Each frame here takes far longer than on a real graphics card.
                d.until("the sheets to go", 100, () -> module().shown().isEmpty());
                d.game.waitTicks(3);
                same(left - 1, d.ask(() -> unity().events.size()), "listeners once they're gone");
                d.enable("chunk-sleuth");
                d.until("them to come back", 200, () -> only(module().shown(), "sheet").size() >= 4);
            });
            d.check("lists them by score, and flies to the one you click", () -> {
                d.open("sleuth");
                d.click("sleuth/view/1");
                d.game.waitTicks(15);
                d.shot("sus-chunk-ranking");
                d.click("sleuth/rank/0");
                d.game.waitTicks(15);
                var page = d.ask(() -> ((unity.gui.clickgui.UnityScreen) UnityClient.mc().screen).page());
                int[] chosen = d.ask(() -> Driver.peek(page, page.getClass(), "chosen"));
                ChunkReport r = d.ask(() -> unity().world.report(chosen[0], chosen[1]));
                int top = d.ask(() -> unity().world.reports().stream().mapToInt(o -> o.score).max().orElse(0));
                same(top, r.score, "score of the first in the list");
                d.close();
            });
            d.check("names that nothing stands for", () -> {
                // Machines that stood in the rock and are gone: the server's own list for that part still has them.
                int x = X + 600, z = Z + 600;
                server.runCommand("forceload add " + x + " " + z + " " + (x + 15) + " " + (z + 15));
                d.game.waitTicks(60);
                server.runCommand("fill " + (x + 4) + " -30 " + (z + 4) + " " + (x + 6) + " -30 " + (z + 4) + " hopper");
                server.runCommand("setblock " + (x + 4) + " -30 " + (z + 6) + " purple_shulker_box");
                server.runCommand("setblock " + (x + 5) + " -30 " + (z + 6) + " observer");
                server.runCommand("fill " + (x + 4) + " -30 " + (z + 4) + " " + (x + 6) + " -30 " + (z + 6) + " deepslate");
                d.game.waitTicks(10);
                look(d, world, x + 8, 120, z - 20, 50);
                d.until("the chunks around", 2400, () -> unity().world.report(x >> 4, z >> 4) != null && unity().world.reports().size() > 200 && unity().world.waiting() == 0);
                d.game.waitTicks(40);
                List<String> named = d.ask(() -> unity().world.reports().stream().filter(o -> o.evidence.stream().anyMatch(e -> e.title().contains("shown"))).map(o -> o.x + " " + o.z + ": " + o.evidence.stream().filter(e -> e.title().contains("shown")).map(e -> e.detail()).toList() + " score " + o.score).toList());
                LOG.info("RESULT named and not there, {} of {} chunks: {}", named.size(), d.ask(() -> unity().world.reports().size()), named);
                that(named.stream().anyMatch(n -> n.startsWith((x >> 4) + " " + (z >> 4) + ":") && n.contains("hopper") && n.contains("purple shulker box") && n.contains("observer")), "not noticed: " + named);
                same(1, named.size(), "chunks that name something, " + named + ", which");
            });
            d.check("turns a chunk red for one deepslate on its side", () -> turned(d, world));
            d.check("costs little", () -> {
                look(d, world, X + 24, 120, Z - 20, 50);
                d.game.waitTicks(20);
                // Taking turns, so that whatever else the machine does meanwhile weighs on both.
                double with = 0, without = 0;
                for (int turn = 0; turn < 4; turn++) {
                    boolean on = turn % 2 == 0;
                    d.set("chunk-sleuth", "Heatmap in the world", (BoolSetting b) -> b.set(on));
                    d.game.waitTicks(20);
                    if (on) with += DownSuite.frames(d) / 2;
                    else without += DownSuite.frames(d) / 2;
                }
                d.set("chunk-sleuth", "Heatmap in the world", (BoolSetting b) -> b.set(true));
                LOG.info("MEASURE frames a second without a graphics card: {} with the sheets, {} without", String.format("%.1f", with), String.format("%.1f", without));
                that(with > without * 0.75, "frames drop from " + without + " to " + with);
            });
        }
        d.check("takes nothing along into the next world", () -> {
            d.game.waitTicks(5);
            that(shown(d).isEmpty(), "still there: " + shown(d));
        });
    }

    /** How it looks unless somebody changes it: flat red squares over the land, one for each chunk. */
    private static void red(Driver d, TestSingleplayerContext world) {
        TreeSet<String> bases = new TreeSet<>(List.of(CX + " " + CZ, CX + 1 + " " + CZ, CX + 1 + " " + (CZ + 1), CX + 4 + " " + CZ));
        d.until("the red chunks", 600, () -> sheets().containsAll(bases));
        d.until("every chunk to be looked at", 2400, () -> unity().world.waiting() == 0);
        d.game.waitTicks(60);
        List<SusChunks.Mark> marks = d.ask(() -> unity().world.reports().stream().map(module()::mark).filter(java.util.Objects::nonNull).toList());
        LOG.info("RESULT red: {} of {} chunks, {}", marks.size(), d.ask(() -> unity().world.reports().size()), marks.stream().map(m -> m.report().x + " " + m.report().z + " " + m.why() + " " + m.sure() + " " + m.words()).toList());
        same(bases, d.ask(SusSuite::sheets), "the red chunks");
        for (SusChunks.Mark m : marks) {
            same(SusChunks.Why.BLOCKS, m.why(), "why " + m.report().x + " " + m.report().z + " is red, " + m.words() + ",");
            // Flat on its land.
            onLand(d, m, 0);
        }
        d.enable("fullbright");
        // Nothing but the squares, until somebody wants more.
        that(d.ask(() -> unity().modules.get(BunnyDebug.class).spots().isEmpty() && module().places().isEmpty()), "bunnies or boxes that nobody asked for");
        d.set("bunny-debug", "Bunnies", (BoolSetting b) -> b.set(true));
        that(d.ask(() -> unity().modules.get(BunnyDebug.class).spots().size()) == 2, "bunnies: " + d.ask(() -> unity().modules.get(BunnyDebug.class).spots()));
        look(d, world, X + 30, 105, Z - 50, 28);
        d.game.waitTicks(20);
        d.shot("red-bunnies");
        d.set("bunny-debug", "Bunnies", (BoolSetting b) -> b.reset());
        look(d, world, X + 24, 130, Z + 16, 90);
        d.game.waitTicks(20);
        double above = red(shot(d, "red-above"));
        look(d, world, X + 30, 105, Z - 50, 28);
        d.game.waitTicks(20);
        double side = red(shot(d, "red-side"));
        // From under the ground, the way Freecam sees it.
        look(d, world, X + 24, 8, Z - 6, -35);
        d.game.waitTicks(20);
        double below = red(shot(d, "red-below"));
        look(d, world, X + 30, 105, Z - 50, 28);
        d.set("chunk-sleuth", "How deep", (NumberSetting n) -> n.set(20.0));
        d.game.waitTicks(40);
        for (SusChunks.Mark m : marks) onLand(d, m, 20);
        d.shot("red-in-the-ground");
        d.set("chunk-sleuth", "How deep", (NumberSetting n) -> n.reset());
        d.set("chunk-sleuth", "Where they lie", (ModeSetting<ChunkSleuth.Lie> s) -> s.set(ChunkSleuth.Lie.LEVEL));
        d.game.waitTicks(40);
        for (SusChunks.Mark m : marks) same("63.00", height(shown(d), m.report().x, m.report().z), "the height of " + m.report().x + " " + m.report().z);
        d.set("chunk-sleuth", "Where they lie", (ModeSetting<ChunkSleuth.Lie> s) -> s.reset());
        d.set("chunk-sleuth", "Heatmap in the world", (BoolSetting b) -> b.set(false));
        look(d, world, X + 24, 130, Z + 16, 90);
        d.game.waitTicks(30);
        double off = red(shot(d, "red-off"));
        d.set("chunk-sleuth", "Heatmap in the world", (BoolSetting b) -> b.set(true));
        LOG.info("RESULT red pixels: {} from above, {} from the side, {} from below, {} without", above, side, below, off);
        that(above > 0.018 && side > 0.015 && below > 0.02 && off < 0.005, "red: " + above + ", " + side + ", " + below + ", " + off + " without");
    }

    /** The square is where most of its chunk's ground is, or at most four blocks off where it lies in one plane with others. */
    private static void onLand(Driver d, SusChunks.Mark m, int deep) {
        double at = Double.parseDouble(height(shown(d), m.report().x, m.report().z));
        int[] land = d.ask(() -> {
            int[] all = new int[256];
            for (int i = 0; i < 256; i++) all[i] = UnityClient.mc().level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, m.report().x * 16 + i % 16, m.report().z * 16 + i / 16);
            java.util.Arrays.sort(all);
            return all;
        });
        that(Math.abs(at + deep - land[128]) <= 5, m.report().x + " " + m.report().z + " lies at " + at + ", " + deep + " deep, and its land is at " + land[0] + " to " + land[255] + ", mostly " + land[128]);
    }

    /** Deepslate on its side, as only a player places it, two chunks from anything else. */
    private static void turned(Driver d, TestSingleplayerContext world) {
        String where = CX + 2 + " " + (CZ + 2);
        look(d, world, X + 24, 130, Z + 16, 90);
        d.set("chunk-sleuth", "Look", (ModeSetting<ChunkSleuth.Look> s) -> s.set(ChunkSleuth.Look.RED));
        d.until("the red chunks", 600, () -> !sheets().isEmpty());
        that(d.ask(() -> !sheets().contains(where)), "it's red before anything is there");
        world.getServer().runCommand("setblock " + (X + 40) + " -20 " + (Z + 40) + " deepslate[axis=x]");
        d.until("its chunk to turn red", 600, () -> sheets().contains(where));
        d.shot("red-turned");
        d.set("chunk-sleuth", "Rotated deepslate", (BoolSetting b) -> b.set(false));
        d.until("it to be left out", 100, () -> !sheets().contains(where));
        d.set("chunk-sleuth", "Rotated deepslate", (BoolSetting b) -> b.reset());
    }

    private static double red(Path file) {
        return part(file, c -> (c >> 16 & 255) > (c >> 8 & 255) + 45 && (c >> 16 & 255) > (c & 255) + 45);
    }

    /** The chunks that should have a sheet, going by their scores. */
    private static TreeSet<String> wanted() {
        var me = UnityClient.mc().player;
        TreeSet<String> all = new TreeSet<>();
        for (ChunkReport r : unity().world.reports()) if (r.score >= 35 && Math.hypot(r.x * 16 + 8 - me.getX(), r.z * 16 + 8 - me.getZ()) < 256) all.add(r.x + " " + r.z);
        return all;
    }

    private static TreeSet<String> sheets() {
        TreeSet<String> all = new TreeSet<>();
        for (String l : only(module().shown(), "sheet")) all.add(l.split(" ")[1] + " " + l.split(" ")[2]);
        return all;
    }

    private static String height(List<String> lines, int cx, int cz) {
        return lines.stream().filter(l -> l.startsWith("sheet " + cx + " " + cz + " ")).map(l -> l.split(" ")[4]).findFirst().orElse("none");
    }

    private static Path shot(Driver d, String name) {
        return d.game.takeScreenshot(name);
    }

    /** Part of a picture's pixels that are neither grass nor water nor sky: clearly more red and blue than green. */
    private static double purple(Path file) {
        return part(file, c -> (c >> 16 & 255) > (c >> 8 & 255) + 25 && (c & 255) > (c >> 8 & 255) + 25);
    }

    private static double part(Path file, java.util.function.IntPredicate wanted) {
        try (var in = Files.newInputStream(file); NativeImage image = NativeImage.read(in)) {
            int n = 0;
            for (int y = 0; y < image.getHeight(); y += 2) for (int x = 0; x < image.getWidth(); x += 2) {
                if (wanted.test(image.getPixel(x, y))) n++;
            }
            return n / (image.getWidth() / 2.0 * (image.getHeight() / 2.0));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}

package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.events.Events.Found.Kind;
import unity.modules.exploration.PlayerFinder;
import unity.modules.render.BaseBlocks;
import unity.modules.render.StorageEsp;
import unity.modules.world.BlockEntityDebug;
import unity.modules.world.HoleEsp;
import unity.modules.world.LightDebug;

/** The End: nothing in it that nobody built is taken for somebody's, and what somebody did build is still found. */
@SuppressWarnings("UnstableApiUsage")
final class EndSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    /** Everything that marks something by itself. */
    static final String[] FINDERS = {"chunk-sleuth", "world-finds", "terrain-anomalies", "base-blocks", "block-entity-debug", "light-debug", "hole-esp", "storage-esp", "deep-scan", "player-finder", "new-chunks", "world-alerts", "look-down", "cave-mapper"};

    /** Told while something is really there: elytras and ships. */
    private static final java.util.Set<Kind> HARMLESS = java.util.EnumSet.of(Kind.ELYTRA, Kind.SHIP, Kind.DEATH, Kind.STOPPED);
    static final List<String> SAID = new ArrayList<>(), WRONG = new ArrayList<>();

    private EndSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, System.getenv().getOrDefault("UNITY_LOOK_SEED", "20261227"), true)) {
            world.getClientWorld().waitForChunksRender(3600);
            var server = world.getServer();
            for (String c : List.of("gamemode creative Player0", "gamerule spawn_mobs true", "gamerule keep_inventory true")) server.runCommand(c);
            d.tell(() -> UnityClient.mc().options.renderDistance().set(8));
            d.enable(FINDERS);
            d.tell(() -> unity().events.on(unity.events.Events.Found.class, e -> {
                if (HARMLESS.contains(e.kind())) return;
                SAID.add(e.kind() + " " + e.title() + " | " + e.what() + " at " + e.x() + " " + e.y() + " " + e.z());
            }));
            for (Hiding.Mode mode : new Hiding.Mode[] {Hiding.Mode.NOTHING, Hiding.Mode.ORES_FAKED, Hiding.Mode.ORES_LEFT_OUT}) {
                String how = mode == Hiding.Mode.NOTHING ? "" : ", server hides " + mode.name().toLowerCase().replace('_', ' ');
                d.check("end: nothing marked on the dragon's island" + how, () -> {
                    fresh(d, world, mode);
                    there(d, world, 100, 90, 0);
                    look(d, "arrival" + how);
                    there(d, world, 0, 100, 30);
                    look(d, "dragon" + how);
                    if (mode == Hiding.Mode.NOTHING) {
                        server.runCommand("execute as Player0 at Player0 run kill @e[type=ender_dragon]");
                        d.game.waitTicks(300);
                        look(d, "dragon dead");
                    }
                    clean();
                });
            }
            Hiding.mode = Hiding.Mode.NOTHING;
            d.check("end: nothing marked on the islands further out", () -> {
                fresh(d, world, Hiding.Mode.NOTHING);
                for (int[] at : new int[][] {{1300, 0}, {-1100, 900}, {2600, -1700}}) {
                    there(d, world, at[0], 110, at[1]);
                    look(d, "islands " + at[0]);
                }
                clean();
            });
            d.check("end: nothing marked in the cities", () -> {
                fresh(d, world, Hiding.Mode.NOTHING);
                for (int[] near : new int[][] {{1300, 0}, {-3000, 2000}}) {
                    BlockPos city = server.computeOnServer(s -> {
                        ServerLevel end = s.getLevel(Level.END);
                        return end.getChunkSource().getGenerator().findNearestMapStructure(end, HolderSet.direct(end.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.END_CITY)), new BlockPos(near[0], 60, near[1]), 100, false).getFirst();
                    });
                    there(d, world, city.getX(), 160, city.getZ());
                    look(d, "city " + city.getX());
                }
                clean();
            });
            d.check("end: what somebody built there is still found", () -> bases(d, world));
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    /** Coming back from the Overworld, everything is looked at anew. */
    private static void fresh(Driver d, TestSingleplayerContext world, Hiding.Mode mode) {
        world.getServer().runCommand("execute in minecraft:overworld run tp Player0 0 200 0");
        d.until("the Overworld", 4000, () -> UnityClient.mc().level.dimension() == Level.OVERWORLD && UnityClient.mc().screen == null);
        d.game.waitTicks(20);
        Hiding.mode = mode;
        SAID.clear();
        WRONG.clear();
    }

    static void clean() {
        that(WRONG.isEmpty(), WRONG.size() + " marks on what nobody built: " + String.join(" ;; ", WRONG));
    }

    // ------------------------------------------------------------ bases

    /** A storage room in an island, one with nothing but walls, a tunnel, and a few things left beside the dragon's towers. */
    private static void bases(Driver d, TestSingleplayerContext world) {
        var server = world.getServer();
        Hiding.mode = Hiding.Mode.NOTHING;
        server.runCommand("execute in minecraft:overworld run tp Player0 0 200 0");
        d.until("the Overworld", 4000, () -> UnityClient.mc().level.dimension() == Level.OVERWORLD && UnityClient.mc().screen == null);
        int[][] spots = server.computeOnServer(s -> {
            ServerLevel end = s.getLevel(Level.END);
            List<int[]> thick = new ArrayList<>();
            int best = 0, land = 0;
            for (int x = 1208; x < 3600 && thick.size() < 3; x += 16) for (int z = 200; z < 1000 && thick.size() < 3; z += 16) {
                int how = thick(end, x, z);
                best = Math.max(best, how);
                if (how > 0) land++;
                if (how < 100) continue;
                int cx = x, cz = z;
                if (thick.stream().allMatch(t -> Math.max(Math.abs(t[0] - cx), Math.abs(t[2] - cz)) >= 96)) thick.add(new int[] {x, top(end, x, z), z});
            }
            LOG.info("MEASURE looked for islands: {} spots with land, the best {}% rock", land, best);
            return thick.toArray(int[][]::new);
        });
        LOG.info("MEASURE islands thick enough: {}", java.util.Arrays.deepToString(spots));
        that(spots.length == 3, "only " + spots.length + " islands thick enough");
        String in = "execute in minecraft:the_end run ";
        int[] store = spots[0], room = spots[1], way = spots[2];
        int x = store[0], y = store[1] - 12, z = store[2];
        for (String c : List.of("fill " + (x - 3) + " " + y + " " + (z - 3) + " " + (x + 3) + " " + (y + 3) + " " + (z + 3) + " air",
            "fill " + (x - 3) + " " + y + " " + (z - 3) + " " + (x + 3) + " " + y + " " + (z - 3) + " chest", "setblock " + x + " " + y + " " + (z + 3) + " ender_chest", "setblock " + (x + 1) + " " + y + " " + (z + 3) + " crafting_table",
            "setblock " + (x + 2) + " " + y + " " + (z + 3) + " furnace", "setblock " + (x - 2) + " " + y + " " + (z + 2) + " torch", "setblock " + (x + 3) + " " + y + " " + z + " purple_shulker_box")) server.runCommand(in + c);
        server.runCommand(in + "fill " + (room[0] - 4) + " " + (room[1] - 12) + " " + (room[2] - 4) + " " + (room[0] + 4) + " " + (room[1] - 8) + " " + (room[2] + 4) + " air");
        server.runCommand(in + "fill " + (way[0] - 7) + " " + (way[1] - 10) + " " + (way[2] + 5) + " " + (way[0] + 8) + " " + (way[1] - 9) + " " + (way[2] + 5) + " air");
        // Between the towers, where obsidian and bars are the game's own.
        server.runCommand(in + "forceload add 48 16 63 31");
        int ground = server.computeOnServer(s -> s.getLevel(Level.END).getChunk(3, 1).getHeight(Heightmap.Types.WORLD_SURFACE, 60 & 15, 20 & 15) + 1);
        for (String c : List.of("fill 58 " + ground + " 20 61 " + ground + " 20 chest", "setblock 60 " + ground + " 22 ender_chest", "setblock 61 " + ground + " 22 crafting_table", "setblock 62 " + ground + " 22 white_shulker_box")) server.runCommand(in + c);

        there(d, world, x, store[1] + 30, z);
        look(d, "storage");
        that(marked(d, x, z), "a storage room in an island isn't found");
        that(d.ask(() -> unity().modules.get(BaseBlocks.class).bases().stream().anyMatch(b -> Math.abs((b.box()[0] + b.box()[3]) / 2 - x) < 16 && Math.abs((b.box()[2] + b.box()[5]) / 2 - z) < 16)), "its base blocks aren't put together");
        there(d, world, room[0], room[1] + 30, room[2]);
        look(d, "room");
        that(marked(d, room[0], room[2]), "an empty room in an island isn't found");
        there(d, world, way[0], way[1] + 30, way[2]);
        look(d, "tunnel");
        that(d.ask(() -> unity().world.region().digs().stream().anyMatch(g -> Math.abs(g.box()[0] - way[0]) < 24 && Math.abs(g.box()[2] - way[2]) < 24)), "a tunnel through an island isn't found");
        there(d, world, 40, ground + 30, 20);
        look(d, "beside the towers");
        that(marked(d, 60, 20), "chests between the dragon's towers aren't found");
    }

    private static boolean marked(Driver d, int x, int z) {
        return d.ask(() -> unity().world.reports().stream().anyMatch(r -> r.score >= 35 && Math.abs(r.x * 16 + 8 - x) <= 16 && Math.abs(r.z * 16 + 8 - z) <= 16));
    }

    /** The highest end stone, below whatever grows on it. */
    private static int top(ServerLevel level, int x, int z) {
        int y = level.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        while (y > level.getMinY() && !level.getBlockState(new BlockPos(x, y, z)).is(Blocks.END_STONE)) y--;
        return y + 1;
    }

    /** How much of the ground around is rock, 9 blocks to two sides, 6 to the others and 14 down, in percent. */
    private static int thick(ServerLevel level, int x, int z) {
        int middle = top(level, x, z), rock = 0, all = 0;
        if (middle < 30) return 0;
        for (int dx = -9; dx <= 9; dx += 3) for (int dz = -6; dz <= 6; dz += 3) for (int y = middle - 14; y < middle - 5; y++, all++) if (level.getBlockState(new BlockPos(x + dx, y, z + dz)).is(Blocks.END_STONE)) rock++;
        return rock * 100 / all;
    }

    // ------------------------------------------------------------ looking

    private static void there(Driver d, TestSingleplayerContext world, int x, int y, int z) {
        world.getServer().runCommand("execute in minecraft:the_end run tp Player0 " + x + " " + y + " " + z + " 0 40");
        world.getServer().runCommand("execute as Player0 run attribute @s minecraft:gravity base set 0");
        d.until("the End", 4000, () -> UnityClient.mc().level.dimension() == Level.END && UnityClient.mc().screen == null && UnityClient.mc().level.getChunkSource().hasChunk(x >> 4, z >> 4));
        d.until("the chunks to be looked at", 4000, () -> unity().world.reports().size() > 120 && unity().world.waiting() == 0);
        // What only just turned up has yet to prove itself.
        d.game.waitTicks(160);
    }

    private static void wrong(String say, String what) {
        LOG.info("{}WRONG {}", say, what);
        WRONG.add(say.substring(4) + what);
    }

    /** Lists every mark there is, and keeps those that nobody should see where nobody has built. */
    static void look(Driver d, String where) {
        d.shot("end-" + where.replaceAll("[^a-z0-9-]+", "-"));
        d.tell(() -> {
            String say = "END " + where + " ";
            var w = unity().world;
            Map<String, Integer> kinds = new TreeMap<>(), signs = new TreeMap<>();
            w.reports().forEach(r -> kinds.merge(r.classification.name(), 1, Integer::sum));
            w.reports().forEach(r -> r.evidence.stream().filter(e -> e.weight() > 0).forEach(e -> signs.merge(e.title().replaceAll("[0-9]+", "N"), 1, Integer::sum)));
            LOG.info("{}{} chunks {} {}", say, w.reports().size(), kinds, signs);
            LOG.info("{}server says {}, swapped in {}", say, unity().underground.view().ground().title(), w.reports().stream().filter(r -> r.masked.faked() > 0).count());
            w.reports().stream().filter(r -> r.score >= 15).sorted((a, b) -> b.score - a.score).limit(12).forEach(r -> {
                String line = "chunk " + r.x + " " + r.z + " score " + r.score + ": " + r.evidence.stream().filter(e -> e.weight() > 0).map(e -> e.title() + " " + Math.round(e.weight() * e.confidence() * 100) + ": " + e.detail()).toList() + " | structures " + r.structures;
                if (r.score >= 35) wrong(say, line);
                else LOG.info("{}{}", say, line);
            });
            w.region().sites().forEach(s -> wrong(say, "site " + s.title() + " " + s.score() + " at " + s.x() + " " + s.y() + " " + s.z() + " " + s.tags() + " | " + s.why()));
            w.region().digs().stream().limit(6).forEach(g -> wrong(say, "dig " + g.type() + " " + java.util.Arrays.toString(g.box())));
            w.findings().stream().filter(f -> !f.natural() && f.confidence() >= 0.6).limit(12).forEach(f -> wrong(say, "anomaly " + f.title() + " " + f.confidence() + " at " + f.centreX() + " " + f.centreZ()));
            unity().underground.clues().stream().limit(12).forEach(c -> wrong(say, "clue " + c));
            unity().predictions.all().stream().limit(12).forEach(p -> wrong(say, "prediction " + p.kind() + " " + p.confidence() + " at " + p.x() + " " + p.y() + " " + p.z() + " " + p.title()));
            unity().modules.get(BaseBlocks.class).bases().forEach(b -> wrong(say, "base of " + b.items().size() + " own " + b.own() + " at " + java.util.Arrays.toString(b.box()) + ": " + b.words(8)));
            Map<String, Integer> data = new TreeMap<>(), lamps = new TreeMap<>();
            unity().modules.get(BlockEntityDebug.class).shown().forEach(e -> data.merge(e.type() + (e.hidden() ? " hidden" : ""), 1, Integer::sum));
            unity().modules.get(LightDebug.class).shown().forEach(l -> lamps.merge((l.natural() ? "natural " : "") + (l.hidden() ? "hidden " : "") + UnityClient.mc().level.getBlockState(l.pos()).getBlock().getDescriptionId() + " " + l.level(), 1, Integer::sum));
            LOG.info("{}data {} lights {} storage {}", say, data, lamps, unity().modules.get(StorageEsp.class).containers().size());
            if (data.keySet().stream().anyMatch(k -> k.endsWith("hidden"))) wrong(say, "block data without blocks " + data);
            lamps.forEach((k, n) -> { if (!k.startsWith("natural")) wrong(say, "lamps " + n + " " + k); });
            unity().modules.get(HoleEsp.class).found().stream().limit(5).forEach(h -> wrong(say, "hole " + h));
            unity().modules.get(PlayerFinder.class).areas().forEach(a -> wrong(say, "player area " + a));
            SAID.forEach(s -> wrong(say, "told " + s));
            SAID.clear();
        });
    }
}

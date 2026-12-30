package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import com.mojang.datafixers.util.Pair;
import java.util.*;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.modules.exploration.SeedFinder;
import unity.modules.exploration.StructureLocator;
import unity.modules.world.SeedCompare;
import unity.setting.*;
import unity.world.analysis.ChunkReport;
import unity.world.seed.Locator;

/** Land made again from the seed: what's different in it, and where its structures are. */
@SuppressWarnings("UnstableApiUsage")
final class SeedSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final String SEED = "20261227", COMPARE = "seed-compare", LOCATE = "structure-locator", FINDER = "seed-finder";
    /** Where somebody was at work, in blocks. */
    private static final int AT = 1600;

    private SeedSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, SEED, true)) {
            world.getClientWorld().waitForChunksRender(3600);
            run(world, "gamemode creative Player0", "difficulty peaceful", "time set noon", "gamerule spawn_mobs false", "gamerule random_tick_speed 0");
            d.enable(FINDER, COMPARE, LOCATE, "chunk-sleuth");
            d.check("seed: says what's missing without one", () -> none(d));
            d.check("seed: finds nothing where nobody was", () -> untouched(d, world));
            d.check("seed: finds a tunnel and a room", () -> dug(d, world));
            d.check("seed: structures are where the server has them", () -> structures(d, world, Level.OVERWORLD, Locator.Kind.STRONGHOLD, Locator.Kind.TRIAL_CHAMBERS, Locator.Kind.VILLAGE, Locator.Kind.PORTAL, Locator.Kind.SHIPWRECK));
            d.check("seed: marks them, skips the visited", () -> visited(d, world));
            d.check("seed: the Nether", () -> {
                run(world, "execute in minecraft:the_nether run tp Player0 400 70 400");
                d.until("the Nether", 4000, () -> UnityClient.mc().level.dimension() == Level.NETHER && UnityClient.mc().level.getChunkSource().hasChunk(25, 25));
                structures(d, world, Level.NETHER, Locator.Kind.BASTION, Locator.Kind.FORTRESS);
                clean(d, "the Nether", 60);
            });
            d.check("seed: the End", () -> {
                run(world, "execute in minecraft:the_end run tp Player0 1400 90 200");
                d.until("the End", 4000, () -> UnityClient.mc().level.dimension() == Level.END && UnityClient.mc().level.getChunkSource().hasChunk(87, 12));
                structures(d, world, Level.END, Locator.Kind.END_SHIP, Locator.Kind.END_CITY);
                clean(d, "the End", 60);
            });
            d.check("seed: another world's seed is noticed", () -> wrong(d, world));
            d.set(FINDER, "Seed", (TextSetting t) -> t.set(""));
        }
    }

    private static SeedCompare compare() {
        return unity().modules.get(SeedCompare.class);
    }

    private static void none(Driver d) {
        d.set(FINDER, "Seed", (TextSetting t) -> t.set(""));
        d.game.waitTicks(60);
        String said = d.ask(() -> compare().status() + " | " + unity().modules.get(StructureLocator.class).status());
        that(said.equals("no seed yet | no seed yet"), said);
        that(d.ask(() -> compare().progress()[0]) == 0, "compared something without a seed");
    }

    /** Waits until so many chunks here were compared, and says what stood out. */
    private static List<SeedCompare.Place> clean(Driver d, String where, int chunks) {
        long began = System.nanoTime();
        d.until(chunks + " chunks compared in " + where, 3000, () -> compare().progress()[0] >= chunks || compare().wrong());
        d.game.waitTicks(20);
        double[] p = d.ask(() -> compare().progress());
        List<SeedCompare.Place> places = d.ask(() -> List.copyOf(compare().places()));
        LOG.info("RESULT {}: {} chunks compared in {} s, {} ms each, {} places: {}", where, p[0], (System.nanoTime() - began) / 1_000_000_000L, Math.round(p[2]), places.size(), places.stream().limit(5).map(SeedSuite::say).toList());
        that(!d.ask(() -> compare().wrong()), "it takes the land for another");
        that(places.size() <= chunks / 100, places.size() + " places in " + where + " that nobody touched: " + places.stream().map(SeedSuite::say).toList());
        return places;
    }

    private static String say(SeedCompare.Place p) {
        return p.words() + " " + p.made() + " at " + p.x() + " " + p.y() + " " + p.z();
    }

    private static void untouched(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 -1200 200 900");
        d.game.waitTicks(100);
        // With what it guesses without the seed first, to see what knowing it changes.
        d.until("the chunks are looked at", 1200, () -> unity().world.reports().size() > 100);
        int[] before = d.ask(SeedSuite::suspicious);
        d.set(FINDER, "Seed", (TextSetting t) -> t.set(SEED));
        clean(d, "the Overworld", 100);
        d.until("the reports know", 600, () -> unity().world.reports().stream().filter(r -> r.land != null).count() >= 100);
        int[] after = d.ask(SeedSuite::suspicious);
        LOG.info("RESULT suspicious without the seed {} of {}, with it {} of {}", before[0], before[1], after[0], after[1]);
        that(after[0] <= before[0] && after[0] <= 1, after[0] + " chunks still stand out");
    }

    private static int[] suspicious() {
        int n = 0, all = 0;
        for (ChunkReport r : unity().world.reports()) {
            all++;
            if (r.score < 35) continue;
            n++;
            LOG.info("RESULT chunk {} {} scores {}, {} the seed: {}", r.x, r.z, r.score, r.land == null ? "without" : "with", r.evidence.stream().map(v -> v.title() + " (" + v.detail() + ") " + v.weight() + (v.box() == null ? "" : " " + java.util.Arrays.toString(v.box()))).toList());
        }
        return new int[] {n, all};
    }

    /** So that every check works by itself. */
    private static void known(Driver d) {
        d.set(FINDER, "Seed", (TextSetting t) -> t.set(SEED));
    }

    private static void dug(Driver d, TestSingleplayerContext world) {
        known(d);
        // Dug while you're away, and long before you come.
        run(world, "forceload add " + AT + " " + AT + " " + (AT + 63) + " " + (AT + 31));
        d.game.waitTicks(200);
        run(world, "fill " + (AT + 4) + " -30 " + (AT + 8) + " " + (AT + 43) + " -29 " + (AT + 8) + " air", "fill " + (AT + 44) + " -30 " + (AT + 4) + " " + (AT + 51) + " -26 " + (AT + 12) + " air",
            "fill " + (AT + 45) + " -30 " + (AT + 5) + " " + (AT + 45) + " -30 " + (AT + 8) + " chest", "setblock " + (AT + 50) + " -30 " + (AT + 11) + " enchanting_table", "setblock " + (AT + 20) + " -29 " + (AT + 8) + " wall_torch");
        d.game.waitTicks(20);
        run(world, "forceload remove all", "tp Player0 " + (AT + 24) + " 200 " + (AT + 8));
        d.until("it's found", 3000, () -> compare().places().stream().anyMatch(p -> p.made().containsKey("chest")));
        d.game.waitTicks(40);
        SeedCompare.Place p = d.ask(() -> compare().places().stream().filter(o -> o.made().containsKey("chest")).findFirst().orElseThrow());
        LOG.info("RESULT found {} box {} in {} chunks", say(p), Arrays.toString(p.box()), p.chunks().size());
        that(p.box()[0] <= AT + 6 && p.box()[3] >= AT + 50 && p.box()[1] == -30, "the box is " + Arrays.toString(p.box()));
        that(p.gone() > 300 && p.made().get("chest") == 4 && p.made().containsKey("enchanting_table"), say(p));
        that(p.chunks().size() == 4, "in " + p.chunks().size() + " chunks");
        ChunkReport r = d.ask(() -> unity().world.report(AT + 48 >> 4, AT + 8 >> 4));
        LOG.info("RESULT the room's chunk scores {}: {}", r.score, r.evidence.stream().map(e -> e.title()).toList());
        that(r.score >= 60, "the chunk scores " + r.score);
        run(world, "gamemode spectator Player0", "tp Player0 " + (AT + 20) + " -18 " + (AT + 34) + " 180 22");
        d.game.waitTicks(60);
        d.shot("seed-tunnel");
        run(world, "gamemode creative Player0");
    }

    /** Compares what's worked out here with what the server's own search finds, and with what it built there. */
    private static void structures(Driver d, TestSingleplayerContext world, net.minecraft.resources.ResourceKey<Level> in, Locator.Kind... kinds) {
        known(d);
        d.set(LOCATE, "Of each", (NumberSetting n) -> n.set(8.0));
        d.set(LOCATE, "Reach", (NumberSetting n) -> n.set(50_000.0));
        d.set(LOCATE, "Skip visited", (BoolSetting b) -> b.set(false));
        d.set(LOCATE, "Find", (MultiSetting m) -> m.set(new HashSet<>(Arrays.stream(kinds).map(k -> k.label).toList())));
        long began = System.nanoTime();
        d.until("they're found", 3000, () -> {
            List<Locator.Place> now = unity().modules.get(StructureLocator.class).places();
            // A city with a ship is only listed once.
            return Arrays.stream(kinds).allMatch(k -> now.stream().anyMatch(p -> p.kind() == k)) || kinds[0] == Locator.Kind.END_SHIP && !now.isEmpty();
        });
        List<Locator.Place> found = d.ask(() -> unity().modules.get(StructureLocator.class).places());
        LOG.info("RESULT {} places in {} ms", found.size(), (System.nanoTime() - began) / 1_000_000);
        int[] me = d.ask(() -> new int[] {UnityClient.mc().player.getBlockX(), UnityClient.mc().player.getBlockZ()});
        List<String> wrong = new ArrayList<>();
        Set<Locator.Kind> seen = EnumSet.noneOf(Locator.Kind.class);
        for (Locator.Place p : found) {
            if (!seen.add(p.kind())) continue;
            // Built there by the server itself.
            int[] real = world.getServer().computeOnServer(s -> {
                ServerLevel level = s.getLevel(in);
                for (int cx = (p.box()[0] >> 4) - 1; cx <= (p.box()[3] >> 4) + 1; cx++) for (int cz = (p.box()[2] >> 4) - 1; cz <= (p.box()[5] >> 4) + 1; cz++) {
                    ChunkAccess c = level.getChunk(cx, cz, ChunkStatus.STRUCTURE_STARTS, true);
                    for (StructureStart st : c.getAllStarts().values()) {
                        BoundingBox b = st.getBoundingBox();
                        if (st.isValid() && b.minX() == p.box()[0] && b.minZ() == p.box()[2]) return new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()};
                    }
                }
                return new int[0];
            });
            LOG.info("RESULT {} at {} {} {}, {} m away; the server's {}", p.title(), p.x(), p.y(), p.z(), Math.round(Math.hypot(p.x() - me[0], p.z() - me[1])), Arrays.toString(real));
            // The server only lets a wreck down to the ground when it builds it.
            if (p.kind() == Locator.Kind.SHIPWRECK && real.length > 0) {
                int[] ground = world.getServer().computeOnServer(s -> {
                    ServerLevel level = s.getLevel(in);
                    level.getChunk(p.x() >> 4, p.z() >> 4, ChunkStatus.FULL, true);
                    for (int cx = (p.box()[0] >> 4) - 1; cx <= (p.box()[3] >> 4) + 1; cx++) for (int cz = (p.box()[2] >> 4) - 1; cz <= (p.box()[5] >> 4) + 1; cz++) {
                        for (StructureStart st : level.getChunk(cx, cz, ChunkStatus.STRUCTURE_STARTS, true).getAllStarts().values()) if (st.isValid() && st.getBoundingBox().minX() == p.box()[0] && st.getBoundingBox().minZ() == p.box()[2]) {
                            BoundingBox b = st.getPieces().getFirst().getBoundingBox();
                            return new int[] {b.minY(), b.maxY()};
                        }
                    }
                    return new int[] {0, 0};
                });
                LOG.info("RESULT it lies at y {}, taken for {}", ground[0], p.box()[1]);
                if (Math.abs(ground[0] - p.box()[1]) > 4) wrong.add("the wreck lies at y " + ground[0] + ", not " + p.box()[1]);
                real[1] = p.box()[1];
                real[4] = p.box()[4];
            }
            if (!Arrays.equals(real, p.box())) wrong.add(p.title() + " " + Arrays.toString(p.box()) + " and the server's " + Arrays.toString(real));
            // Nothing nearer that was missed.
            int[] near = world.getServer().computeOnServer(s -> nearest(s.getLevel(in), p.kind(), me));
            double mine = Math.hypot(p.box()[0] - me[0], p.box()[2] - me[1]);
            if (near != null && p.kind() != Locator.Kind.END_SHIP && Math.hypot(near[0] - me[0], near[1] - me[1]) < mine - 200) wrong.add(p.kind().one + " nearer by at " + near[0] + " " + near[1] + ", " + Math.round(mine) + " m to the one found");
        }
        that(wrong.isEmpty(), String.join("; ", wrong));
    }

    private static int[] nearest(ServerLevel level, Locator.Kind kind, int[] me) {
        List<Holder<Structure>> which = new ArrayList<>();
        // One that's never here would have it search for ever.
        level.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(h -> level.dimension() == Level.NETHER || !h.key().identifier().getPath().endsWith("nether")).filter(h -> h.key().identifier().getPath().contains(switch (kind) {
            case BASTION -> "bastion";
            case FORTRESS -> "fortress";
            case END_CITY, END_SHIP -> "end_city";
            case STRONGHOLD -> "stronghold";
            case TRIAL_CHAMBERS -> "trial_chambers";
            case VILLAGE -> "village";
            case PORTAL -> "ruined_portal";
            default -> "shipwreck";
        })).forEach(which::add);
        Pair<BlockPos, Holder<Structure>> p = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(which), new BlockPos(me[0], 64, me[1]), kind == Locator.Kind.VILLAGE || kind == Locator.Kind.TRIAL_CHAMBERS ? 25 : 40, false);
        return p == null ? null : new int[] {p.getFirst().getX(), p.getFirst().getZ()};
    }

    private static void visited(Driver d, TestSingleplayerContext world) {
        known(d);
        d.set(LOCATE, "Of each", (NumberSetting n) -> n.set(1.0));
        d.set(LOCATE, "Skip visited", (BoolSetting b) -> b.set(true));
        d.set(LOCATE, "Find", (MultiSetting m) -> m.set(Set.of(Locator.Kind.STRONGHOLD.label)));
        StructureLocator l = d.ask(() -> unity().modules.get(StructureLocator.class));
        d.until("one stronghold", 600, () -> l.places().size() == 1);
        Locator.Place p = d.ask(() -> l.places().getFirst());
        that(p.type().equals("portal room"), "it's " + p.title());
        run(world, "gamemode spectator Player0", "tp Player0 " + (p.x() + 9) + " " + (p.y() + 2) + " " + p.z() + " 90 5");
        d.until("the ground there", 1200, () -> UnityClient.mc().level.getChunkSource().hasChunk(p.x() >> 4, p.z() >> 4));
        d.game.waitTicks(100);
        boolean frames = d.ask(() -> {
            int n = 0;
            for (BlockPos b : BlockPos.betweenClosed(p.x() - 6, p.y() - 6, p.z() - 6, p.x() + 6, p.y() + 8, p.z() + 6)) if (UnityClient.mc().level.getBlockState(b).is(net.minecraft.world.level.block.Blocks.END_PORTAL_FRAME)) n++;
            return n == 12;
        });
        d.shot("seed-stronghold");
        that(frames, "no portal around " + p.x() + " " + p.y() + " " + p.z());
        run(world, "tp Player0 " + (p.x() + 300) + " 150 " + p.z());
        d.until("the next one", 1200, () -> !l.places().isEmpty() && !l.places().getFirst().equals(p));
        d.shot("seed-mark");
        run(world, "gamemode creative Player0");
    }

    private static void wrong(Driver d, TestSingleplayerContext world) {
        run(world, "execute in minecraft:overworld run tp Player0 -1200 200 900");
        d.until("back", 1200, () -> UnityClient.mc().level.dimension() == Level.OVERWORLD);
        // Typed, it's checked against the server's hash, and this one can't be right.
        d.set(FINDER, "Seed", (TextSetting t) -> t.set("12345"));
        d.until("it's noticed", 2400, () -> compare().wrong() || "no seed yet".equals(compare().status()));
        LOG.info("RESULT with a wrong seed: {}", d.ask(() -> compare().status() + ", finder: " + unity().modules.get(SeedFinder.class).status()));
        that(d.ask(() -> compare().places().isEmpty()), "still shows places: " + d.ask(() -> compare().places().size()));
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }
}

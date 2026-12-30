package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.modules.render.BaseBlocks;
import unity.world.analysis.Site;

/** Trial chambers as the world makes them, however much the server hides, and while they come in bit by bit: never a base. */
@SuppressWarnings("UnstableApiUsage")
final class ChamberSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final int REACH = 90;
    /** How often a container of the chamber was on show. */
    private static final java.util.Map<BlockPos, Integer> storage = new java.util.HashMap<>();

    private ChamberSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "20261228", true)) {
            world.getClientWorld().waitForChunksRender(3600);
            for (String c : List.of("gamemode spectator Player0", "time set noon")) world.getServer().runCommand(c);
            d.tell(() -> UnityClient.mc().options.renderDistance().set(6));
            d.enable(EndSuite.FINDERS);
            int[][] near = {{3000, 0}, {-3000, 3000}, {0, -6000}, {7000, 7000}, {-9000, -2000}, {12000, -8000}, {-12000, 9000}, {5000, -12000}};
            Hiding.Mode[] modes = {Hiding.Mode.NOTHING, Hiding.Mode.BLOCKS, Hiding.Mode.ORES_FAKED, Hiding.Mode.ORES_LEFT_OUT, Hiding.Mode.SOLID, Hiding.Mode.AIR_FAKED, Hiding.Mode.LAYERS_FAKED, Hiding.Mode.SOLID_LISTED};
            for (int i = 0; i < modes.length; i++) {
                Hiding.Mode mode = modes[i];
                int[] at = near[i];
                d.check("chambers: not a base, server hides " + mode.name().toLowerCase().replace('_', ' '), () -> chamber(d, world, mode, at));
            }
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    /** Flies in from the side, stops where only its edge has come, then goes on over it. */
    private static void chamber(Driver d, TestSingleplayerContext world, Hiding.Mode mode, int[] near) {
        var server = world.getServer();
        BlockPos it = server.computeOnServer(s -> {
            ServerLevel level = s.overworld();
            return level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.TRIAL_CHAMBERS)), new BlockPos(near[0], 0, near[1]), 100, false).getFirst();
        });
        Hiding.mode = mode;
        List<String> wrong = new ArrayList<>();
        for (int away : new int[] {150, 118, 86, 40, 0}) {
            server.runCommand("tp Player0 " + (it.getX() + away) + " 120 " + it.getZ() + " 90 50");
            d.until("the chunks", 4000, () -> UnityClient.mc().screen == null && UnityClient.mc().level.getChunkSource().hasChunk(it.getX() + away >> 4, it.getZ() >> 4));
            for (int i = 0; i < 16; i++) {
                d.game.waitTicks(10);
                note(d, it, away, wrong);
            }
        }
        d.until("everything to be looked at", 4000, () -> unity().world.waiting() == 0);
        d.game.waitTicks(100);
        note(d, it, 0, wrong);
        d.shot("chamber-" + mode.name().toLowerCase());
        LOG.info("MEASURE chamber at {} {} with {}: {} chunks known as one; {} marks, storage shown {}", it.getX(), it.getZ(), mode, d.ask(() -> unity().world.reports().stream().filter(r -> close(r.x * 16 + 8, r.z * 16 + 8, it) && r.structures.stream().anyMatch(s -> s.label.equals("a trial chamber"))).count()), wrong.size(), d.ask(() -> storage.getOrDefault(it, 0)));
        wrong.forEach(w -> LOG.info("WRONG {} {}", mode, w));
        that(wrong.isEmpty(), wrong.size() + " marks: " + String.join(" ;; ", wrong.subList(0, Math.min(6, wrong.size()))));
    }

    private static boolean close(double x, double z, BlockPos it) {
        return Math.abs(x - it.getX()) <= REACH && Math.abs(z - it.getZ()) <= REACH;
    }

    private static void add(List<String> to, int away, String what, String detail) {
        if (to.stream().noneMatch(t -> t.contains(what))) to.add("from " + away + ": " + what + " | " + detail);
    }

    /** Keeps each mark once, with where one stood when it first showed. */
    private static void note(Driver d, BlockPos it, int away, List<String> to) {
        d.tell(() -> {
            unity().world.reports().stream().filter(r -> r.score >= 35 && close(r.x * 16 + 8, r.z * 16 + 8, it)).forEach(r -> add(to, away, "chunk " + r.x + " " + r.z,
                "score " + r.score + " " + r.evidence.stream().filter(e -> e.weight() > 0).map(e -> e.title() + " " + Math.round(e.weight() * e.confidence() * 100) + ": " + e.detail()).toList() + " structures " + r.structures + " spots " + r.spots.stream().map(s -> s.block() + " " + s.y()).limit(6).toList()));
            unity().world.region().sites().stream().filter(s -> close(s.x(), s.z(), it) && (s.kind() == Site.Kind.BASE || s.title().contains("base"))).forEach(s -> add(to, away, "site " + s.title() + " " + s.x() + " " + s.y() + " " + s.z(), s.score() + " " + s.tags() + " " + s.why()));
            unity().modules.get(BaseBlocks.class).bases().stream().filter(b -> close(b.box()[0], b.box()[2], it)).forEach(b -> add(to, away, "base blocks at " + b.box()[0] + " " + b.box()[1] + " " + b.box()[2], b.own() + " own of " + b.items().size() + ": " + b.words(8)));
            // Storage ESP leaves out what every chamber has as well: its lines would lead there.
            unity().modules.get(unity.modules.render.StorageEsp.class).containers().stream().filter(c -> close(c.pos().getX(), c.pos().getZ(), it) && c.pos().getY() < 0 && c.kind() < 2).forEach(c -> storage.merge(it, 1, Integer::sum));
            unity().predictions.all().stream().filter(p -> close(p.x(), p.z(), it)).forEach(p -> add(to, away, "prediction " + p.kind() + " " + p.title(), p.confidence() + " at " + p.x() + " " + p.y() + " " + p.z()));
            unity().underground.clues().stream().filter(c -> close(c.x(), c.z(), it) && c.confidence() >= 0.6 && !c.kind().live).forEach(c -> add(to, away, "clue " + c.kind() + " " + (c.x() >> 4) + " " + (c.z() >> 4), c.toString()));
        });
    }
}

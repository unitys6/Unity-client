package unity.test;

import static unity.test.Driver.unity;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LightLayer;
import unity.UnityClient;
import unity.modules.render.StorageEsp;
import unity.modules.world.BlockEntityDebug;
import unity.modules.world.LightDebug;
import unity.world.analysis.Classification;

/** What the detectors say about one place underground, a line each, to be held against what's really there. */
final class Found {
    private Found() {}

    static void print(int x, int z, int reach, String label) {
        var mc = UnityClient.mc();
        BiPredicate<Double, Double> near = (a, b) -> Math.abs(a - x) <= reach && Math.abs(b - z) <= reach;
        String say = "LOOK found " + label + " ";
        // What arrived, whoever looks at it.
        Map<String, Integer> blocks = new TreeMap<>(), data = new TreeMap<>();
        int chunks = 0, lit = 0, bright = 0;
        for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) {
            var chunk = mc.level.getChunkSource().getChunk(cx, cz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
            if (chunk == null) continue;
            chunks++;
            for (var e : chunk.getBlockEntities().entrySet()) if (e.getKey().getY() < 0)
                data.merge(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(e.getValue().getType()).getPath(), 1, Integer::sum);
            var at = new BlockPos.MutableBlockPos();
            for (int bx = 0; bx < 16; bx++) for (int bz = 0; bz < 16; bz++) for (int y = -60; y < 0; y++) {
                at.set((cx << 4) + bx, y, (cz << 4) + bz);
                blocks.merge(BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at).getBlock()).getPath(), 1, Integer::sum);
                int light = mc.level.getBrightness(LightLayer.BLOCK, at);
                if (light > 0) lit++;
                bright = Math.max(bright, light);
            }
        }
        System.out.println(say + "sent chunks=" + chunks + " blockdata=" + data + " lit=" + lit + " brightest=" + bright + " kinds=" + blocks.size() + " "
            + blocks.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).toList());
        long covered = unity().world.reports().stream().filter(r -> r.masked.cover() > 0).count(), held = unity().world.reports().stream().filter(r -> r.masked.filler() != unity.world.analysis.Masking.Filler.NONE).count();
        System.out.println(say + "server says=" + unity().underground.view().ground().title() + " | shapes only in " + covered + ", hidden in " + held + ", swapped in " + unity().world.reports().stream().filter(r -> r.obfuscated).count() + " of " + unity().world.reports().size() + " chunks");
        int[] sus = {0, 0};
        unity().world.reports().stream().filter(r -> near.test(r.x * 16 + 8., r.z * 16 + 8.)).filter(r -> r.classification != Classification.NORMAL)
            .sorted((a, b) -> b.score - a.score).forEach(r -> {
                sus[0]++;
                sus[1] = Math.max(sus[1], r.score);
                if (sus[0] <= 3) System.out.println(say + "chunk " + r.x + " " + r.z + " " + r.classification + " " + r.score);
            });
        var region = unity().world.region();
        if (region != null) region.sites().stream().filter(s -> near.test((double) s.x(), (double) s.z())).forEach(s -> System.out.println(say + "site " + s.title() + " score " + s.score() + " at " + s.x() + " " + s.y() + " " + s.z() + " " + s.tags() + " | " + s.why()));
        Map<String, Integer> clues = new TreeMap<>();
        unity().underground.clues().stream().filter(c -> c.y() < 0 && near.test((double) c.x(), (double) c.z())).forEach(c -> clues.merge(c.kind() + (c.detail() == null ? "" : ":" + c.detail()), 1, Integer::sum));
        clues.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8).forEach(c -> System.out.println(say + "clue " + c.getValue() + "x " + c.getKey()));
        unity().predictions.all().stream().filter(p -> p.y() < 0 && near.test(p.x(), p.z())).forEach(p -> System.out.println(say + "prediction " + p.kind() + " " + Math.round(p.confidence() * 100) + "% at " + (int) p.x() + " " + (int) p.y() + " " + (int) p.z() + " " + p.title()));
        Map<String, Integer> parts = new TreeMap<>(), storage = new TreeMap<>();
        unity().modules.get(BlockEntityDebug.class).shown().stream().filter(e -> e.pos().getY() < 0 && near.test((double) e.pos().getX(), (double) e.pos().getZ())).forEach(e -> parts.merge(e.type() + (e.hidden() ? " hidden" : "") + (e.chamber() ? " chamber" : ""), 1, Integer::sum));
        unity().modules.get(StorageEsp.class).containers().stream().filter(c -> c.pos().getY() < 0 && near.test((double) c.pos().getX(), (double) c.pos().getZ())).forEach(c -> storage.merge(c.hidden() ? "hidden" : "seen", 1, Integer::sum));
        int[] lamps = {0, 0, 0};
        unity().modules.get(LightDebug.class).shown().stream().filter(l -> l.pos().getY() < 0 && near.test((double) l.pos().getX(), (double) l.pos().getZ())).forEach(l -> {
            lamps[l.natural() ? 1 : 0]++;
            if (l.hidden()) lamps[2]++;
        });
        System.out.println(say + "modules blockentity=" + parts + " storage=" + storage + " lights=" + lamps[0] + " natural=" + lamps[1] + " withoutblock=" + lamps[2] + " suschunks=" + sus[0] + " best=" + sus[1]);
        System.out.println(say + "end");
    }
}

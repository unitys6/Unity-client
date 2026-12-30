package unity.test;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import unity.world.chunks.BlockVolume;
import unity.world.chunks.ChunkCapture;
import unity.world.seed.Lands;
import unity.world.seed.OreLayer;

/** Direct block comparisons in a disposable vanilla world with a fixed, known seed. */
final class TerrainCheck {
    static void run(Driver d) {
        long seed = 20261227L;
        try (var world = Worlds.normal(d, Long.toString(seed), true)) {
            d.check("vanilla chunk comparison", () -> {
                for (String dim : List.of("overworld", "the_nether")) {
                    for (int cx = -2; cx <= 0; cx++) {
                        int x = cx, z = 3;
                        BlockVolume actual = world.getServer().computeOnServer(server -> {
                            var level = dim.equals("overworld") ? server.overworld() : server.getLevel(net.minecraft.world.level.Level.NETHER);
                            if (level.getSeed() != seed) throw new AssertionError("Unexpected test seed");
                            return ChunkCapture.of(x,z,level.getMinY(),level.getChunk(x,z).getSections()).unpack();
                        });
                        var future = new CompletableFuture<BlockVolume>();
                        d.tell(() -> Driver.unity().workers.land(() -> {
                            try {
                                var current = Lands.chunk(seed, dim, true, x, z);
                                if (dim.equals("overworld") && x == 0) {
                                    var legacy = Lands.chunk(seed, dim, true, x, z, Lands.OreProfile.LEGACY);
                                    var restored = Lands.chunk(seed, dim, true, x, z);
                                    int[] before = OreLayer.extract(current).cells();
                                    int[] older = OreLayer.extract(legacy).cells();
                                    if (Arrays.equals(before, older) || !Arrays.equals(before, OreLayer.extract(restored).cells()))
                                        throw new AssertionError("Ore profile switch failed");
                                    System.out.println("TERRAIN profile switch passed current=" + before.length + " legacy=" + older.length);
                                }
                                future.complete(current);
                            }
                            catch (Throwable e) { future.completeExceptionally(e); }
                        }));
                        d.until("terrain worker", 2400, future::isDone);
                        BlockVolume predicted = future.join();
                        Driver.that(actual.minY == predicted.minY && actual.height == predicted.height, "height mismatch");
                        Map<String,Integer> diffs = new HashMap<>();
                        int changed = 0;
                        for (int i=0;i<actual.cells().length;i++) {
                            String a = actual.palette()[actual.cells()[i]], b = predicted.palette()[predicted.cells()[i]];
                            if (!a.equals(b)) { changed++; diffs.merge(b+" -> "+a,1,Integer::sum); }
                        }
                        int[] ores = OreLayer.extract(actual).cells(), sim = OreLayer.extract(predicted).cells();
                        Set<Integer> seen = new HashSet<>();
                        for (int o : ores) seen.add(o);
                        long hits = Arrays.stream(sim).filter(seen::contains).count();
                        Driver.that(Arrays.equals(ores, sim), "Ore predictions differ from vanilla");
                        System.out.println("TERRAIN "+dim+" "+x+","+z+" changed="+changed+"/"+actual.cells().length+
                            " actual="+ores.length+" predicted="+sim.length+" matched="+hits+" top="+diffs.entrySet().stream()
                            .sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(4).toList());
                    }
                }
            });
        }
    }
}

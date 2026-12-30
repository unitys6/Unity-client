package unity.world.seed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Where a seed puts structures. Whether one really stands there is up to the biome as well, which isn't known here. */
public enum Placement {
    VILLAGE("Villages", "Village", "overworld", 34, 8, 10387312, false),
    TRIAL_CHAMBERS("Trial chambers", "Trial chambers", "overworld", 34, 12, 94251327, false),
    ANCIENT_CITY("Ancient cities", "Ancient city", "overworld", 24, 8, 20083232, false),
    DESERT_PYRAMID("Desert pyramids", "Desert pyramid", "overworld", 32, 8, 14357617, false),
    JUNGLE_TEMPLE("Jungle temples", "Jungle temple", "overworld", 32, 8, 14357619, false),
    SWAMP_HUT("Swamp huts", "Swamp hut", "overworld", 32, 8, 14357620, false),
    IGLOO("Igloos", "Igloo", "overworld", 32, 8, 14357618, false),
    SHIPWRECK("Shipwrecks", "Shipwreck", "overworld", 24, 4, 165745295, false),
    MONUMENT("Ocean monuments", "Ocean monument", "overworld", 32, 5, 10387313, true),
    MANSION("Mansions", "Mansion", "overworld", 80, 20, 10387319, true),
    NETHER("Fortresses and bastions", "Fortress or bastion", "the_nether", 27, 4, 30084232, false),
    END_CITY("End cities", "End city", "the_end", 20, 11, 10387313, true),
    /** These depend on the seed alone. */
    SLIME("Slime chunks", "Slime chunk", "overworld", 1, 0, 0, false);

    public final String label, one, dimension;
    final int spacing, separation, salt;
    /** Whether the middle of a region is likelier than its edges. */
    final boolean middle;

    Placement(String label, String one, String dimension, int spacing, int separation, int salt, boolean middle) {
        this.label = label;
        this.one = one;
        this.dimension = dimension;
        this.spacing = spacing;
        this.separation = separation;
        this.salt = salt;
        this.middle = middle;
    }

    /** In chunks. */
    public record Spot(Placement kind, int x, int z) {}

    /** The one spot in the region a chunk belongs to. Only the lower 48 bits of the seed matter. */
    public Spot in(long seed, int chunkX, int chunkZ) {
        int rx = Math.floorDiv(chunkX, spacing), rz = Math.floorDiv(chunkZ, spacing), n = spacing - separation;
        Random random = new Random(rx * SeedSolver.X + rz * SeedSolver.Z + seed + salt);
        int x = middle ? (random.nextInt(n) + random.nextInt(n)) / 2 : random.nextInt(n), z = middle ? (random.nextInt(n) + random.nextInt(n)) / 2 : random.nextInt(n);
        return new Spot(this, rx * spacing + x, rz * spacing + z);
    }

    public static boolean slime(long seed, int x, int z) {
        return new Random(seed + (long) (x * x * 4987142) + (long) (x * 5947611) + (long) (z * z) * 4392871L + (long) (z * 389711) ^ 987234911L).nextInt(10) == 0;
    }

    /** Those around a chunk, the nearest first. */
    public List<Spot> near(long seed, int chunkX, int chunkZ, int most) {
        List<Spot> out = new ArrayList<>();
        int reach = this == SLIME ? 6 : 2;
        for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
            if (this != SLIME) out.add(in(seed, chunkX + x * spacing, chunkZ + z * spacing));
            else if (slime(seed, chunkX + x, chunkZ + z)) out.add(new Spot(this, chunkX + x, chunkZ + z));
        }
        out.sort(Comparator.comparingDouble(s -> Math.hypot(s.x - chunkX, s.z - chunkZ)));
        return out.size() > most ? List.copyOf(out.subList(0, most)) : out;
    }
}

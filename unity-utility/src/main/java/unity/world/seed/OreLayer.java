package unity.world.seed;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import unity.world.chunks.BlockVolume;

/** A generated chunk, retaining only ore cells. High byte is the kind, low 24 bits are the cell index. */
public record OreLayer(int minY, int[] cells) {
    public enum Kind {
        DIAMOND("Diamond", 0xff53efed), EMERALD("Emerald", 0xff35ed76),
        GOLD("Gold", 0xffffcf42), IRON("Iron", 0xffffd5bb),
        REDSTONE("Redstone", 0xffff4141), LAPIS("Lapis", 0xff558aff),
        COPPER("Copper", 0xffee8547), COAL("Coal", 0xff989ba7),
        QUARTZ("Quartz", 0xfffafafa), DEBRIS("Ancient debris", 0xffcd87ff);
        public final String label;
        public final int color;
        Kind(String label, int color) { this.label = label; this.color = color; }
    }

    private static final Map<String, Kind> TYPES = new HashMap<>();
    static {
        for (Kind k : Kind.values()) {
            if (k == Kind.QUARTZ || k == Kind.DEBRIS) continue;
            String ore = k.name().toLowerCase(java.util.Locale.ROOT) + "_ore";
            TYPES.put("minecraft:" + ore, k);
            TYPES.put("minecraft:deepslate_" + ore, k);
        }
        TYPES.put("minecraft:nether_gold_ore", Kind.GOLD);
        TYPES.put("minecraft:nether_quartz_ore", Kind.QUARTZ);
        TYPES.put("minecraft:ancient_debris", Kind.DEBRIS);
    }

    public static OreLayer extract(BlockVolume land) {
        Kind[] kinds = new Kind[land.palette().length];
        for (int i = 0; i < kinds.length; i++) kinds[i] = TYPES.get(land.palette()[i]);
        int[] found = new int[256];
        int size = 0;
        short[] blocks = land.cells();
        for (int i = 0; i < blocks.length; i++) {
            Kind kind = kinds[blocks[i]];
            if (kind == null) continue;
            if (size == found.length) found = Arrays.copyOf(found, size * 2);
            found[size++] = kind.ordinal() << 24 | i;
        }
        return new OreLayer(land.minY, Arrays.copyOf(found, size));
    }

    public int y(int packed) { return minY + ((packed & 0xffffff) >>> 8); }
}

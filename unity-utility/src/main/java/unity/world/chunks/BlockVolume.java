package unity.world.chunks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A copy of one chunk's blocks: palette indices for 16 x height x 16 cells. Holds block ids only (no
 * block states), which is what analysis and snapshots need. Built once, then read-only and thread-safe.
 */
public final class BlockVolume {
    /** Blocks of a layer that water and lava may have reached by themselves since it was sent without content. */
    public static final int FLOWING = 96;

    public final int minY;
    public final int height;
    private static final int[] NONE = {};
    private final short[] cells;
    private final String[] palette;
    /** Cells of deepslate that lies on its side, as far as they were sent just now. Not kept in snapshots. */
    private int[] turned = NONE;

    public BlockVolume(int minY, int height, short[] cells, String[] palette) {
        if (cells.length != height * 256) throw new IllegalArgumentException("Expected " + height * 256 + " cells, got " + cells.length);
        this.minY = minY;
        this.height = height;
        this.cells = cells;
        this.palette = palette;
    }

    /** {@code y} counts from the bottom of the world, not from zero. */
    public static int index(int x, int y, int z) {
        return (y << 4 | z) << 4 | x;
    }

    public int id(int x, int y, int z) {
        return cells[index(x, y, z)];
    }

    public String block(int x, int y, int z) {
        return palette[cells[index(x, y, z)]];
    }

    public String[] palette() {
        return palette;
    }

    public short[] cells() {
        return cells;
    }

    /** Deepslate that lies on its side. The ground is made of it standing up, every single block, so somebody put these there. */
    public int[] turned() {
        return turned;
    }

    /** Restore axis observations alongside the cached seed terrain. */
    public BlockVolume(int minY, int height, short[] cells, String[] palette, int[] sideways) {
        this(minY, height, cells, palette);
        turned = sideways.clone();
    }

    private BlockVolume turned(int[] cells) {
        turned = cells;
        return this;
    }

    /**
     * How many layers at the bottom arrived as nothing but air. Under solid ground that's a server holding them
     * back (or the void), never a cave, so nothing may be concluded from them. A server can cut at any height,
     * not just between sections, and a few blocks may have come through later as single changes. Water and lava
     * that start to flow come through as well, and what they turn into where they meet.
     */
    public int blankLayers() {
        boolean[] air = new boolean[palette.length], flows = new boolean[palette.length];
        for (int i = 0; i < air.length; i++) {
            air[i] = palette[i].equals("minecraft:air") || palette[i].equals("minecraft:cave_air") || palette[i].equals("minecraft:void_air");
            flows[i] = flows(palette[i]);
        }
        int blank = 0;
        for (int y = 0; y < height; y++) {
            int blocks = 0, flowing = 0;
            for (int i = y << 8; i < y + 1 << 8; i++) {
                if (flows[cells[i]]) flowing++;
                else if (!air[cells[i]]) blocks++;
            }
            if (blocks > 8 || flowing > FLOWING) break;
            // Only an empty layer moves the line up: a shaft's walls in a wide cave are few blocks too, but real.
            if (blocks == 0) blank = y + 1;
        }
        return blank;
    }

    /**
     * What comes and goes by itself: running water or lava, what one of them made of the other, the bubbles over
     * magma, and what grows in long strands. A server sends all of these as they change, hidden ground or not.
     */
    private static final java.util.Set<String> FLOWS = java.util.Set.of("minecraft:water", "minecraft:lava", "minecraft:obsidian", "minecraft:cobblestone", "minecraft:bubble_column",
        "minecraft:kelp", "minecraft:kelp_plant", "minecraft:cave_vines", "minecraft:cave_vines_plant");

    public static boolean flows(String id) {
        return FLOWS.contains(id);
    }

    /** This volume with its {@link #blankLayers} taken from an older one, which may still have them. */
    public BlockVolume filledFrom(BlockVolume older) {
        return older.blankLayers() >= blankLayers() ? this : filledFrom(older, blankLayers());
    }

    /** This volume with that many layers from the bottom up taken from an older one. */
    public BlockVolume filledFrom(BlockVolume older, int layers) {
        int missing = layers * 256;
        if (missing == 0 || older.minY != minY || older.height != height) return this;
        Builder out = new Builder(minY, height);
        for (int i = 0; i < cells.length; i++) out.set(i, i < missing ? out.id(older.palette[older.cells[i]]) : out.id(palette[cells[i]]));
        return out.build().turned(turned);
    }

    /**
     * This volume with the blocks an older one has where this one has any, for layers of which only the shape was sent:
     * the rock in them stands for whatever is there. Open space is taken as it is now.
     *
     * @return null when the two are so different that the older one says nothing about this one
     */
    public BlockVolume recalling(BlockVolume older, int layers, int most) {
        if (older.minY != minY || older.height != height) return null;
        boolean[] air = new boolean[palette.length], was = new boolean[older.palette.length];
        for (int i = 0; i < air.length; i++) air[i] = palette[i].endsWith("air");
        for (int i = 0; i < was.length; i++) was[i] = older.palette[i].endsWith("air");
        int other = 0;
        Builder out = new Builder(minY, height);
        for (int i = 0; i < cells.length; i++) {
            boolean open = air[cells[i]], before = was[older.cells[i]];
            if (i < layers * 256 && open != before && ++other > most) return null;
            out.set(i, i < layers * 256 && !open && !before ? out.id(older.palette[older.cells[i]]) : out.id(palette[cells[i]]));
        }
        return out.build().turned(turned);
    }

    /** This volume without that many layers from the bottom up: they become air, which is how "not known" is stored. */
    public BlockVolume without(int layers) {
        return filledFrom(new Builder(minY, height).build(), layers);
    }

    public int maxY() {
        return minY + height - 1;
    }

    /** Fills a volume block by block. Used while capturing, and by tests. */
    public static final class Builder {
        private final int minY, height;
        private final short[] cells;
        private final Map<String, Short> ids = new HashMap<>();
        private final List<String> names = new ArrayList<>();
        private int[] turned = NONE;
        private int sideways;

        public Builder(int minY, int height) {
            this.minY = minY;
            this.height = height;
            cells = new short[height * 256];
            id("minecraft:air");
        }

        public short id(String block) {
            Short id = ids.get(block);
            if (id == null) {
                id = (short) names.size();
                ids.put(block, id);
                names.add(block);
            }
            return id;
        }

        public Builder set(int x, int worldY, int z, String block) {
            cells[index(x, worldY - minY, z)] = id(block);
            return this;
        }

        public Builder set(int cell, short id) {
            cells[cell] = id;
            return this;
        }

        /** Says that the block of a cell lies on its side. */
        public Builder turned(int cell) {
            if (sideways == turned.length) turned = java.util.Arrays.copyOf(turned, Math.max(16, sideways * 2));
            turned[sideways++] = cell;
            return this;
        }

        /** Fills a box, both ends included, in world heights. */
        public Builder fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, block);
            return this;
        }

        public BlockVolume build() {
            return new BlockVolume(minY, height, cells, names.toArray(String[]::new)).turned(java.util.Arrays.copyOf(turned, sideways));
        }
    }
}

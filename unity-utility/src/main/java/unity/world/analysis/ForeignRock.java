package unity.world.analysis;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import unity.world.chunks.BlockVolume;

/**
 * Rock and soil that never forms as deep as it lies. Under the Overworld's deepslate there's tuff, gravel and what lush
 * caves are made of, and that's all: dirt down there is somebody's field, and stone somebody's floor.
 *
 * <p>It even shows on servers that fill hidden ground in with patches of whatever natural block is the most common in
 * each. The base itself is left out of those, and the dirt and stone in it isn't. Pure maths, no Minecraft.
 */
final class ForeignRock {
    /** Nothing above this layer counts: veins from further up reach a little below 0. */
    private static final int TOP = -9;
    /** Granite and the like come in lumps so large that they reach deeper. */
    private static final int LUMPS = -17;
    /** The floor of the world has bedrock in it. */
    private static final int BOTTOM = -59, FLOOR = -64;
    /** How wide, tall and deep the patches are that hidden ground is filled in with. */
    private static final int PATCH = 4;
    /** Trial chambers and ancient cities come with up to four such blocks each, and water makes stone out of lava. */
    private static final int LEAST_PATCHES = 2, STONE_PATCHES = 3, LEAST = 6, STONE = 24, RUBBLE = 4;
    /** Where that much of the ground would be foreign, the server put it there. */
    private static final double MOST = 0.3;

    private static final Set<String> VEINS = Set.of("granite", "diorite", "andesite");
    private static final Set<String> SOIL = Set.of("dirt", "coarse_dirt", "grass_block", "podzol", "mycelium", "farmland", "dirt_path", "mud", "packed_mud", "sand", "red_sand", "sandstone",
        "red_sandstone", "terracotta", "snow_block", "end_stone");

    /**
     * @param count   how many blocks, or patches of 64 of them
     * @param patches whether the ground is hidden, and only says what each patch of it is mostly made of
     * @param kinds   what they are, the most common first
     * @param rubble  how many of them are cobbled deepslate, which only somebody with a pickaxe leaves, or a structure
     * @param box     around all of them, relative to the chunk's corner but for y
     */
    record Found(int count, int rubble, boolean patches, List<String> kinds, int[] box) {}

    private ForeignRock() {}

    /** @return null when there's none, or too little to say anything */
    static Found find(BlockVolume v, Masking m) {
        if (v.minY != FLOOR) return null;
        String[] palette = v.palette();
        // 0: belongs there, 1: stone, 2: veins, 3: soil, 4: rubble.
        int[] kind = new int[palette.length];
        boolean[] host = new boolean[palette.length];
        int deepslate = -1;
        boolean any = false;
        for (int i = 0; i < palette.length; i++) {
            String name = palette[i].substring(palette[i].indexOf(':') + 1);
            host[i] = BlockTraits.of(palette[i]).host();
            if (name.equals("deepslate")) deepslate = i;
            kind[i] = name.equals("cobbled_deepslate") ? 4 : name.equals("stone") ? 1 : VEINS.contains(name) ? 2 : SOIL.contains(name) || name.endsWith("_terracotta") && !name.contains("glazed") ? 3 : 0;
            any |= kind[i] > 0;
        }
        if (!any || deepslate < 0) return null;
        short[] cells = v.cells();
        boolean patches = m.summary.filler() == Masking.Filler.ROCK && m.held >= TOP - FLOOR;
        // Ground that's only half hidden is neither.
        if (!patches && (m.held > 0 || m.summary.cover() > 0)) return null;
        int step = patches ? PATCH : 1, stone = 0, soil = 0, rubble = 0, rock = 0, own = 0;
        Map<String, Integer> names = new HashMap<>();
        int[] box = {16, Integer.MAX_VALUE, 16, -1, Integer.MIN_VALUE, -1};
        int from = patches ? 0 : BOTTOM - FLOOR;
        for (int y = from; y + step <= TOP - FLOOR + 1; y += step) for (int z = 0; z < 16; z += step) for (int x = 0; x < 16; x += step) {
            int id = cells[y << 8 | z << 4 | x];
            if (!host[id] && kind[id] == 0) continue;
            rock++;
            if (id == deepslate) own++;
            if (kind[id] == 0 || kind[id] == 2 && y + FLOOR + step - 1 > LUMPS) continue;
            if (patches ? !whole(cells, x, y, z, id) : m.swapped(y << 8 | z << 4 | x)) continue;
            if (kind[id] == 3) soil++;
            else if (kind[id] == 4) rubble++;
            else stone++;
            names.merge(palette[id].substring(palette[id].indexOf(':') + 1).replace('_', ' '), 1, Integer::sum);
            RegionAnalyzer.grow(box, new int[] {x, y + FLOOR, z, x + step - 1, y + FLOOR + step - 1, z + step - 1});
        }
        int all = stone + soil + rubble;
        // One kind of soil is enough where there's little of it. Stone may be what water made.
        boolean enough = patches ? soil >= LEAST_PATCHES || all >= STONE_PATCHES : soil >= LEAST || rubble >= RUBBLE || all >= STONE;
        if (!enough || own * 5 < rock * 2 || all > rock * MOST) return null;
        return new Found(all, rubble, patches, names.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).toList(), box);
    }

    private static boolean whole(short[] cells, int x, int y, int z, int id) {
        for (int b = 0; b < PATCH; b++) for (int c = 0; c < PATCH; c++) for (int a = 0; a < PATCH; a++) if (cells[y + b << 8 | z + c << 4 | x + a] != id) return false;
        return true;
    }
}

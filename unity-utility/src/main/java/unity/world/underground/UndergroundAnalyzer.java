package unity.world.underground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.BlockTraits.Space;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Masking;
import unity.world.analysis.Structures;
import unity.world.chunks.BlockVolume;

/**
 * Turns one chunk into an {@link UndergroundReport}. Plain data in, plain data out, so it runs on a worker and
 * in unit tests.
 *
 * <p>Minecraft sends a chunk as one whole column. A section can still lack content in three ways, told apart
 * here: it's blank although ground belongs there, its light data is missing, or its height map disagrees.
 */
public final class UndergroundAnalyzer {
    /** Hidden lights reported per chunk: a dozen torches in one room are one piece of news. */
    static final int MAX_LIGHTS = 6;
    /** How sure a clue is about players when nature or a structure accounts for it. */
    public static final float NATURAL = 0.05f;
    static final String LIT_ROOM = "Room outlined by its light";
    private static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";

    private UndergroundAnalyzer() {}

    /**
     * @param extras  light and heights, or null for a stored snapshot
     * @param report  what {@code ChunkAnalyzer} made of the same blocks
     * @param masking which of the blocks can be relied on
     * @param emits   whether a block id gives off light in any of its states
     */
    public static UndergroundReport analyze(int cx, int cz, long time, String dimension, BlockVolume v, Masking masking, ChunkExtras extras, ChunkReport report, Predicate<String> emits) {
        boolean remembered = extras == null;
        int count = v.height / 16;
        if (extras == null) extras = ChunkExtras.none(count);
        String[] palette = v.palette();
        BlockTraits.Traits[] traits = new BlockTraits.Traits[palette.length];
        boolean[] deep = new boolean[palette.length], air = new boolean[palette.length];
        int bedrockId = -1;
        for (int i = 0; i < palette.length; i++) {
            traits[i] = BlockTraits.of(palette[i]);
            String name = palette[i].substring(palette[i].indexOf(':') + 1);
            deep[i] = name.equals("deepslate") || name.startsWith("deepslate_") && name.endsWith("_ore");
            air[i] = name.equals("air") || name.equals("cave_air") || name.equals("void_air");
            if (name.equals("bedrock")) bedrockId = i;
        }
        short[] cells = v.cells();
        boolean floored = dimension.equals(OVERWORLD) || dimension.equals(NETHER);
        // Lowest ground over the chunk. In a chunk with nothing in it, sea level stands in for it.
        int surface = Integer.MAX_VALUE;
        for (int c = 0; c < 256; c++) {
            int y = v.height - 1;
            while (y > 0 && !traits[cells[y << 8 | c]].host()) y--;
            if (traits[cells[y << 8 | c]].host()) surface = Math.min(surface, y + v.minY);
        }
        if (surface == Integer.MAX_VALUE) surface = floored ? 62 : v.minY;

        List<Section> sections = new ArrayList<>(count);
        int held = floored ? masking.held : 0;
        for (int s = 0; s < count; s++) {
            int solid = 0, fluid = 0, slate = 0, bedrock = 0, nothing = 0, first = cells[s << 12];
            boolean uniform = true, swapped = false;
            byte[] alongX = new byte[16], alongZ = new byte[16];
            int[] openX = new int[16], openZ = new int[16];
            for (int i = 0; i < 4096; i++) {
                int id = cells[s << 12 | i];
                uniform &= id == first;
                swapped |= masking.swapped(s << 12 | i);
                // Made-up air would otherwise look like a sponge of caves.
                Space space = masking.faked() && masking.notOpen(s << 12 | i) ? Space.SOLID : traits[id].space();
                if (space == Space.SOLID) solid++;
                else {
                    if (space == Space.FLUID) fluid++;
                    openX[(i >> 10) * 4 + ((i & 15) >> 2)]++;
                    openZ[(i >> 10) * 4 + ((i >> 4 & 15) >> 2)]++;
                }
                if (deep[id]) slate++;
                if (id == bedrockId) bedrock++;
                if (air[id]) nothing++;
            }
            for (int i = 0; i < 16; i++) {
                alongX[i] = (byte) (openX[i] * 100 / 256);
                alongZ[i] = (byte) (openZ[i] * 100 / 256);
            }
            int minY = v.minY + s * 16;
            boolean below = minY + 15 < surface, empty = nothing == 4096;
            // Natural rock always has some ore, gravel or tuff in a section this size.
            boolean filler = floored && masking.summary.ground() == Masking.Ground.FLOORED && below && uniform && traits[first].host();
            // Cut somewhere in the middle, a section still counts as held back if most of it is.
            boolean heldBack = below && held >= s * 16 + 8;
            Availability availability = heldBack || filler ? Availability.BLANK : empty ? Availability.AIR : swapped ? Availability.SWAPPED : below && masking.summary.cover() >= s * 16 + 8 ? Availability.COVERED : Availability.BLOCKS;
            byte[] light = extras.blockLight()[s];
            int brightest = light == null ? -1 : 0;
            if (light != null) for (byte b : light) brightest = Math.max(brightest, Math.max(b & 15, b >> 4 & 15));
            int changed = report == null || report.changes == null || report.changes.sections() == null ? 0 : report.changes.sections()[s];
            sections.add(new Section(minY, availability, solid / 4096f, fluid / 4096f, slate / 4096f, bedrock, brightest, extras.skyLight()[s], changed, alongX, alongZ));
        }

        int mismatches = 0;
        if (extras.heights() != null) {
            for (int c = 0; c < 256; c++) {
                int top = extras.heights()[c] - 1 - v.minY;
                if (top >= 0 && top < v.height && air[cells[top << 8 | c]]) mismatches++;
            }
        }
        List<Evidence> evidence = new ArrayList<>();
        int holes = floor(cx, cz, v, bedrockId, floored, sections, evidence);
        if (mismatches >= 16) {
            evidence.add(new Evidence(Evidence.Kind.OBFUSCATED, "Heights don't match", mismatches + " columns should be higher than the blocks that were sent, so some blocks are being left out.", 0, 0.85f, null));
        }
        if (dimension.equals(OVERWORLD)) foreign(cx, cz, v, masking, traits, report, evidence);
        // The findings of the other analysis that lie below ground belong here too.
        if (report != null) for (Evidence e : report.evidence) {
            // Hidden blocks are clues of their own here.
            if (e.box() != null && e.box()[1] < surface && !e.title().contains("hidden block")) evidence.add(e);
        }
        List<Clue> clues = new ArrayList<>();
        lights(cx, cz, time, dimension, v, extras, emits, surface, report, clues, evidence);
        hidden(time, dimension, extras.orphans(), report, clues);
        return new UndergroundReport(cx, cz, time, v.minY, surface, List.copyOf(sections), extras.heights() != null, mismatches, holes, List.copyOf(evidence), List.copyOf(clues), remembered);
    }

    /** Chests and the like without their blocks. Those of structures are kept as a note; the rest say more the more there are. */
    private static void hidden(long time, String dimension, List<ChunkExtras.Orphan> orphans, ChunkReport report, List<Clue> clues) {
        Map<String, Integer> all = new HashMap<>();
        for (ChunkExtras.Orphan o : orphans) all.merge(o.type(), 1, Integer::sum);
        java.util.function.Predicate<ChunkExtras.Orphan> own = o -> !o.type().equals("piston") && !(report != null && report.spots.stream().anyMatch(s -> s.x() == o.x() && s.y() == o.y() && s.z() == o.z())) && (BlockTraits.listed(o.type()) == 0 || report != null && report.explains(o.type(), all.get(o.type())));
        long left = orphans.stream().filter(own.negate()).count();
        for (ChunkExtras.Orphan o : orphans) {
            // Where the seed is known there's nothing to guess.
            Boolean brings = report == null || o.type().equals("piston") ? null : report.brings(o.x(), o.y(), o.z(), o.type());
            boolean natural = brings == null ? own.test(o) : brings || BlockTraits.listed(o.type()) == 0;
            // One lost chest is as likely a treasure's or a stronghold's.
            float sure = natural ? NATURAL : brings != null || BlockTraits.base(o.type()) ? 0.9f : left >= 6 ? 0.8f : left >= 3 ? 0.6f : 0.3f;
            clues.add(new Clue(Clue.Kind.HIDDEN, time, dimension, o.x(), o.y(), o.z(), sure, 1,
                "The server listed a " + o.type().replace('_', ' ') + " here, but the block it sent is something else." + (natural ? " Generation puts it there." : brings != null ? " The seed doesn't put one there." : "")));
        }
    }

    /** The lowest layer of the Overworld and the Nether is solid bedrock; a gap in it was made. */
    private static int floor(int cx, int cz, BlockVolume v, int bedrock, boolean floored, List<Section> sections, List<Evidence> evidence) {
        if (!floored || sections.getFirst().availability() == Availability.BLANK || sections.getFirst().availability() == Availability.COVERED) return -1;
        int holes = 0;
        int[] box = {Integer.MAX_VALUE, v.minY, Integer.MAX_VALUE, Integer.MIN_VALUE, v.minY, Integer.MIN_VALUE};
        for (int c = 0; c < 256; c++) {
            if (v.cells()[c] == bedrock) continue;
            holes++;
            int x = cx * 16 + (c & 15), z = cz * 16 + (c >> 4);
            box[0] = Math.min(box[0], x);
            box[2] = Math.min(box[2], z);
            box[3] = Math.max(box[3], x);
            box[5] = Math.max(box[5], z);
        }
        if (holes > 0 && holes < 256) {
            evidence.add(new Evidence(Evidence.Kind.ROOM, "Hole in the bedrock", holes + (holes == 1 ? " block is" : " blocks are") + " missing from the bedrock floor, which generation always makes solid.", 0.8f, 0.95f, box));
        }
        return holes;
    }

    /** Things carried down into the deepslate. Structures that belong there are left out. */
    private static void foreign(int cx, int cz, BlockVolume v, Masking masking, BlockTraits.Traits[] traits, ChunkReport report, List<Evidence> evidence) {
        int top = Math.min(v.height, -8 - v.minY);
        if (top <= 0) return;
        String[] palette = v.palette();
        Map<String, Integer> all = new HashMap<>();
        int[] counts = new int[palette.length];
        for (int i = 0; i < v.cells().length; i++) if (!masking.swapped(i)) counts[v.cells()[i]]++;
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0) all.merge(palette[i].replace("minecraft:", ""), counts[i], Integer::sum);
        var structures = report != null ? report.structures : Structures.in(all);
        boolean[] odd = new boolean[palette.length];
        for (int i = 0; i < odd.length; i++) {
            String name = palette[i].replace("minecraft:", "");
            boolean carried = traits[i].placed() >= 0.3f || name.equals("cobblestone") || name.equals("cobbled_deepslate") || name.equals("netherrack");
            odd[i] = carried && structures.stream().noneMatch(s -> s.explains(name));
        }
        int[] kinds = new int[palette.length];
        int total = 0;
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int i = 0; i < top * 256; i++) {
            int id = v.cells()[i];
            if (!odd[id] || masking.swapped(i)) continue;
            kinds[id]++;
            total++;
            int[] p = {cx * 16 + (i & 15), v.minY + (i >> 8), cz * 16 + (i >> 4 & 15)};
            for (int k = 0; k < 3; k++) {
                box[k] = Math.min(box[k], p[k]);
                box[k + 3] = Math.max(box[k + 3], p[k]);
            }
        }
        // Lava meeting water leaves a few blocks of cobblestone by itself.
        if (total < 6) return;
        int most = 0;
        for (int i = 0; i < kinds.length; i++) if (kinds[i] > kinds[most]) most = i;
        evidence.add(new Evidence(Evidence.Kind.PLACED_BLOCKS, "Blocks that don't belong this deep", total + " blocks in the deepslate that generation doesn't put there, mostly " + palette[most].replace("minecraft:", "").replace('_', ' ') + ".",
            0.6f, Math.min(0.9f, 0.5f + total / 60f), box));
    }

    /**
     * Light spreads one level weaker with every block. So a lit spot that no neighbour outshines has to be the
     * source itself, and if the block sent for it can't glow, the server sent the light but not the block.
     */
    private static void lights(int cx, int cz, long time, String dimension, BlockVolume v, ChunkExtras extras, Predicate<String> emits, int surface, ChunkReport report, List<Clue> clues, List<Evidence> evidence) {
        byte[][] light = extras.blockLight();
        Boolean[] glows = new Boolean[v.palette().length];
        List<int[]> found = new ArrayList<>();
        for (int s = 0; s < light.length; s++) {
            if (light[s] == null || light[s].length == 0) continue;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = s * 16 + (i >> 8);
                // The neighbours of the outermost cells are in other chunks.
                if (x == 0 || x == 15 || z == 0 || z == 15 || y == 0 || y == v.height - 1) continue;
                int here = nibble(light[s], i);
                if (here < 4) continue;
                if (at(light, x - 1, y, z) > here || at(light, x + 1, y, z) > here || at(light, x, y - 1, z) > here || at(light, x, y + 1, z) > here
                    || at(light, x, y, z - 1) > here || at(light, x, y, z + 1) > here) continue;
                // A neighbour without any light data can't rule a source out there.
                if (missing(light, y - 1) || missing(light, y + 1)) continue;
                int id = v.id(x, y, z);
                if (glows[id] == null) glows[id] = emits.test(v.palette()[id]);
                if (!glows[id] && y + v.minY < surface) found.add(new int[] {cx * 16 + x, v.minY + y, cz * 16 + z, here});
            }
        }
        // The most telling first: a chunk can hold any amount of lava, and it mustn't crowd out a torch.
        // None of them lies at the edge of the chunk, so neither do the places around them.
        Levels levels = (x, y, z) -> at(light, x & 15, y - v.minY, z & 15);
        found.sort(Comparator.comparingDouble(p -> -telling(dimension, levels, p[0], p[1], p[2])));
        List<int[]> kept = new ArrayList<>();
        int[] room = null;
        for (int[] p : found) {
            if (kept.size() == MAX_LIGHTS) break;
            float sure = telling(dimension, levels, p[0], p[1], p[2]);
            if (sure == 0) break;
            // Trial chambers are lit by dozens of copper bulbs, ancient cities by lanterns.
            boolean own = report != null && report.lit(p[1]);
            if (own) sure = Math.min(sure, NATURAL);
            if (kept.stream().anyMatch(k -> near(k[0], k[1], k[2], p[0], p[1], p[2]))) continue;
            kept.add(p);
            if (room == null && !own) room = litRoom(light, p[0] & 15, p[1] - v.minY, p[2] & 15);
            String cause = p[3] == 14 ? sure > 0.5f ? "It stands on solid ground and is as bright as a torch." : "A torch on a wall is that bright, and so are glow berries."
                : p[3] == 15 ? sure < 0.5f ? "Most likely lava: a spring in the rock, or a pool this deep." : "It's a single block in an open space, like a lantern. Lava usually comes in pools." : sure < 0.5f ? "Most likely nothing: Minecraft worked the light out again without knowing the blocks." : "Soul torches and lit furnaces are that bright.";
            clues.add(new Clue(Clue.Kind.LIGHT, time, dimension, p[0], p[1], p[2], sure, 1, "Light level " + p[3] + " starts here, but the block that was sent doesn't glow. " + (own ? "A structure with lights of its own is close by." : cause)));
        }
        if (room != null) {
            int[] box = {cx * 16 + room[0], v.minY + room[1], cz * 16 + room[2], cx * 16 + room[3], v.minY + room[4], cz * 16 + room[5]};
            evidence.add(new Evidence(Evidence.Kind.ROOM, LIT_ROOM, "The blocks weren't sent, but light stops at walls. It fills a space of "
                + (room[3] - room[0] + 1) + " x " + (room[4] - room[1] + 1) + " x " + (room[5] - room[2] + 1) + " with straight sides.", 0.9f, 0.9f, box));
        }
    }

    /** Whether two lights are close enough to be taken for one. */
    static boolean near(int x0, int y0, int z0, int x1, int y1, int z1) {
        return Math.abs(x0 - x1) + Math.abs(y0 - y1) + Math.abs(z0 - z1) < 6;
    }

    /** The light from blocks at a place in the world. */
    @FunctionalInterface
    public interface Levels {
        int at(int x, int y, int z);
    }

    /**
     * How much a hidden light says about a player. Where the blocks are held back, so are the
     * lava, the lichen and the glow berries, and most lights down there are one of those.
     */
    public static float telling(String dimension, Levels light, int x, int y, int z) {
        int here = light.at(x, y, z);
        // Lichen, amethyst and the like. An ender chest is as dim, but can't be told apart from them.
        if (here < 10) return 0;
        boolean pool = light.at(x - 1, y, z) == here || light.at(x + 1, y, z) == here || light.at(x, y - 1, z) == here || light.at(x, y + 1, z) == here
            || light.at(x, y, z - 1) == here || light.at(x, y, z + 1) == here;
        if (pool) return 0;
        if (here == 15) return dimension.equals(NETHER) ? 0 : dimension.equals(OVERWORLD) && y <= -50 || spring(light, x, y, z) ? 0.1f : 0.5f;
        if (here < 14) return leftover(light, x, y, z, here) ? 0.1f : 0.5f;
        // No light right beside a source means a solid block. Glow berries hang down and have air below them.
        return light.at(x, y - 1, z) == 0 && light.at(x, y + 1, z) > 0 ? 0.8f : 0.1f;
    }

    /**
     * Whether this is no light but the remains of one. Beside a source it's one darker, or dark behind a solid side.
     * Anything between comes from Minecraft working light out again through blocks the server never sent.
     */
    private static boolean leftover(Levels light, int x, int y, int z, int here) {
        for (int l : new int[] {light.at(x - 1, y, z), light.at(x + 1, y, z), light.at(x, y - 1, z), light.at(x, y + 1, z), light.at(x, y, z - 1), light.at(x, y, z + 1)}) if (l > 0 && l < here - 1) return true;
        return false;
    }

    /**
     * Whether a light sits the way generation puts lava springs: in solid rock, open on exactly one side and
     * never above or below. A lantern in a room has more open sides, glowstone in a floor or ceiling another one.
     * Beside a source the light is one weaker or none. Anything between means Minecraft worked it out again
     * after a change, right through the blocks it doesn't know: such a picture has to be clearer to count. Rock is
     * always on top of a spring, but lava that has run out of it since can open up the sides and the bottom.
     */
    private static boolean spring(Levels light, int x, int y, int z) {
        int[] beside = {light.at(x - 1, y, z), light.at(x + 1, y, z), light.at(x, y, z - 1), light.at(x, y, z + 1), light.at(x, y - 1, z), light.at(x, y + 1, z)};
        int open = 0;
        boolean blurred = false;
        for (int l : beside) {
            if (l >= 14) open++;
            else if (l > 0) blurred = true;
        }
        return blurred ? open < 5 && (open < 3 || beside[5] < 14) : open == 1 && beside[4] == 0 && beside[5] == 0;
    }

    /** The space a source lights up {x0, y0, z0, x1, y1, z1}, if it has the straight sides of a room; or null. */
    private static int[] litRoom(byte[][] light, int x, int y, int z) {
        java.util.BitSet seen = new java.util.BitSet();
        java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
        int start = BlockVolume.index(x, y, z), size = 0, height = light.length * 16;
        open.add(start);
        seen.set(start);
        int[] b = {x, y, z, x, y, z};
        while (!open.isEmpty()) {
            int i = open.poll(), px = i & 15, pz = i >> 4 & 15, py = i >> 8;
            // Where the light has almost run out there's no telling what comes after.
            if (at(light, px, py, pz) < 2) return null;
            size++;
            b[0] = Math.min(b[0], px);
            b[1] = Math.min(b[1], py);
            b[2] = Math.min(b[2], pz);
            b[3] = Math.max(b[3], px);
            b[4] = Math.max(b[4], py);
            b[5] = Math.max(b[5], pz);
            for (int d = 0; d < 6; d++) {
                int nx = px + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = pz + (d == 2 ? 1 : d == 3 ? -1 : 0), ny = py + (d == 4 ? 1 : d == 5 ? -1 : 0);
                if (nx < 0 || nx > 15 || nz < 0 || nz > 15 || ny < 0 || ny >= height || at(light, nx, ny, nz) == 0) continue;
                int n = BlockVolume.index(nx, ny, nz);
                if (seen.get(n)) continue;
                seen.set(n);
                open.add(n);
            }
        }
        int w = b[3] - b[0] + 1, tall = b[4] - b[1] + 1, d = b[5] - b[2] + 1;
        boolean cutOff = b[0] == 0 || b[2] == 0 || b[3] == 15 || b[5] == 15;
        return w >= 3 && d >= 3 && tall >= 2 && w * tall * d >= 18 && size >= w * tall * d * (cutOff ? 0.95 : 0.85) ? b : null;
    }

    private static boolean missing(byte[][] light, int y) {
        return light[y >> 4] == null;
    }

    private static int at(byte[][] light, int x, int y, int z) {
        byte[] section = light[y >> 4];
        return section == null || section.length == 0 ? 0 : nibble(section, (y & 15) << 8 | z << 4 | x);
    }

    private static int nibble(byte[] data, int i) {
        return data[i >> 1] >> ((i & 1) << 2) & 15;
    }
}

package unity.world.analysis;

import java.util.Arrays;
import java.util.BitSet;
import unity.world.analysis.BlockTraits.Space;
import unity.world.analysis.BlockTraits.Traits;
import unity.world.chunks.BlockVolume;

/**
 * Which of a chunk's blocks can be relied on. Servers that guard against x-ray leave the real ground out in
 * one of three ways, and each asks for something else:
 *
 * <ul>
 * <li>Everything below some height is <b>held back</b> and sent as air, or as plain rock. Nothing at all can
 * be concluded from those layers.
 * <li>Buried blocks are <b>swapped</b> for random ones, mostly ores. Whatever touches open space is still real,
 * and so is the open space itself: caves, tunnels and rooms can be read as always.
 * <li>Every block is <b>covered</b>: sent as one and the same rock, water, chests and torches too, while the air
 * between them stays. Shapes are real, and nothing else is.
 * </ul>
 *
 * This only tells real from made up. What was left out isn't in the data, and is never guessed at.
 */
public final class Masking {
    /** What to expect at the bottom of the world. */
    public enum Ground {
        /** Bedrock with natural ground on it: the Overworld and the Nether. */
        FLOORED,
        /** A flat world, whose layers really are one kind of block each. */
        LAYERED,
        /** The End and others with nothing below. */
        VOID
    }

    /** What stands in for the ground that's held back. */
    public enum Filler { NONE, AIR, ROCK }

    /**
     * The outcome, small enough to keep for thousands of chunks.
     *
     * @param ground what the world's floor is like
     * @param held   layers from the bottom up that nothing may be concluded from
     * @param filler what they were sent as, or NONE when it's just the void
     * @param faked  layers from the bottom up in which buried blocks are made up
     * @param air    whether some of what's made up is air
     * @param bare   whether there's plenty of rock without a single buried ore, which generation never leaves
     * @param cover  layers from the bottom up in which every block was sent as the same rock, and only air as it is
     */
    public record Summary(Ground ground, int minY, int held, Filler filler, int faked, boolean air, boolean bare, int cover) {
        /** Whether the server held the real block at this height back. */
        public boolean hides(int y) {
            return filler != Filler.NONE && y < minY + held;
        }

        public boolean fakes(int y) {
            return y < minY + faked;
        }

        /** Whether only the shape of what's at this height was sent. */
        public boolean covers(int y) {
            return y < minY + cover;
        }

        /** The highest y that's held back, or below the world when nothing is. */
        public int top() {
            return filler == Filler.NONE ? minY - 1 : minY + held - 1;
        }

        /**
         * Whether one block turning into another is the server showing what was there all along, rather than
         * something that happened.
         */
        public boolean reveals(int y, String before, String after) {
            if (hides(y) || covers(y)) return true;
            if (!fakes(y)) return false;
            boolean was = BlockTraits.of(before).space() == Space.SOLID, is = BlockTraits.of(after).space() == Space.SOLID;
            return is && (was || air);
        }
    }

    /** Fewer plain layers than this can be natural. The Nether has far less variety near its floor. */
    static final int PLAIN = 24, PLAIN_NETHER = 48;
    /** Ore above this share of the rock isn't natural: generation leaves 1 to 2 percent. */
    private static final double ORE = 0.06;
    /** Made-up air comes in crumbs. Open space smaller than this isn't taken for a cave where air is made up. */
    private static final int CRUMB = 24, LUMP = 120;

    private static final int[] SIDES = {1, -1, 16, -16, 256, -256};

    public final Summary summary;
    public final int held;
    /** Up to which layer this chunk alone shows that buried blocks are swapped, or 0. */
    public final int own;
    /** Share of the rock that's ore, 0 to 1. */
    public final double ores;
    /** Cells whose block is made up or could be, and made-up air. Null when nothing is swapped. */
    private final BitSet swapped, crumbs;
    /** When the blocks were really sent, in milliseconds, if that was before the last time. 0 when it's all from now. */
    public final long since;

    private Masking(int own, Summary summary, double ores, BitSet swapped, BitSet crumbs) {
        this(own, summary, ores, swapped, crumbs, 0);
    }

    private Masking(int own, Summary summary, double ores, BitSet swapped, BitSet crumbs, long since) {
        this.since = since;
        this.own = own;
        this.summary = summary;
        held = summary.held;
        this.ores = ores;
        this.swapped = swapped;
        this.crumbs = crumbs;
    }

    /**
     * The same for a chunk that was filled up with what the server showed of it before.
     *
     * @param sent what of it the server hides now
     */
    public Masking recalled(Summary sent, long since) {
        return new Masking(own, sent, ores, swapped, crumbs, since);
    }

    /** Whether the block sent for a cell is, or may be, swapped for another. Counts from the bottom of the world, like {@link BlockVolume#index}. */
    public boolean swapped(int cell) {
        return swapped != null && swapped.get(cell);
    }

    /** Whether a cell only looks open. */
    public boolean notOpen(int cell) {
        return cell < held << 8 || crumbs != null && crumbs.get(cell);
    }

    public boolean faked() {
        return swapped != null;
    }

    public static Masking of(BlockVolume v) {
        return of(v, Ground.FLOORED);
    }

    public static Masking of(BlockVolume v, Ground ground) {
        return of(v, ground, 0);
    }

    /**
     * @param usual up to which layer this server swaps buried blocks, going by other chunks, or 0. Under a lake or a
     *              deep layer of soil there's too little rock to tell from one chunk alone
     */
    public static Masking of(BlockVolume v, Ground ground, int usual) {
        String[] palette = v.palette();
        Traits[] traits = new Traits[palette.length];
        for (int i = 0; i < palette.length; i++) traits[i] = BlockTraits.of(palette[i]);
        int held = v.blankLayers();
        Filler filler = held > 0 && ground == Ground.FLOORED ? Filler.AIR : Filler.NONE;
        if (held == 0 && ground == Ground.FLOORED) {
            held = plain(v, traits);
            if (held > 0) filler = Filler.ROCK;
        }

        int cover = ground == Ground.FLOORED && filler != Filler.AIR ? cover(v, traits) : 0;
        // Deep down there may just be no cave. If it goes on in the same way around open space further up, that space is real.
        if (cover >= held + 8) {
            held = 0;
            filler = Filler.NONE;
        } else cover = 0;

        short[] cells = v.cells();
        int sections = v.height / 16, top = 0;
        long rock = 0, found = 0, pale = 0;
        int[] stone = new int[sections], ores = new int[sections];
        boolean[] host = new boolean[palette.length], ore = new boolean[palette.length], plain = new boolean[palette.length];
        int end = -1;
        for (int i = 0; i < palette.length; i++) {
            host[i] = traits[i].host();
            ore[i] = traits[i].ore() != null;
            if (palette[i].equals("minecraft:end_stone")) end = i;
            plain[i] = palette[i].equals("minecraft:stone") || palette[i].equals("minecraft:deepslate") || palette[i].equals("minecraft:netherrack");
        }
        for (int i = held << 8; i < cells.length; i++) {
            int id = cells[i];
            if (!host[id]) continue;
            rock++;
            if (id == end) pale++;
            if (ore[id]) ores[i >> 12]++;
            else if (plain[id]) stone[i >> 12]++;
        }
        // The End has no ore at all. Whatever turns up between its stone was put there to mislead.
        boolean none = ground == Ground.VOID && pale > rock / 2;
        for (int s = 0; s < sections; s++) {
            found += ores[s];
            if (none && ores[s] > 0) top = (s + 1) * 16;
            // Measured against stone alone: near the surface most of a section is soil, which stays as it is.
            if (ores[s] >= 8 && ores[s] > stone[s] * ORE) top = (s + 1) * 16;
        }
        double share = rock == 0 ? 0 : (double) found / rock;
        none &= found >= 3;
        boolean scarce = none || rock <= 4000 && usual > 0;
        int own = none || rock > 4000 && share > ORE ? Math.min(top, v.height) : 0;
        if (scarce || share > ORE) top = Math.max(top, usual);
        if (!scarce && (rock <= 4000 || share <= ORE)) return new Masking(0, new Summary(ground, v.minY, held, filler, 0, false, ground == Ground.FLOORED && rock > 8000 && !buriedOre(cells, traits, ore, held << 8), cover), share, null, null);

        // With the layer above, which is real, to see what opens into it.
        byte[] open = new byte[Math.min(top + 1, v.height) << 8];
        top = Math.min(top, v.height);
        for (int i = 0; i < open.length; i++) open[i] = traits[cells[i]].space() == Space.SOLID ? 0 : traits[cells[i]].space() == Space.OPEN && palette[cells[i]].endsWith("air") ? (byte) 1 : 2;
        BitSet crumbs = crumbs(open, held << 8, top << 8);
        if (crumbs != null) for (int i = crumbs.nextSetBit(0); i >= 0; i = crumbs.nextSetBit(i + 1)) open[i] = 0;
        BitSet swapped = new BitSet(open.length);
        for (int i = held << 8; i < top << 8; i++) if (open[i] == 0 && buried(open, i)) swapped.set(i);
        return new Masking(own, new Summary(ground, v.minY, held, filler, top, crumbs != null, false, cover), share, swapped, crumbs);
    }

    /**
     * How many layers from the bottom up are one kind of rock each, bedrock aside. Natural ground has ore,
     * gravel, tuff or a cave in nearly every layer. A few blocks may have come through later as single changes, and
     * water and lava that got going.
     *
     * <p>Some servers mix the rocks of the area to make it look real, but fill in four by four blocks at a time. No
     * vein, cave or tunnel keeps to such a grid, so each of its squares may be another rock.
     */
    private static int plain(BlockVolume v, Traits[] traits) {
        short[] cells = v.cells();
        String[] palette = v.palette();
        int bedrock = -1;
        for (int i = 0; i < palette.length; i++) if (palette[i].equals("minecraft:bedrock")) bedrock = i;
        boolean[] flows = new boolean[palette.length];
        for (int i = 0; i < flows.length; i++) flows[i] = BlockVolume.flows(palette[i]);
        int[] counts = new int[palette.length];
        int plain = 0, strange = 0, empty = 0, skipped = 0;
        boolean nether = false;
        for (int y = 0; y < v.height; y++) {
            Arrays.fill(counts, 0);
            for (int i = y << 8; i < y + 1 << 8; i++) counts[cells[i]]++;
            int most = bedrock, flowing = 0;
            for (int i = 0; i < counts.length; i++) if (flows[i]) flowing += counts[i];
            for (int i = 0; i < counts.length; i++) if (i != bedrock && counts[i] > 0 && (most == bedrock || counts[i] > counts[most])) most = i;
            int others = 0;
            for (int patch = 0; patch < 16; patch++) others += others(cells, y << 8 | (patch >> 2) << 6 | (patch & 3) << 2, bedrock, flows, traits);
            // Servers don't bother to fill a section that's all air. Only rock on top of it says it belongs to what's hidden.
            if (plain > 0 && most >= 0 && counts[most] == 256 && traits[most].space() == Space.OPEN) {
                empty++;
                continue;
            }
            if (most < 0 || !traits[most].host() || traits[most].ore() != null || others > 8 || flowing > BlockVolume.FLOWING) break;
            strange += others;
            nether |= palette[most].equals("minecraft:netherrack");
            if (others == 0 && strange <= y / 8) {
                plain = y + 1;
                skipped = empty;
            }
        }
        return plain - skipped >= (nether ? PLAIN_NETHER : PLAIN) ? plain : 0;
    }

    /** How many of four by four blocks, from this cell on, aren't the rock most of them are, bedrock and what flows aside. */
    private static int others(short[] cells, int from, int bedrock, boolean[] flows, Traits[] traits) {
        int most = -1, best = 0, all = 0;
        for (int i = 0; i < 16; i++) {
            int id = cells[from + ((i >> 2) << 4) + (i & 3)];
            if (id == bedrock || flows[id]) continue;
            all++;
            if (id == most) continue;
            int n = 1;
            for (int k = i + 1; k < 16; k++) if (cells[from + ((k >> 2) << 4) + (k & 3)] == id) n++;
            if (n > best) {
                best = n;
                most = id;
            }
        }
        return most < 0 ? 0 : traits[most].host() && traits[most].ore() == null ? all - best : all;
    }

    /**
     * How many layers from the bottom up have nothing but one plain rock and air in them, bedrock aside. Natural ground
     * always has something else in it, if only the water and lava in its caves.
     */
    private static int cover(BlockVolume v, Traits[] traits) {
        short[] cells = v.cells();
        String[] palette = v.palette();
        boolean[] air = new boolean[palette.length], rock = new boolean[palette.length];
        int bedrock = -1;
        for (int i = 0; i < palette.length; i++) {
            air[i] = traits[i].space() == Space.OPEN && palette[i].endsWith("air");
            rock[i] = traits[i].host() && traits[i].ore() == null;
            if (palette[i].equals("minecraft:bedrock")) bedrock = i;
        }
        int[] counts = new int[palette.length];
        int layers = 0, strange = 0, total = 0, kind = -1;
        for (int y = 0; y < v.height; y++) {
            Arrays.fill(counts, 0);
            for (int i = y << 8; i < y + 1 << 8; i++) counts[cells[i]]++;
            // It's one block for the whole world.
            if (kind < 0) for (int i = 0; i < counts.length; i++) if (rock[i] && i != bedrock && counts[i] > 0 && (kind < 0 || counts[i] > counts[kind])) kind = i;
            for (int i = 0; i < counts.length; i++) if (i != kind && i != bedrock && !air[i]) strange += counts[i];
            // A few blocks may have been shown by themselves since.
            if (strange > 4) break;
            if (kind < 0 || counts[kind] == 0) continue;
            total += counts[kind];
            layers = y + 1;
        }
        return kind >= 0 && layers >= (palette[kind].equals("minecraft:netherrack") ? PLAIN_NETHER : PLAIN) && total >= 3000 ? layers : 0;
    }

    /** Whether any ore lies in the rock without touching open space. The chunk's edge is left out, as what's beyond isn't known. */
    private static boolean buriedOre(short[] cells, Traits[] traits, boolean[] ore, int from) {
        for (int i = Math.max(256, from); i < cells.length - 256; i++) {
            if (!ore[cells[i]] || (i & 15) == 0 || (i & 15) == 15 || (i >> 4 & 15) == 0 || (i >> 4 & 15) == 15) continue;
            boolean closed = true;
            for (int side : SIDES) closed &= traits[cells[i + side]].space() == Space.SOLID;
            if (closed) return true;
        }
        return false;
    }

    /** Whether every side of a cell is closed, as far as this chunk shows. */
    private static boolean buried(byte[] open, int i) {
        int x = i & 15, z = i >> 4 & 15;
        return (x == 0 || open[i - 1] == 0) && (x == 15 || open[i + 1] == 0) && (z == 0 || open[i - 16] == 0) && (z == 15 || open[i + 16] == 0)
            && (i < 256 || open[i - 256] == 0) && (i + 256 >= open.length || open[i + 256] == 0);
    }

    /** Air that's made up: too many tiny pockets for any cave system. Null when there isn't any. */
    private static BitSet crumbs(byte[] open, int from, int to) {
        int single = 0, solid = 0;
        for (int i = from; i < to; i++) {
            if (open[i] == 0) solid++;
            else if (open[i] == 1 && buried(open, i)) single++;
        }
        if (single < 32 || single < solid * 0.004) return null;
        // The more air there is among it, the more of it hangs together.
        int least = single > solid * 0.05 ? LUMP : CRUMB;
        BitSet out = new BitSet(open.length), seen = new BitSet(open.length);
        int[] line = new int[open.length];
        for (int start = from; start < to; start++) {
            if (open[start] != 1 || seen.get(start)) continue;
            int size = 1;
            boolean large = false;
            line[0] = start;
            seen.set(start);
            for (int n = 0; n < size; n++) {
                int i = line[n], x = i & 15, z = i >> 4 & 15;
                // It goes on above what's made up.
                if (i >= to) large = true;
                for (int side = 0; side < 6; side++) {
                    int next = switch (side) {
                        case 0 -> x > 0 ? i - 1 : -1;
                        case 1 -> x < 15 ? i + 1 : -1;
                        case 2 -> z > 0 ? i - 16 : -1;
                        case 3 -> z < 15 ? i + 16 : -1;
                        case 4 -> i - 256;
                        default -> i + 256 < open.length ? i + 256 : -1;
                    };
                    if (next < from || open[next] == 0) continue;
                    // Torches, water and the like are never made up.
                    if (open[next] == 2) large = true;
                    else if (!seen.get(next)) {
                        seen.set(next);
                        line[size++] = next;
                    }
                }
            }
            if (!large && size < least) for (int n = 0; n < size; n++) out.set(line[n]);
        }
        return out;
    }
}

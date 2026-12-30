package unity.world.analysis;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/**
 * The game's own building pieces, as open and filled cells. Where a server sends no blocks, a trial chamber can still
 * be told by its shape: one of its rooms lies there cell for cell.
 */
public final class Blueprints {
    /** What can be told this way. */
    public static final Set<Structures> KNOWN = EnumSet.of(Structures.TRIAL_CHAMBER, Structures.ANCIENT_CITY);
    /** Nothing to compare with. */
    public static final Blueprints NONE = new Blueprints();

    private static final byte FILLED = 0, OPEN = 1, UNKNOWN = 3;
    /** A piece smaller than this fits everywhere. */
    private static final int SMALL = 100, FACES = 40;
    /** How much of a piece's surface has to be there. Trial chambers got to 90 % and more, cities to 85, what people built to 40. */
    private static final double CHAMBER = 0.88, CITY = 0.80;
    /** How many cells may differ before it's no use to go on. Cities are run down, and caves run through them. */
    private static final double OFF = 0.12, CITY_OFF = 0.25;
    private static final int LOOKS = 97;

    /** What stands at a place in the world. */
    interface World {
        /** 0 for rock, 1 for open, 3 where nothing was sent. */
        int at(int x, int y, int z);
    }

    /**
     * A piece found in the world.
     *
     * @param match how much of its surface is really there, up to 1
     * @param box   where it lies, in world coordinates, both ends included
     */
    public record Fit(Structures of, String piece, float match, int[] box) {}

    private record Piece(Structures of, String name, int wide, int tall, int deep, byte[] cells) {
        int at(int x, int y, int z) {
            return x < 0 || y < 0 || z < 0 || x >= wide || y >= tall || z >= deep ? UNKNOWN : cells[(y * deep + z) * wide + x];
        }

        Piece turned() {
            byte[] out = new byte[cells.length];
            for (int y = 0; y < tall; y++) for (int z = 0; z < deep; z++) for (int x = 0; x < wide; x++) out[(y * wide + x) * deep + deep - 1 - z] = cells[(y * deep + z) * wide + x];
            return new Piece(of, name, deep, tall, wide, out);
        }

        /** Whether a flat ceiling ends in a corner here, as {@link EdgeFinder} would see it. */
        boolean corner(int x, int y, int z, int sx, int sz) {
            for (int i = 0; i < 2; i++) {
                if (at(x + sx, y, z - i * sz) != FILLED || at(x - i * sx, y, z + sz) != FILLED || at(x - i * sx, y + 1, z) != FILLED || at(x, y + 1, z - i * sz) != FILLED) return false;
            }
            return at(x - sx, y, z) == OPEN && at(x, y, z - sz) == OPEN;
        }
    }

    private record Spot(Piece piece, int x, int y, int z) {}

    /** Every corner of a ceiling in every piece, by which way it points. */
    private final List<List<Spot>> spots = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());

    /** Adds a piece as the game has it on file. */
    public void add(Structures of, String name, InputStream in) throws IOException {
        CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.create(64L << 20));
        ListTag size = tag.getListOrEmpty("size"), palette = tag.contains("palette") ? tag.getListOrEmpty("palette") : tag.getListOrEmpty("palettes").getListOrEmpty(0);
        int wide = size.getIntOr(0, 0), tall = size.getIntOr(1, 0), deep = size.getIntOr(2, 0);
        if (wide * tall * deep < SMALL) return;
        byte[] kinds = new byte[palette.size()];
        for (int i = 0; i < kinds.length; i++) {
            String block = palette.getCompoundOrEmpty(i).getStringOr("Name", "");
            kinds[i] = block.endsWith("structure_void") || block.endsWith("jigsaw") || block.endsWith("structure_block") ? UNKNOWN : block.endsWith("air") ? OPEN : FILLED;
        }
        byte[] cells = new byte[wide * tall * deep];
        // A city's pieces don't list their air.
        Arrays.fill(cells, of == Structures.ANCIENT_CITY ? OPEN : UNKNOWN);
        for (var block : tag.getListOrEmpty("blocks")) {
            if (!(block instanceof CompoundTag b)) continue;
            ListTag pos = b.getListOrEmpty("pos");
            cells[(pos.getIntOr(1, 0) * deep + pos.getIntOr(2, 0)) * wide + pos.getIntOr(0, 0)] = kinds[b.getIntOr("state", 0)];
        }
        Piece piece = new Piece(of, name, wide, tall, deep, cells);
        for (int turn = 0; turn < 4; turn++, piece = piece.turned()) {
            for (int y = 1; y < piece.tall; y++) for (int z = 0; z < piece.deep; z++) for (int x = 0; x < piece.wide; x++) {
                if (piece.at(x, y, z) != OPEN) continue;
                for (int way = 0; way < 4; way++) if (piece.corner(x, y, z, (way & 1) * 2 - 1, (way & 2) - 1)) spots.get(way).add(new Spot(piece, x, y, z));
            }
        }
    }

    public boolean empty() {
        return spots.stream().allMatch(List::isEmpty);
    }

    /**
     * The piece that has the corner of a ceiling at a place, or null when there's none.
     *
     * @param sx on which side of the open cell the walls are, each 1 or -1
     */
    Fit fit(World world, int x, int y, int z, int sx, int sz) {
        Fit best = null;
        for (Spot s : spots.get((sx > 0 ? 1 : 0) | (sz > 0 ? 2 : 0))) {
            Piece p = s.piece;
            float match = match(world, p, x - s.x, y - s.y, z - s.z);
            if (match < (p.of == Structures.ANCIENT_CITY ? CITY : CHAMBER) || best != null && best.match >= match) continue;
            best = new Fit(p.of, p.name, match, new int[] {x - s.x, y - s.y, z - s.z, x - s.x + p.wide - 1, y - s.y + p.tall - 1, z - s.z + p.deep - 1});
        }
        return best;
    }

    /** How much of a piece's surface is there when it lies at a place. */
    private static float match(World world, Piece p, int ox, int oy, int oz) {
        int all = p.cells.length, step = Math.max(1, all / LOOKS), seen = 0, wrong = 0;
        // Most don't come near it, which a few cells show.
        for (int i = step / 2; i < all; i += step) {
            int is = p.cells[i];
            if (is == UNKNOWN) continue;
            int there = world.at(ox + i % p.wide, oy + i / p.wide / p.deep, oz + i / p.wide % p.deep);
            if (there == UNKNOWN) continue;
            seen++;
            if (is != there) wrong++;
        }
        if (wrong * 3 > seen) return 0;
        double most = all * (p.of == Structures.ANCIENT_CITY ? CITY_OFF : OFF);
        int faces = 0;
        seen = wrong = 0;
        for (int y = p.tall - 1; y >= 0; y--) for (int z = 0; z < p.deep; z++) for (int x = 0; x < p.wide; x++) {
            int is = p.at(x, y, z), there = is == UNKNOWN ? UNKNOWN : world.at(ox + x, oy + y, oz + z);
            if (there == UNKNOWN) continue;
            seen++;
            if (is == OPEN) {
                if (p.at(x, y + 1, z) == FILLED) faces++;
                if (p.at(x, y - 1, z) == FILLED) faces++;
                if (p.at(x - 1, y, z) == FILLED) faces++;
                if (p.at(x + 1, y, z) == FILLED) faces++;
                if (p.at(x, y, z - 1) == FILLED) faces++;
                if (p.at(x, y, z + 1) == FILLED) faces++;
            }
            if (is != there && ++wrong > most) return 0;
        }
        return seen < SMALL || faces < FACES ? 0 : 1 - (float) wrong / faces;
    }
}

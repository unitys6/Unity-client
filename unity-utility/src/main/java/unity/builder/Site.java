package unity.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A design at its place in the world, turned and mirrored as chosen. It never changes. */
public final class Site {
    public final Design design;
    /** The corner with the lowest coordinates. */
    public final BlockPos corner;
    /** Quarter turns to the right, 0 to 3. */
    public final int turns;
    public final boolean mirrored;
    /** Its size in the world: turned a quarter, width and depth change places. */
    public final int wide, high, deep;
    private final Piece[] pieces;
    private final short[] cells;

    public Site(Design design, BlockPos corner, int turns, boolean mirrored) {
        this(design, corner, turns, mirrored, null);
    }

    private Site(Design design, BlockPos corner, int turns, boolean mirrored, Site like) {
        this.design = design;
        this.corner = corner.immutable();
        this.turns = Math.floorMod(turns, 4);
        this.mirrored = mirrored;
        boolean aside = (this.turns & 1) == 1;
        wide = aside ? design.deep() : design.wide();
        deep = aside ? design.wide() : design.deep();
        high = design.high();
        if (like != null) {
            pieces = like.pieces;
            cells = like.cells;
            return;
        }
        Rotation rotation = Rotation.values()[this.turns];
        BlockState[] palette = design.palette();
        pieces = new Piece[palette.length];
        for (int i = 0; i < palette.length; i++) pieces[i] = Piece.of((mirrored ? palette[i].mirror(Mirror.FRONT_BACK) : palette[i]).rotate(rotation));
        cells = new short[design.cells().length];
        for (int i = 0; i < cells.length; i++) cells[turned(i)] = design.cells()[i];
    }

    /** The same one somewhere else, without working it all out again. */
    public Site at(BlockPos corner) {
        return corner.equals(this.corner) ? this : new Site(design, corner, turns, mirrored, this);
    }

    public int size() {
        return cells.length;
    }

    /** Which number a place of the design has here, turned and mirrored as this is. */
    public int turned(int cell) {
        int x = cell % design.wide(), z = cell / design.wide() % design.deep(), y = cell / (design.wide() * design.deep());
        int fx = mirrored ? design.wide() - 1 - x : x;
        int tx = switch (turns) {
            case 1 -> design.deep() - 1 - z;
            case 2 -> design.wide() - 1 - fx;
            case 3 -> z;
            default -> fx;
        };
        int tz = switch (turns) {
            case 1 -> fx;
            case 2 -> design.deep() - 1 - z;
            case 3 -> design.wide() - 1 - fx;
            default -> z;
        };
        return (y * deep + tz) * wide + tx;
    }

    /** The number of a place in here, or -1 outside. */
    public int index(int x, int y, int z) {
        x -= corner.getX();
        y -= corner.getY();
        z -= corner.getZ();
        return x < 0 || y < 0 || z < 0 || x >= wide || y >= high || z >= deep ? -1 : (y * deep + z) * wide + x;
    }

    public int index(BlockPos p) {
        return index(p.getX(), p.getY(), p.getZ());
    }

    public BlockPos pos(int index) {
        return new BlockPos(corner.getX() + index % wide, corner.getY() + index / (wide * deep), corner.getZ() + index / wide % deep);
    }

    public int layer(int index) {
        return index / (wide * deep);
    }

    public Piece piece(int index) {
        return pieces[cells[index] & 0xFFFF];
    }

    /** What goes there, or null outside of the design. */
    public Piece piece(BlockPos p) {
        int i = index(p);
        return i < 0 ? null : piece(i);
    }

    /** Its opposite corner. */
    public BlockPos far() {
        return corner.offset(wide - 1, high - 1, deep - 1);
    }

    /** Whether somebody with their feet there would be outside of it, beside it or on top. */
    boolean outside(Vec3 feet) {
        BlockPos p = BlockPos.containing(feet), far = far();
        return p.getX() < corner.getX() || p.getZ() < corner.getZ() || p.getX() > far.getX() || p.getZ() > far.getZ() || p.getY() > far.getY();
    }
}

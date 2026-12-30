package unity.travel;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** What's around a flight: how far it's open in a direction, how high the ground is and where one can land. */
final class Sky {
    private static final Minecraft mc = Minecraft.getInstance();
    static final int NONE = Integer.MIN_VALUE;
    private final Terrain world = Ground.live();
    /** Whether there's a roof over everything, as in the Nether. */
    final boolean roofed = mc.level.dimensionType().hasCeiling();
    final int bottom = mc.level.getMinY();
    /** Under the bedrock roof. */
    final int lid = roofed ? bottom + mc.level.dimensionType().logicalHeight() - 6 : Integer.MAX_VALUE;

    static boolean received(double x, double z) {
        return Ground.received((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4) != null;
    }

    private boolean free(double x, double y, double z) {
        int cell = world.cell((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        return Cells.top(cell) == 0 && (cell & (Cells.WATER | Cells.LAVA | Cells.DANGER | Cells.UNKNOWN)) == 0 && y < lid;
    }

    /** How far somebody gliding fits through in a direction. Ground that wasn't received isn't open. */
    double open(Vec3 from, Vec3 way, double most) {
        double flat = Math.max(1e-6, Math.hypot(way.x, way.z)), sx = -way.z / flat * 1.2, sz = way.x / flat * 1.2;
        // Across the way both sideways and upward, also when it's steep.
        double ux = -way.x / flat * way.y * 1.2, uy = Math.min(1, flat) * 1.2, uz = -way.z / flat * way.y * 1.2;
        for (double d = 1; d <= most; d++) {
            double x = from.x + way.x * d, y = from.y + way.y * d, z = from.z + way.z * d;
            if (!free(x, y, z) || !free(x + sx, y, z + sz) || !free(x - sx, y, z - sz) || !free(x + ux, y + uy, z + uz) || !free(x - ux, y - uy, z - uz)) return d - 1;
        }
        return most;
    }

    /** The first free height over whatever is highest there and under {@code from}, or {@link #NONE} over the void and where nothing was received. */
    int surface(int x, int z, int from) {
        if (Ground.received(x >> 4, z >> 4) == null) return NONE;
        if (!roofed) {
            int top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (top <= from) return top <= bottom ? NONE : top;
        }
        for (int y = from; y >= bottom; y--) {
            int cell = world.cell(x, y, z);
            if (Cells.top(cell) > 0 || (cell & (Cells.WATER | Cells.LAVA)) != 0) return y + 1;
        }
        return NONE;
    }

    int ceiling(int x, int z, int from, int most) {
        for (int y = from; y < from + most; y++) if (y >= lid || Cells.top(world.cell(x, y, z)) > 0) return y;
        return from + most;
    }

    /** How bad a landing there would be, or infinite. */
    private double rate(int x, int top, int z, int from) {
        // Coming down takes some room, and most places are out for want of it or for what's there.
        if (deadly(x, top, z) || ceiling(x, z, top, 14) < top + 14) return Double.POSITIVE_INFINITY;
        double bad = 0;
        for (int dx = -2; dx <= 2; dx += 2) for (int dz = -2; dz <= 2; dz += 2) {
            int here = dx == 0 && dz == 0 ? top : surface(x + dx, z + dz, from);
            if (here == NONE) return Double.POSITIVE_INFINITY;
            int floor = world.cell(x + dx, here - 1, z + dz), on = world.cell(x + dx, here, z + dz);
            if (((floor | on) & (Cells.LAVA | Cells.DANGER | Cells.UNKNOWN)) != 0) return Double.POSITIVE_INFINITY;
            bad += Math.min(8, Math.abs(here - top)) * 1.5;
            if ((floor & Cells.WATER) != 0) bad += 2;
        }
        if (mc.level.getBlockState(new BlockPos(x, top - 1, z)).getBlock() instanceof LeavesBlock) bad += 20;
        return bad;
    }

    BlockPos landing(double px, double pz, int from, int reach) {
        return landing(px, Double.NaN, pz, from, reach);
    }

    /** The best place to land near a point, or null. Where its height is known, the ground far below something that floats isn't near it. */
    BlockPos landing(double px, double py, double pz, int from, int reach) {
        BlockPos best = null;
        double least = Double.POSITIVE_INFINITY;
        int cx = (int) Math.floor(px), cz = (int) Math.floor(pz);
        for (int dx = -reach; dx <= reach; dx += 2) for (int dz = -reach; dz <= reach; dz += 2) {
            double off = Math.hypot(dx, dz);
            if (off > reach || off >= least || off > 10 && ((dx | dz) & 3) != 0) continue;
            int top = surface(cx + dx, cz + dz, from);
            if (top == NONE) continue;
            double score = off + rate(cx + dx, top, cz + dz, from) + (Double.isNaN(py) ? 0 : Math.clamp((Math.abs(top - py) - 10) * 2, 0, 80));
            if (score < least) {
                least = score;
                best = new BlockPos(cx + dx, top, cz + dz);
            }
        }
        return best;
    }

    /** A good height to fly at over what lies ahead, or {@link #NONE} where there's nothing. */
    int cruise(Vec3 me, double dx, double dz, double far) {
        int most = NONE;
        if (roofed) {
            int sum = 0, count = 0;
            for (int d = 0; d <= 24; d += 12) {
                int x = (int) Math.floor(me.x + dx * d), z = (int) Math.floor(me.z + dz * d), y = (int) Math.floor(me.y);
                if (Ground.received(x >> 4, z >> 4) == null || Cells.top(world.cell(x, y, z)) > 0) continue;
                int floor = surface(x, z, y), roof = ceiling(x, z, y, 40);
                sum += floor == NONE ? y : Math.min(floor + 18, (floor + roof) / 2);
                count++;
            }
            return count == 0 ? NONE : sum / count;
        }
        for (double d = 0; d <= far; d += 8) for (int side = -8; side <= 8; side += 8) {
            int x = (int) Math.floor(me.x + dx * d - dz * side), z = (int) Math.floor(me.z + dz * d + dx * side);
            most = Math.max(most, surface(x, z, mc.level.getMaxY() + 1));
        }
        return most == NONE ? NONE : most + 24;
    }

    boolean deadly(int x, int top, int z) {
        return top == NONE || ((world.cell(x, top - 1, z) | world.cell(x, top, z)) & (Cells.LAVA | Cells.DANGER)) != 0;
    }
}

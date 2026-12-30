package unity.craft;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.travel.Aim;

/**
 * How to put a block somewhere: which side of which block beside it to click, and where on it. Only sides that can be
 * seen and reached from where you stand.
 */
public record Place(BlockPos at, BlockPos against, Direction side, Vec3 point) {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Where on a side it looks, from its middle. */
    private static final double[][] SPOTS = {{0, 0}, {0.35, 0.35}, {-0.35, 0.35}, {0.35, -0.35}, {-0.35, -0.35}};

    /** Whether a block could go there as far as the world is concerned. */
    public static boolean free(BlockPos p) {
        return mc.level.getBlockState(p).canBeReplaced();
    }

    /** @return how to do it from there, or null when it can't be done */
    public static Place from(Vec3 eye, BlockPos at) {
        if (!free(at) || Vec3.atCenterOf(at).distanceToSqr(eye) > (Aim.REACH + 1) * (Aim.REACH + 1)) return null;
        for (Direction d : Direction.values()) {
            BlockPos against = at.relative(d);
            BlockState there = mc.level.getBlockState(against);
            if (there.canBeReplaced() || there.getShape(mc.level, against).isEmpty()) continue;
            Direction side = d.getOpposite();
            // From behind, a side isn't seen.
            Vec3 middle = Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(d.getUnitVec3i()).scale(0.5));
            if (eye.subtract(middle).dot(Vec3.atLowerCornerOf(side.getUnitVec3i())) <= 0.05) continue;
            for (double[] s : SPOTS) {
                Vec3 point = switch (d.getAxis()) {
                    case X -> middle.add(0, s[0], s[1]);
                    case Y -> middle.add(s[0], 0, s[1]);
                    case Z -> middle.add(s[0], s[1], 0);
                };
                if (eye.distanceToSqr(point) > Aim.REACH * Aim.REACH) continue;
                Vec3 into = point.add(Vec3.atLowerCornerOf(d.getUnitVec3i()).scale(0.05));
                BlockHitResult hit = mc.level.clip(new ClipContext(eye, into, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
                if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(against) && hit.getDirection() == side) return new Place(at, against, side, point);
            }
        }
        return null;
    }

    /** Whether nobody stands in the way, you included. */
    public boolean clear() {
        return mc.level.getEntities(null, new AABB(at)).stream().noneMatch(e -> e.blocksBuilding);
    }

    /** Whether the crosshair is where it has to be. */
    public boolean aimed() {
        BlockHitResult hit = Aim.block();
        return hit != null && hit.getBlockPos().equals(against) && hit.getDirection() == side;
    }
}

package unity.builder;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import unity.mixin.WallItemAccessor;

/**
 * "What would a click there do, if I looked that way?" It asks Minecraft's own rules for placing, so stairs, logs, doors
 * and everything else come out as they would for real. Nothing is placed by asking.
 */
final class Look extends BlockPlaceContext {
    private final float yaw, pitch;
    private final boolean sneaks;

    Look(ItemStack stack, BlockHitResult hit, float yaw, float pitch, boolean sneaks) {
        super(Minecraft.getInstance().level, Minecraft.getInstance().player, InteractionHand.MAIN_HAND, stack, hit);
        this.yaw = yaw;
        this.pitch = pitch;
        this.sneaks = sneaks;
        // It was asked before the angles were known. Slabs want to hear first that it's them who were clicked on.
        replaceClicked = true;
        replaceClicked = getLevel().getBlockState(hit.getBlockPos()).canBeReplaced(this);
    }

    static float yaw(Vec3 by) {
        return (float) Math.toDegrees(Math.atan2(-by.x, by.z));
    }

    static float pitch(Vec3 by) {
        return (float) -Math.toDegrees(Math.atan2(by.y, Math.hypot(by.x, by.z)));
    }

    /** The block that would be there afterwards, or null if none would. Who stands in the way isn't looked at. */
    BlockState gives() {
        if (!canPlace() || !(getItemInHand().getItem() instanceof BlockItem item)) return null;
        Level level = getLevel();
        BlockPos at = getClickedPos();
        if (!(item instanceof StandingAndWallBlockItem)) {
            BlockState s = item.getBlock().getStateForPlacement(this);
            return s != null && s.canSurvive(level, at) ? s : null;
        }
        Block wall = ((WallItemAccessor) item).unity$wall();
        Direction attached = ((WallItemAccessor) item).unity$attached();
        BlockState aside = wall.getStateForPlacement(this);
        for (Direction d : getNearestLookingDirections()) {
            if (d == attached.getOpposite()) continue;
            BlockState s = d == attached ? item.getBlock().getStateForPlacement(this) : aside;
            if (s == null || !s.canSurvive(level, at) || s.getBlock() instanceof WallHangingSignBlock sign && !sign.canPlace(s, level, at)) continue;
            return s;
        }
        return null;
    }

    // ------------------------------------------------------------ the angles it was asked about, instead of the player's

    @Override
    public Direction getHorizontalDirection() {
        return Direction.fromYRot(yaw);
    }

    @Override
    public float getRotation() {
        return yaw;
    }

    @Override
    public boolean isSecondaryUseActive() {
        return sneaks;
    }

    @Override
    public Direction getNearestLookingDirection() {
        return nearest(yaw, pitch)[0];
    }

    @Override
    public Direction getNearestLookingVerticalDirection() {
        return pitch < 0 ? Direction.UP : Direction.DOWN;
    }

    @Override
    public Direction[] getNearestLookingDirections() {
        Direction[] all = nearest(yaw, pitch);
        if (replaceClicked) return all;
        // The side that was clicked comes first.
        Direction to = getClickedFace().getOpposite();
        int i = 0;
        while (i < all.length && all[i] != to) i++;
        if (i > 0) {
            System.arraycopy(all, 0, all, 1, i);
            all[0] = to;
        }
        return all;
    }

    /** All six directions, beginning with the one that's looked at the most. The same order as Minecraft's. */
    static Direction[] nearest(float yaw, float pitch) {
        float up = pitch * Mth.DEG_TO_RAD, round = -yaw * Mth.DEG_TO_RAD, sinP = Mth.sin(up), cosP = Mth.cos(up), sinY = Mth.sin(round), cosY = Mth.cos(round);
        Direction x = sinY > 0 ? Direction.EAST : Direction.WEST, y = sinP < 0 ? Direction.UP : Direction.DOWN, z = cosY > 0 ? Direction.SOUTH : Direction.NORTH;
        float ax = Math.abs(sinY), ay = Math.abs(sinP), az = Math.abs(cosY), bx = ax * cosP, bz = az * cosP;
        if (ax > az) return ay > bx ? all(y, x, z) : bz > ay ? all(x, z, y) : all(x, y, z);
        return ay > bz ? all(y, z, x) : bx > ay ? all(z, x, y) : all(z, y, x);
    }

    private static Direction[] all(Direction a, Direction b, Direction c) {
        return new Direction[] {a, b, c, c.getOpposite(), b.getOpposite(), a.getOpposite()};
    }
}

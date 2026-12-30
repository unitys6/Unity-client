package unity.builder;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import unity.mixin.SentViewAccessor;

/**
 * One click that puts one block where the design wants it: what to hold, where to look, and whether to sneak or jump.
 *
 * @param at where the block goes
 * @param point where to look
 * @param sneaks because what's clicked would open otherwise
 * @param from where the eyes have to be for it
 * @param over over which edge to lean, or null
 */
public record Shot(BlockPos at, Piece piece, Vec3 point, boolean sneaks, From from, Direction over) {
    /** Just standing there; in the middle of a jump; or sneaking out over the edge of a block, as you'd build a bridge. */
    enum From { FLOOR, JUMP, EDGE }


    private static final Minecraft mc = Minecraft.getInstance();
    static final double STANDING = 1.62, SNEAKING = 1.27, HOP = 1.12;
    /** This much less than you could reach, for standing a little beside where it was worked out. */
    private static final double SLACK = 0.25;
    /** How far from the middle of a block you can lean over its edge, sneaking, and still stand on it. */
    static final double LEAN = 0.72;
    /** Where on a side it looks, from its middle, in halves of its size. */
    private static final double[][] SPOTS = {{0, 0}, {0.66, 0.66}, {-0.66, 0.66}, {0.66, -0.66}, {-0.66, -0.66}};

    /** How far away you can click on blocks here. */
    static double reach() {
        return Math.min(4.5, mc.player.blockInteractionRange());
    }

    boolean hops() {
        return from == From.JUMP;
    }

    static Shot find(Vec3 feet, From from, BlockPos at, Piece piece) {
        return find(feet, from, null, at, piece);
    }

    /**
     * Looks for a click that does it from a place to stand.
     *
     * @param over over which edge, for {@link From#EDGE}
     * @return the best one, or null when there's none
     */
    static Shot find(Vec3 feet, From from, Direction over, BlockPos at, Piece piece) {
        double reach = reach() - SLACK;
        Vec3 stood = from == From.JUMP ? feet.add(0, HOP, 0) : feet;
        if (Vec3.atCenterOf(at).distanceToSqr(stood.x, stood.y + STANDING, stood.z) > (reach + 0.9) * (reach + 0.9)) return null;
        BlockState now = mc.level.getBlockState(at);
        if (!now.canBeReplaced() && !now.is(piece.want().getBlock())) return null;
        if (piece.want().getBlock() instanceof FallingBlock && FallingBlock.isFree(mc.level.getBlockState(at.below()))) return null;
        ItemStack stack = new ItemStack(piece.item());
        Shot best = null;
        for (int sneak = from == From.EDGE ? 1 : 0; sneak < (from == From.JUMP ? 1 : 2); sneak++) {
            Vec3 eye = stood.add(0, sneak == 1 ? SNEAKING : STANDING, 0);
            AABB body = new AABB(stood.x - 0.3, stood.y, stood.z - 0.3, stood.x + 0.3, stood.y + (sneak == 1 ? 1.5 : 1.8), stood.z + 0.3);
            boolean again = piece.want().getBlock() instanceof ChestBlock;
            for (int d = -1; d < 6; d++) {
                BlockPos against = d < 0 ? at : at.relative(Direction.from3DDataValue(d));
                BlockState there = mc.level.getBlockState(against);
                if (there.isAir()) continue;
                if (sneak == 0 && Touchy.is(there)) {
                    again = true;
                    continue;
                }
                VoxelShape shape = there.getShape(mc.level, against, CollisionContext.of(mc.player));
                if (shape.isEmpty()) continue;
                List<AABB> boxes = shape.toAabbs();
                for (int b = 0; b < Math.min(3, boxes.size()); b++) {
                    AABB box = boxes.get(b).move(against);
                    for (int s = 0; s < 6; s++) {
                        Direction side = Direction.from3DDataValue(s);
                        // Beside it only the side that faces the empty place, on itself all of them.
                        if (d >= 0 && side != Direction.from3DDataValue(d).getOpposite()) continue;
                        for (double[] spot : SPOTS) {
                            Vec3 point = on(box, side, spot);
                            Vec3 by = point.subtract(eye);
                            if (by.dot(side.getUnitVec3()) > -0.02 || by.lengthSqr() > reach * reach) continue;
                            Shot shot = look(eye, by, at, piece, stack, now, body, sneak == 1, from, over);
                            if (shot == null) continue;
                            if (exact(shot, eye, stack)) return shot;
                            if (best == null) best = shot;
                        }
                    }
                }
            }
            if (!again) break;
        }
        return best;
    }

    private static Vec3 on(AABB box, Direction side, double[] spot) {
        Vec3 c = box.getCenter();
        double x = box.getXsize() / 2, y = box.getYsize() / 2, z = box.getZsize() / 2;
        return switch (side.getAxis()) {
            case X -> new Vec3(c.x + side.getStepX() * x, c.y + spot[0] * y, c.z + spot[1] * z);
            case Y -> new Vec3(c.x + spot[0] * x, c.y + side.getStepY() * y, c.z + spot[1] * z);
            case Z -> new Vec3(c.x + spot[0] * x, c.y + spot[1] * y, c.z + side.getStepZ() * z);
        };
    }

    private static Shot look(Vec3 eye, Vec3 by, BlockPos at, Piece piece, ItemStack stack, BlockState now, AABB body, boolean sneaks, From from, Direction over) {
        BlockHitResult hit = clip(eye, eye.add(by.scale(1 + 0.05 / by.length())));
        if (hit.getType() != HitResult.Type.BLOCK || !sneaks && Touchy.is(mc.level.getBlockState(hit.getBlockPos()))) return null;
        BlockState gives = result(hit, Look.yaw(by), Look.pitch(by), sneaks, at, piece, stack, now);
        if (gives == null || !clear(gives, at, body)) return null;
        return new Shot(at.immutable(), piece, eye.add(by), sneaks, from, over);
    }

    static BlockHitResult clip(Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
    }

    /** What a click would leave there, if that's a step toward what's wanted. */
    private static BlockState result(BlockHitResult hit, float yaw, float pitch, boolean sneaks, BlockPos at, Piece piece, ItemStack stack, BlockState now) {
        Look look = new Look(stack, hit, yaw, pitch, sneaks);
        if (!look.getClickedPos().equals(at)) return null;
        BlockState gives = look.gives();
        return gives != null && Match.helps(now, gives, piece.want()) ? gives : null;
    }

    /** Chests that join up and doors that open the right way are worth another look; they'd do otherwise too. */
    private static boolean exact(Shot shot, Vec3 eye, ItemStack stack) {
        BlockState want = shot.piece.want();
        boolean chest = want.hasProperty(BlockStateProperties.CHEST_TYPE), door = want.hasProperty(BlockStateProperties.DOOR_HINGE);
        if (!chest && !door) return true;
        Vec3 by = shot.point.subtract(eye);
        BlockState gives = new Look(stack, clip(eye, shot.point.add(by.scale(0.05 / by.length()))), Look.yaw(by), Look.pitch(by), shot.sneaks).gives();
        if (gives == null) return false;
        if (door) return gives.getValue(BlockStateProperties.DOOR_HINGE) == want.getValue(BlockStateProperties.DOOR_HINGE);
        // The first of two can't have joined yet.
        var type = want.getValue(BlockStateProperties.CHEST_TYPE);
        if (gives.getValue(BlockStateProperties.CHEST_TYPE) == type) return true;
        return type != net.minecraft.world.level.block.state.properties.ChestType.SINGLE && !mc.level.getBlockState(shot.at.relative(ChestBlock.getConnectedDirection(want))).is(want.getBlock());
    }

    /** Whether nobody stands where the block goes. You count as standing where it's asked about. */
    private static boolean clear(BlockState gives, BlockPos at, AABB body) {
        VoxelShape shape = gives.getCollisionShape(mc.level, at);
        if (shape.isEmpty()) return true;
        for (AABB b : shape.toAabbs()) {
            AABB there = b.move(at);
            if (body != null && there.intersects(body)) return false;
            if (!mc.level.getEntities(mc.player, there, e -> e.blocksBuilding && !e.isRemoved()).isEmpty()) return false;
        }
        return true;
    }

    /**
     * Whether pressing the button right now does it: with what's in the hand, what's in the crosshair, and the way you
     * look and stand at this moment. Those are what the server knows, too.
     */
    boolean ready() {
        ItemStack held = mc.player.getMainHandItem();
        // Somebody in the crosshair would get the click.
        if (!held.is(piece.item()) || mc.hitResult instanceof EntityHitResult) return false;
        // From where you are now, as Minecraft does right before it looks at its buttons.
        if (!(mc.player.pick(mc.player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return false;
        // The server goes by the way you looked when it last heard of it, and that decides which way a barrel faces.
        SentViewAccessor sent = (SentViewAccessor) mc.player;
        if (sent.unity$sentYaw() != mc.player.getYRot() || sent.unity$sentPitch() != mc.player.getXRot()) return false;
        boolean down = mc.player.isShiftKeyDown();
        if (!down && Touchy.is(mc.level.getBlockState(hit.getBlockPos()))) return false;
        BlockState now = mc.level.getBlockState(at);
        BlockState gives = result(hit, mc.player.getYRot(), mc.player.getXRot(), down, at, piece, held, now);
        return gives != null && clear(gives, at, mc.player.getBoundingBox());
    }
}

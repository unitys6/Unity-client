package unity.builder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.travel.Aim;

/** Breaks blocks by holding the attack button on them: what's in the way, what came out wrong, and helper blocks. */
final class Digger {
    /** Ticks for one block by hand. */
    private static final int PATIENCE = 700;
    private static final Minecraft mc = Minecraft.getInstance();

    private final Hands hands;
    private final Satchel satchel;
    private final Builder.Wishes wishes;
    private final Deque<BlockPos> digs = new ArrayDeque<>();
    /** Its own blocks. Those it may take out again without being asked. */
    private final Set<BlockPos> mine = new HashSet<>();
    private int patience;
    /** What it's breaking, for as long as it does. */
    private BlockState was;

    Digger(Hands hands, Satchel satchel, Builder.Wishes wishes) {
        this.hands = hands;
        this.satchel = satchel;
        this.wishes = wishes;
    }

    void add(BlockPos p) {
        digs.add(p);
        patience = 0;
    }

    /** What it's breaking now, or null. */
    BlockPos next() {
        return digs.peek();
    }

    void stop() {
        digs.clear();
    }

    void placed(BlockPos p) {
        mine.add(p);
    }

    boolean mine(BlockPos p) {
        return mine.contains(p);
    }

    void forget() {
        digs.clear();
        mine.clear();
    }

    /** Whether there could be something to take out besides helper blocks. */
    boolean wanted(boolean clearing) {
        return wishes.clears() && clearing || !mine.isEmpty();
    }

    /** Something that's in the way and can be reached from there, the highest first. */
    BlockPos here(Vec3 feet, Site site, Progress progress, Plan plan, Scaffold scaffold) {
        BlockPos best = null, at = BlockPos.containing(feet);
        Vec3 eye = feet.add(0, Shot.STANDING, 0);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-4, -4, -4), at.offset(4, 6, 4))) {
            int i = site.index(p);
            if (i < 0 || best != null && best.getY() >= p.getY()) continue;
            byte is = progress.is(i);
            if (is != Progress.WRONG && is != Progress.FILLED || !may(p, plan, scaffold) || seen(eye, p) == null) continue;
            best = p.immutable();
        }
        return best;
    }

    /** Whether it could be taken out, from somewhere. */
    private boolean may(BlockPos p, Plan plan, Scaffold scaffold) {
        if (scaffold.has(p) || !mine.contains(p) && !wishes.clears()) return false;
        return mc.level.getBlockState(p).getDestroySpeed(mc.level, p) >= 0 && !plan.isStale(p, Plan.DIGGING) && open(p);
    }

    /** Whether any side of it can be seen at all. */
    private static boolean open(BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockPos by = p.relative(d);
            if (!mc.level.getBlockState(by).isCollisionShapeFullBlock(mc.level, by)) return true;
        }
        return false;
    }

    /** Everything that's in the way and could be taken out from somewhere. */
    List<BlockPos> all(Site site, Progress progress, Plan plan, Scaffold scaffold) {
        List<BlockPos> out = new ArrayList<>();
        progress.eachBar(i -> {
            BlockPos p = site.pos(i);
            if (may(p, plan, scaffold)) out.add(p);
        });
        return out;
    }

    /** Whether one of them can be reached from there. */
    static boolean reaches(Vec3 feet, List<BlockPos> digs) {
        if (digs.isEmpty()) return false;
        Vec3 eye = feet.add(0, Shot.STANDING, 0);
        BlockPos at = BlockPos.containing(feet);
        for (BlockPos p : digs) {
            int dy = p.getY() - at.getY();
            if (dy >= -4 && dy <= 6 && Math.abs(p.getX() - at.getX()) <= 4 && Math.abs(p.getZ() - at.getZ()) <= 4 && seen(eye, p) != null) return true;
        }
        return false;
    }

    enum Now { BREAKING, GONE, STUCK }

    /** Goes on with the first one. It's gone when the server says so, not before. */
    Now step() {
        BlockPos p = digs.peek();
        BlockState there = mc.level.getBlockState(p);
        if (there.canBeReplaced()) {
            hands.attack(false);
            if (Waiting.predicted(p)) return Now.BREAKING;
            if (was != null) satchel.dug(was);
            was = null;
            digs.poll();
            mine.remove(p);
            patience = 0;
            return Now.GONE;
        }
        if (!satchel.arm(there)) {
            hands.attack(false);
            return Now.BREAKING;
        }
        was = there;
        Vec3 look = seen(mc.player.getEyePosition(), p);
        if (look == null || ++patience > PATIENCE) {
            hands.attack(false);
            digs.clear();
            return Now.STUCK;
        }
        hands.sneak(false);
        Aim.at(look, Builder.turning(wishes));
        BlockHitResult hit = Aim.block();
        hands.attack(hit != null && hit.getBlockPos().equals(p));
        return Now.BREAKING;
    }

    /** Where to look to have a block in the crosshair from there, or null. */
    static Vec3 seen(Vec3 eye, BlockPos p) {
        double reach = Shot.reach() - 0.2;
        Vec3 c = Vec3.atCenterOf(p);
        for (int i = -1; i < 6; i++) {
            Vec3 to = i < 0 ? c : c.add(Direction.from3DDataValue(i).getUnitVec3().scale(0.48));
            if (eye.distanceToSqr(to) > reach * reach) continue;
            BlockHitResult hit = Shot.clip(eye, to.add(to.subtract(eye).normalize().scale(0.1)));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p)) return to;
        }
        return null;
    }
}

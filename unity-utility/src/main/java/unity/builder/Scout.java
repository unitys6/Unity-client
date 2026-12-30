package unity.builder;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.Vec3;
import unity.travel.Flood;

/**
 * Looks for the best place to stand, the nearest first, a little each tick: where the most can be placed for the shortest
 * way. Only when there's none on foot does it think about going up on helper blocks.
 */
final class Scout {
    /** @param lift how many helper blocks it takes to get up there */
    record Found(Flood.Spot spot, int lift, double worth) {}

    /** Good enough to stop counting, and how much further it looks after the first find. */
    private static final int PLENTY = 12, FURTHER = 160, MOST = 9000, AROUND = 7;
    /** How high it goes on helper blocks. */
    private static final int LIFT = 40, HIGHER = 4;
    private static final Minecraft mc = Minecraft.getInstance();

    private final Builder b;
    private final Site site;
    private final Flood flood;
    private final List<Flood.Spot> seen = new ArrayList<>();
    /** It looks for places to take helpers away from. */
    private final boolean tidies;
    /** What's in the way and could be taken out. */
    private final List<BlockPos> digs;
    private Found best;
    private boolean shut = true, walked;
    private int after, up;

    Scout(Builder b, boolean tidies) {
        this.b = b;
        this.tidies = tidies;
        site = b.site();
        digs = tidies ? List.of() : b.digs();
        BlockPos me = mc.player.blockPosition();
        flood = new Flood(BlockPos.min(site.corner.offset(-AROUND, -6, -AROUND), me.offset(-2, -2, -2)), BlockPos.max(site.far().offset(AROUND, 5, AROUND), me.offset(2, 2, 2)));
    }

    Found best() {
        return best;
    }

    /** No way out of the design was found. */
    boolean shut() {
        return shut;
    }

    /** @return whether it's done looking */
    boolean step(long until) {
        while (!walked) {
            if (System.nanoTime() > until) return false;
            Flood.Spot s = flood.next();
            if (s == null || seen.size() > MOST) {
                walked = true;
                break;
            }
            seen.add(s);
            shut &= !site.outside(s.at());
            if (best != null && (++after > FURTHER || beaten(s, 0))) return true;
            // On a ladder you'd slide down again.
            if (b.plan().isStale(s.cell(), tidies ? Plan.TIDYING : 0) || climbable(s.cell()) && (climbable(s.cell().below()) || free(s.cell().below()))) continue;
            take(s, 0, tidies ? removable(s.at()) : worth(s.at(), true));
        }
        if (best != null || tidies && !b.finishing()) return true;
        while (up < seen.size()) {
            if (System.nanoTime() > until) return false;
            Flood.Spot s = seen.get(up++);
            if (best != null && (++after > FURTHER || beaten(s, 1))) return true;
            lift(s);
        }
        return true;
    }

    private void take(Flood.Spot s, int lift, int worth) {
        if (worth == 0) return;
        // Blocks a second, with the way there, getting up and settling down counted in.
        double score = score(s, lift, worth);
        if (best == null || score > best.worth) best = new Found(s, lift, score);
    }

    private double score(Flood.Spot s, int lift, int worth) {
        return worth / (0.8 + s.way() * 0.25 + lift * 1.6 + worth / b.wishes().speed());
    }

    /** Whether even plenty to do there, or anywhere further away, is no better than what it has. */
    private boolean beaten(Flood.Spot s, int lift) {
        return score(s, lift, tidies ? Math.max(PLENTY, b.scaffold().all().size()) : PLENTY) <= best.worth;
    }

    /** How far up from there something could be done, if the way is free. */
    private void lift(Flood.Spot s) {
        if (Math.abs(s.feet() - s.y()) > 0.01 || climbable(s.cell())) return;
        BlockPos cell = s.cell();
        for (int k = 1, last = LIFT; k <= last; k++) {
            int i = site.index(cell.above(k - 1));
            // Never where a block of the design still has to go.
            if (i >= 0 && b.progress().is(i) == Progress.MISSING || !free(cell.above(k + 1))) return;
            if (b.plan().isStale(cell, tidies ? Plan.TIDYING - 10 * k : k)) continue;
            Vec3 there = s.at().add(0, k, 0);
            int worth = tidies ? removable(there) : worth(there, false);
            if (worth == 0) continue;
            take(s, k, worth);
            // A little higher there may be far more to do.
            last = Math.min(last, k + HIGHER);
            if (worth >= PLENTY) return;
        }
    }

    private int removable(Vec3 feet) {
        int n = 0;
        for (BlockPos p : b.scaffold().all()) if (b.scaffold().removable(feet, p)) n++;
        return n;
    }

    /** How many blocks could be placed from there. It stops counting when it's plenty. */
    private int worth(Vec3 feet, boolean hop) {
        if (Digger.reaches(feet, digs)) return PLENTY;
        Piece with = b.scaffold().props().isEmpty() ? null : b.scaffold().block(b.plan());
        if (with != null) for (BlockPos p : b.scaffold().props()) if (mc.level.getBlockState(p).canBeReplaced() && Shot.find(feet, Shot.From.FLOOR, p, with) != null) return PLENTY;
        List<Integer> near = b.near(feet);
        if (near.isEmpty()) return 0;
        BlockPos cell = BlockPos.containing(feet);
        boolean room = hop && headroom(cell);
        int n = 0, asked = 0;
        for (int i : near) {
            BlockPos p = site.pos(i);
            if (!beside(p)) continue;
            if ((Shot.find(feet, Shot.From.FLOOR, p, site.piece(i)) != null || room && p.getY() >= feet.y && Shot.find(feet, Shot.From.JUMP, p, site.piece(i)) != null) && ++n >= PLENTY) return n;
            if (++asked > 60) return n;
        }
        if (n > 0 || !hop) return n;
        for (Direction d : Direction.Plane.HORIZONTAL) if (edge(cell, d)) {
            Vec3 over = feet.add(d.getUnitVec3().scale(Shot.LEAN));
            for (int i : near) if (beside(site.pos(i)) && Shot.find(over, Shot.From.EDGE, d, site.pos(i), site.piece(i)) != null) n++;
            // Sneaking there and back takes its time.
            if (n > 0) return Math.max(1, n / 2);
        }
        return 0;
    }

    /** Whether there's anything at all to click on for a place. */
    private static boolean beside(BlockPos p) {
        if (!mc.level.getBlockState(p).isAir()) return true;
        for (Direction d : Direction.values()) if (!mc.level.getBlockState(p.relative(d)).isAir()) return true;
        return false;
    }

    /** Whether there's nothing to step on beside a full block, but room to lean out. */
    static boolean edge(BlockPos cell, Direction to) {
        BlockPos out = cell.relative(to), under = cell.below();
        return free(cell) && mc.level.getBlockState(under).isCollisionShapeFullBlock(mc.level, under) && free(out) && free(out.above()) && free(out.below());
    }

    /** Whether one can jump there. On a ladder that only means climbing it. */
    static boolean headroom(BlockPos cell) {
        return !climbable(cell) && free(cell.above(2));
    }

    private static boolean climbable(BlockPos p) {
        return mc.level.getBlockState(p).is(BlockTags.CLIMBABLE);
    }

    static boolean free(BlockPos p) {
        return mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty();
    }
}

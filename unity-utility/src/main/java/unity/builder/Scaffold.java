package unity.builder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.Vec3;

/** Blocks that aren't part of the design: to stand on, or to hold on to. They go again in the end. */
final class Scaffold {
    /** How far something may float from what holds it up. */
    private static final int FAR = 16;
    private static final Minecraft mc = Minecraft.getInstance();

    private final Builder.Wishes wishes;
    private final Set<BlockPos> placed = new LinkedHashSet<>();
    /** Where some are needed for a block that floats. */
    private final Deque<BlockPos> props = new ArrayDeque<>();

    Scaffold(Builder.Wishes wishes) {
        this.wishes = wishes;
    }

    Set<BlockPos> all() {
        return placed;
    }

    Deque<BlockPos> props() {
        return props;
    }

    boolean has(BlockPos p) {
        return placed.contains(p);
    }

    boolean isEmpty() {
        return placed.isEmpty();
    }

    void add(BlockPos p) {
        placed.add(p);
    }

    void addAll(Collection<BlockPos> from) {
        placed.addAll(from);
    }

    void remove(BlockPos p) {
        placed.remove(p);
    }

    void clear() {
        placed.clear();
        props.clear();
    }

    /** Whether some stand where they'd be shut in once it's built. */
    boolean within(Site site) {
        for (BlockPos p : placed) if (site.index(p) >= 0) return true;
        return false;
    }

    /** Forgets those that are gone. */
    void look() {
        placed.removeIf(p -> mc.level.hasChunkAt(p) && !Waiting.predicted(p) && mc.level.getBlockState(p).canBeReplaced());
    }

    /** A full block to stand on, or null when you carry none. */
    Piece block(Plan plan) {
        for (Item item : items()) {
            if (item instanceof BlockItem b && plan.carried(item) > 0 && !(b.getBlock() instanceof FallingBlock)) return Piece.of(b.getBlock().defaultBlockState());
        }
        return null;
    }

    /** What may be used for it. */
    Set<Item> items() {
        Set<Item> out = new LinkedHashSet<>();
        for (String id : wishes.helpers()) {
            Identifier at = Identifier.tryParse(id);
            if (at != null) out.add(BuiltInRegistries.ITEM.getValue(at));
        }
        return out;
    }

    /**
     * Whether one can go now. The one it stands on may, that's how it comes down again; others only when they aren't
     * below its feet, or it might be stuck up there.
     */
    boolean removable(Vec3 feet, BlockPos p) {
        if (placed.contains(p.above()) || !Vec3.atCenterOf(p).closerThan(feet, 7)) return false;
        BlockPos cell = BlockPos.containing(feet);
        return (p.equals(cell.below()) || p.getY() >= cell.getY() - 1) && Digger.seen(feet.add(0, Shot.STANDING, 0), p) != null;
    }

    /** The highest that can go from there, or null. */
    BlockPos removable(Vec3 feet) {
        BlockPos best = null;
        for (BlockPos p : placed) if ((best == null || p.getY() > best.getY()) && removable(feet, p)) best = p;
        return best;
    }

    /** Finds a chain of free places from something solid to a block that floats, and wants it filled. */
    void prop(Site site, Progress progress, Plan plan) {
        props.clear();
        if (block(plan) == null) return;
        int looked = 0;
        for (int i = 0; i < site.size() && looked < 40; i++) {
            if (!plan.open(i)) continue;
            looked++;
            List<BlockPos> way = chain(site.pos(i), site, progress);
            if (way.isEmpty()) continue;
            props.addAll(way);
            return;
        }
    }

    private static List<BlockPos> chain(BlockPos to, Site site, Progress progress) {
        Map<BlockPos, BlockPos> from = new HashMap<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        from.put(to, to);
        next.add(to);
        while (!next.isEmpty() && from.size() < 4000) {
            BlockPos at = next.poll();
            for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP}) {
                BlockPos p = at.relative(d);
                if (from.containsKey(p) || p.distManhattan(to) > FAR) continue;
                if (!mc.level.getBlockState(p).canBeReplaced()) {
                    // Something to begin at. The place itself has no such neighbour, or it wouldn't float.
                    if (at.equals(to)) return List.of();
                    List<BlockPos> out = new ArrayList<>();
                    for (BlockPos q = at; !q.equals(to); q = from.get(q)) out.add(q);
                    return out;
                }
                int i = site.index(p);
                if (i >= 0 && progress.is(i) == Progress.MISSING) continue;
                from.put(p, at);
                next.add(p);
            }
        }
        return List.of();
    }
}

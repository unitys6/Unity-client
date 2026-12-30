package unity.builder;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import unity.travel.Aim;
import unity.travel.Flood;

/** Opens the doors of the design with a click where it can't get through otherwise, and closes them again in the end. */
final class Doors {
    private static final int PATIENCE = 60, AGAIN = 12, TRIES = 24;
    private static final Minecraft mc = Minecraft.getInstance();

    private final Hands hands;
    /** Those it opened, and those that stay as they are. */
    private final Set<BlockPos> opened = new HashSet<>(), done = new HashSet<>();
    private BlockPos at;
    private boolean opens;
    private int patience, tries;

    Doors(Hands hands) {
        this.hands = hands;
    }

    void forget() {
        at = null;
        tries = 0;
        opened.clear();
        done.clear();
    }

    void stop() {
        at = null;
    }

    boolean busy() {
        return at != null;
    }

    /** Where to stand for the nearest door that's still to be opened, or closed again. Null when there's none. */
    Flood.Spot find(Site site, boolean open) {
        // One it can't get to isn't asked for forever.
        if (!open && opened.isEmpty() || ++tries > TRIES) return null;
        BlockPos me = mc.player.blockPosition();
        Flood flood = new Flood(BlockPos.min(site.corner.offset(-3, -2, -3), me.offset(-1, -1, -1)), BlockPos.max(site.far().offset(3, 1, 3), me.offset(1, 1, 1)));
        Flood.Spot s;
        while ((s = flood.next()) != null) if (beside(site, s.cell(), open) != null) return s;
        return null;
    }

    /** Begins with the door next to where one stands. */
    void begin(Site site, boolean open) {
        at = beside(site, mc.player.blockPosition(), open);
        opens = open;
        patience = 0;
    }

    private BlockPos beside(Site site, BlockPos cell, boolean open) {
        // There's often a step up to a door.
        for (int up = 0; up < 2; up++) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = cell.relative(d).above(up);
            if (site.index(p) < 0 || done.contains(p) || !byHand(mc.level.getBlockState(p))) continue;
            if (open ? !isOpen(p) && !opened.contains(p) : isOpen(p) && opened.contains(p)) return p;
        }
        return null;
    }

    private static boolean byHand(BlockState b) {
        return b.getBlock() instanceof DoorBlock door ? door.type().canOpenByHand() : b.getBlock() instanceof FenceGateBlock;
    }

    private static boolean isOpen(BlockPos p) {
        BlockState b = mc.level.getBlockState(p);
        return b.hasProperty(BlockStateProperties.OPEN) && b.getValue(BlockStateProperties.OPEN);
    }

    /** Looks at it and clicks. It's over once the door stands as wanted, or after a while. */
    void step(float turning) {
        Vec3 look = Digger.seen(mc.player.getEyePosition(), at);
        boolean stands = isOpen(at) == opens;
        if (stands || look == null || ++patience > PATIENCE) {
            if (stands && opens) opened.add(at);
            else done.add(at);
            at = null;
            return;
        }
        hands.sneak(false);
        Aim.at(look, turning);
        BlockHitResult hit = Aim.block();
        // The server's answer takes a moment. A second click before it would only close the door again.
        if (hit != null && hit.getBlockPos().equals(at) && patience % AGAIN == AGAIN - 1) hands.use();
    }
}

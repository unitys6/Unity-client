package unity.travel;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Every place you can walk to from where you are, the nearest first. It looks no further than it's asked to. */
public final class Flood {
    /** @param feet how high you'd stand there, @param way how far it is on foot */
    public record Spot(int x, int y, int z, double feet, float way) {
        public Vec3 at() {
            return new Vec3(x + 0.5, feet, z + 0.5);
        }

        public BlockPos cell() {
            return new BlockPos(x, y, z);
        }
    }

    private final Planner planner = new Planner(Ground.live(), true);
    private final BlockPos low, high;
    private boolean more;

    /** Stays between two corners. */
    public Flood(BlockPos low, BlockPos high) {
        this.low = low;
        this.high = high;
        Vec3 me = Minecraft.getInstance().player.position();
        more = planner.spread(planner.start(me.x, me.y * 16, me.z));
    }

    /** The next one, or null when there are no more. */
    public Spot next() {
        while (more) {
            int at = planner.nearest();
            if (at < 0) break;
            Planner.Step s = planner.place(at);
            if (s.x() < low.getX() || s.y() < low.getY() || s.z() < low.getZ() || s.x() > high.getX() || s.y() > high.getY() || s.z() > high.getZ()) continue;
            planner.onward(at);
            return new Spot(s.x(), s.y(), s.z(), s.h() / 16.0, planner.way(at));
        }
        more = false;
        return null;
    }
}

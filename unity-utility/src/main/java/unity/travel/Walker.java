package unity.travel;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import unity.travel.Planner.Kind;
import unity.travel.Planner.Step;

/** Follows planned steps. */
final class Walker {
    enum Going { ON, DONE, LOST }

    private static final Minecraft mc = Minecraft.getInstance();
    private final Hands hands;
    private List<Step> steps = List.of();
    private List<Vec3> points = List.of();
    private int at, bumped, slow, sinceStep;

    Walker(Hands hands) {
        this.hands = hands;
    }

    void follow(List<Step> plan) {
        steps = plan;
        List<Vec3> all = new ArrayList<>(plan.size());
        for (Step s : plan) all.add(new Vec3(s.x() + 0.5, s.h() / 16.0, s.z() + 0.5));
        points = List.copyOf(all);
        at = bumped = slow = sinceStep = 0;
        // You went on while it was being planned.
        Vec3 me = mc.player.position();
        for (int i = 0; i < Math.min(30, steps.size()); i++) if (inside(steps.get(i), me)) at = i;
    }

    void clear() {
        steps = List.of();
        points = List.of();
        at = 0;
    }

    /** While it's paused, no time passes. */
    void rest() {
        sinceStep = 0;
    }

    int left() {
        return steps.size() - at;
    }

    Step last() {
        return steps.isEmpty() ? null : steps.getLast();
    }

    List<Vec3> ahead() {
        return points.subList(Math.min(at, points.size()), points.size());
    }

    private static boolean inside(Step s, Vec3 me) {
        return Math.floor(me.x) == s.x() && Math.floor(me.z) == s.z() && Math.abs(me.y - s.h() / 16.0) < (s.kind() == Kind.SWIM ? 1.2 : 0.6);
    }

    /** Whether the next steps are still what they were when it was planned. */
    boolean holds() {
        Planner now = new Planner(Ground.live());
        for (int i = at; i < Math.min(at + 7, steps.size()); i++) if (!now.holds(steps.get(i))) return false;
        return true;
    }

    private boolean reached(int i, Vec3 me, LocalPlayer player) {
        Step s = steps.get(i);
        double dx = me.x - points.get(i).x, dz = me.z - points.get(i).z, off = Math.hypot(dx, dz), up = me.y - points.get(i).y;
        boolean swim = s.kind() == Kind.SWIM || player.isInWater();
        if (s.kind() == Kind.CLIMB) return Math.abs(up) < 0.35 && off < 0.6;
        if (Math.abs(up) > (swim ? 1.3 : 0.6)) return false;
        if (off < (s.edge() ? 0.2 : 0.35)) return true;
        if (s.edge() || i + 1 >= steps.size() || off > 0.75) return false;
        // Past it already on the way to the next one.
        Vec3 on = points.get(i + 1).subtract(points.get(i));
        return dx * on.x + dz * on.z > 0 && player.onGround();
    }

    Going tick() {
        LocalPlayer player = mc.player;
        Vec3 me = player.position();
        int before = at;
        while (at < steps.size() && reached(at, me, player)) at++;
        sinceStep = at == before ? sinceStep + 1 : 0;
        if (at >= steps.size()) return Going.DONE;
        Step next = steps.get(at);
        Vec3 to = points.get(at);
        if (sinceStep > 70 || Math.hypot(to.x - me.x, to.z - me.z) > 4 || me.y < to.y - 3.5) return Going.LOST;

        // Along a straight stretch, look at the end of it.
        int far = at;
        if (at > 0) {
            Step from = steps.get(at - 1);
            int dx = next.x() - from.x(), dz = next.z() - from.z();
            while (far + 1 < steps.size() && far < at + 8 && steps.get(far + 1).x() - steps.get(far).x() == dx && steps.get(far + 1).z() - steps.get(far).z() == dz && (dx | dz) != 0) far++;
        }
        boolean edge = next.edge() || at > 0 && steps.get(at - 1).edge();
        Vec3 aim = points.get(edge ? at : far).subtract(me);
        boolean upright = next.kind() == Kind.CLIMB;
        double yaw = Math.hypot(aim.x, aim.z) < 0.15 ? player.getYRot() : Hands.yaw(aim);
        // The view follows the longer way round a bend, the keys the exact one.
        if (!upright) hands.look(Hands.yaw(points.get(Math.min(steps.size() - 1, Math.max(far, at + 1))).subtract(me)), Math.clamp(8 - (points.get(far).y - me.y) * 6, -25, 35), 22);

        double rise = to.y - me.y, off = Math.hypot(to.x - me.x, to.z - me.z);
        bumped = player.horizontalCollision ? bumped + 1 : 0;
        boolean water = player.isInWater(), jump = false, go = off > 0.12;
        if (upright) {
            jump = rise > 0.1;
            go = off > 0.2;
        } else if (water) {
            jump = rise > -0.6;
        } else if (player.onClimbable() && rise > 0.1) {
            jump = true;
        } else if (player.onGround() && rise > 0.55) {
            jump = next.kind() == Kind.STAIR ? bumped > 2 : off < 1.35;
        } else if (player.onGround() && bumped > 6) {
            jump = true;
        }
        // Off the way over an edge there's no second chance: slow, and sneaking holds you on it.
        boolean sneak = edge && !water && !upright && next.kind() != Kind.DROP && next.kind() != Kind.JUMP;
        slow = edge ? 5 : Math.max(0, slow - 1);
        hands.walk(yaw, go, jump, sneak, slow == 0 && far - at >= 3 && !water && !player.isSprinting() || player.isSprinting() && !edge);
        return Going.ON;
    }
}

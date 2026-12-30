package unity.pets;

import java.util.random.RandomGenerator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where a pet is and where it wants to go. It walks, jumps up steps or flies after its owner, looks around, and sits down when nothing happens. */
public final class PetBody {
    /** What it needs to know about the world. */
    public interface Surroundings {
        /** How far something can be moved before it hits a block. */
        Vec3 collide(AABB box, Vec3 move);

        /** Whether there's no block in it. */
        boolean free(AABB box);

        /** Whether the blocks there have been sent at all. */
        boolean known(Vec3 at);

        boolean water(Vec3 at);
    }

    /** What its owner does. {@code pace} is in blocks a tick. */
    public record Owner(Vec3 at, float yaw, double pace, boolean ground) {}

    private enum Act { REST, FOLLOW, STROLL }

    private static final double FAR = 14, FLYING_FAR = 24, HIGH = 7;

    private final RandomGenerator random;
    private final boolean flies;
    private double width, height;
    private Vec3 at, before, speed = Vec3.ZERO, goal;
    private float yaw, yawBefore, head, headBefore, pitch, pitchBefore;
    private boolean ground, came, gone;
    private Act act = Act.REST;
    private int resting, wait = 80, stuck, age;

    public PetBody(boolean flies, double width, double height, RandomGenerator random) {
        this.flies = flies;
        this.width = width;
        this.height = height;
        this.random = random;
    }

    // ------------------------------------------------------------ every tick

    public void tick(Owner owner, Surroundings world) {
        age++;
        came = false;
        before = at;
        yawBefore = yaw;
        headBefore = head;
        pitchBefore = pitch;
        if (at == null || gone) {
            // One that walks waits until its owner is down again. A new one always shows itself first.
            gone = at != null && !flies && !owner.ground;
            if (!gone) arrive(owner, world);
            return;
        }
        double away = flat(owner.at.subtract(at)), above = Math.abs(owner.at.y - at.y);
        boolean lost = !world.known(at) || away > (flies ? FLYING_FAR : FAR) || above > (flies ? FLYING_FAR : owner.ground ? HIGH : FLYING_FAR) || stuck > 40 && away > 3;
        if (lost) {
            gone = !flies && !owner.ground;
            if (!gone) arrive(owner, world);
            return;
        }
        if (flies) fly(owner, world);
        else walk(owner, world, away);
        look(owner, away);
    }

    private void walk(Owner owner, Surroundings world, double away) {
        if (act != Act.FOLLOW && away > 3.4) act = Act.FOLLOW;
        if (act == Act.FOLLOW) {
            goal = owner.at.add(around(owner.yaw + beside(), 1.9));
            if (away < 2.4 && owner.pace < 0.03 || flat(goal.subtract(at)) < 0.5 && owner.pace < 0.03) rest();
        } else if (act == Act.STROLL && (flat(goal.subtract(at)) < 0.5 || stuck > 10 || away > 5)) rest();
        else if (act == Act.REST && --wait <= 0) {
            if (owner.pace < 0.03 && random.nextFloat() < 0.6f) {
                act = Act.STROLL;
                goal = owner.at.add(around(random.nextFloat() * 360, 1.6 + 2.2 * random.nextFloat()));
            } else wait = 100 + random.nextInt(200);
        }
        resting = act == Act.REST ? resting + 1 : 0;
        Vec3 want = Vec3.ZERO;
        if (act != Act.REST) {
            Vec3 to = goal.subtract(at);
            double d = flat(to), quick = act == Act.STROLL ? 0.11 : Math.min(Math.max(0.12, owner.pace) + d * 0.10, 0.8);
            // Slows down before it gets there.
            quick = Math.min(quick, d * 0.45);
            if (d > 1e-3) want = new Vec3(to.x / d * quick, 0, to.z / d * quick);
        }
        double grip = ground ? 0.35 : 0.12, vx = speed.x + (want.x - speed.x) * grip, vz = speed.z + (want.z - speed.z) * grip, vy = (speed.y - 0.08) * 0.98;
        if (world.water(at.add(0, height * 0.45, 0))) vy = speed.y + (0.09 - speed.y) * 0.3;
        Vec3 asked = new Vec3(vx, vy, vz), done = world.collide(box(), asked);
        boolean blocked = Math.abs(done.x - asked.x) > 1e-5 || Math.abs(done.z - asked.z) > 1e-5;
        ground = asked.y < 0 && Math.abs(done.y - asked.y) > 1e-7;
        at = at.add(done);
        speed = new Vec3(done.x, ground ? 0 : done.y, done.z);
        // Up a step in one jump.
        if (blocked && ground && act != Act.REST) speed = new Vec3(vx, 0.46, vz);
        stuck = act != Act.REST && flat(done) < 0.02 ? stuck + 1 : Math.max(0, stuck - 2);
    }

    private void fly(Owner owner, Surroundings world) {
        double up = 2.0 + 0.22 * Math.sin(age * 0.07);
        // Beside the head on the way, in a slow circle around it otherwise.
        double turn = owner.pace < 0.03 ? age * 1.1 : owner.yaw + beside(), wide = 2.3;
        goal = owner.at.add(around(turn, wide)).add(0, up, 0);
        Vec3 to = goal.subtract(at);
        speed = speed.scale(0.80).add(to.scale(0.055));
        // Faster when it has fallen behind.
        double most = 0.35 + owner.pace * 1.35 + Math.max(0, to.length() - 3) * 0.06, v = speed.length();
        if (v > most) speed = speed.scale(most / v);
        Vec3 done = world.collide(box(), speed);
        stuck = done.distanceToSqr(speed) > 1e-6 && to.length() > 2.5 ? stuck + 1 : Math.max(0, stuck - 1);
        at = at.add(done);
        speed = done;
        ground = false;
        resting = 0;
    }

    /** Which side it goes along on, in degrees: the left one, now a little ahead and then a little behind. */
    private double beside() {
        return -85 + 45 * Math.sin(age * 0.016);
    }

    private void look(Owner owner, double away) {
        double moved = flat(speed);
        float to = moved > 0.02 ? (float) Math.toDegrees(Math.atan2(-speed.x, speed.z)) : yaw;
        Vec3 face = owner.at.add(0, 1.62, 0).subtract(at.add(0, height * 0.8, 0));
        float seen = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
        // At rest it turns round only if its owner is somewhere behind it.
        if (moved <= 0.02 && away > 0.8 && Math.abs(wrap(seen - yaw)) > 75) to = seen;
        yaw += Math.clamp(wrap(to - yaw), -18, 18);
        boolean looks = moved <= 0.05 && away > 0.8 && away < 8;
        float side = looks ? Math.clamp(wrap(seen - yaw), -70, 70) : 0, raise = looks ? Math.clamp((float) -Math.toDegrees(Math.atan2(face.y, Math.max(0.6, flat(face)))), -40, 30) : 0;
        head += Math.clamp(wrap(yaw + side - head), -14, 14);
        head = yaw + Math.clamp(wrap(head - yaw), -75, 75);
        pitch += (raise - pitch) * 0.25f;
    }

    private void rest() {
        act = Act.REST;
        wait = 120 + random.nextInt(260);
        stuck = 0;
    }

    private void arrive(Owner owner, Surroundings world) {
        come(owner, world);
        before = at;
        yawBefore = yaw;
        headBefore = head;
        pitchBefore = pitch;
        came = true;
    }

    // ------------------------------------------------------------ on demand

    public void size(double width, double height) {
        this.width = width;
        this.height = height;
    }

    /** Appears beside its owner, on ground if there is any. */
    public void come(Owner owner, Surroundings world) {
        Vec3 found = owner.at.add(0, flies ? 1.6 : 0, 0);
        search:
        for (int i = 0; i < 12 && !flies; i++) for (int y = 1; y >= (owner.ground ? -2 : -9); y--) {
            Vec3 spot = new Vec3(owner.at.x, Math.floor(owner.at.y + 1e-3) + y, owner.at.z).add(around(owner.yaw - 60 + i * 30 * (i % 2 == 0 ? 1 : -1), 1.7));
            AABB box = box(spot.add(0, 0.05, 0));
            // Free where it stands, not behind a wall, and something under it.
            Vec3 eye = owner.at.add(0, 1.4, 0), there = new Vec3(spot.x - eye.x, 0, spot.z - eye.z);
            if (!world.free(box) || world.collide(new AABB(eye, eye).inflate(0.05), there).distanceToSqr(there) > 1e-6 || world.collide(box, new Vec3(0, -1.2, 0)).y < -1.15) continue;
            found = spot.add(0, 0.05 + world.collide(box, new Vec3(0, -1.2, 0)).y, 0);
            break search;
        }
        at = found;
        speed = Vec3.ZERO;
        ground = !flies;
        yaw = head = owner.yaw;
        rest();
    }

    /** A little jump for joy. */
    public void hop() {
        if (ground) speed = speed.add(0, 0.30, 0);
        else if (flies) speed = speed.add(0, 0.12, 0);
        resting = 0;
    }

    // ------------------------------------------------------------ what it looks like

    private AABB box() {
        return box(at);
    }

    private AABB box(Vec3 at) {
        return new AABB(at.x - width / 2, at.y, at.z - width / 2, at.x + width / 2, at.y + height, at.z + width / 2);
    }

    public Vec3 at() {
        return at;
    }

    public Vec3 before() {
        return before;
    }

    /** How far it has gone over the ground in this tick. */
    public double moved() {
        return flat(at.subtract(before));
    }

    public Vec3 speed() {
        return speed;
    }

    public boolean ground() {
        return ground;
    }

    /** Whether it has just appeared somewhere else. */
    public boolean came() {
        return came;
    }

    /** Whether it has been left behind by somebody who flies, or hasn't come yet. */
    public boolean gone() {
        return gone || at == null;
    }

    /** Whether it has sat down. */
    public boolean sits() {
        return resting > 50;
    }

    public float yaw() {
        return yaw;
    }

    public float yawBefore() {
        return yawBefore;
    }

    public float head() {
        return head;
    }

    public float headBefore() {
        return headBefore;
    }

    public float pitch() {
        return pitch;
    }

    public float pitchBefore() {
        return pitchBefore;
    }

    private static double flat(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }

    private static Vec3 around(double yaw, double distance) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a) * distance, 0, Math.cos(a) * distance);
    }

    private static float wrap(float degrees) {
        float d = degrees % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }
}

package unity.travel;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The autopilot: takes off, keeps a safe height over the ground that was received, goes round what's in the way and
 * comes down in slow circles. It lands early rather than run out of rockets or elytra.
 */
final class Flyer {
    enum Going { ON, LANDED, FAILED }

    private enum Phase { OFF, RISE, CRUISE, LAND }

    /** Shorter ways aren't worth a rocket. */
    static final int WORTH = 64;
    /** How far it looks for a place to take off from, and at how many. */
    private static final int OUTSIDE = 32, SPOTS = 1200;
    /** Under a roof a boost needs this much open way ahead: one goes some forty blocks. */
    private static final int CAVE = 56;
    /** Uses of the elytra that are kept back; it loses one a second. */
    private static final int KEEP = 30;
    /** How far it dives when it flies in waves. */
    private static final int WAVE = 60;
    /** Between two points of the {@link #way}. */
    static final double APART = 2;
    private static final double[] ASIDE = {0, 12, -12, 25, -25, 45, -45, 70, -70, 100, -100, 140, -140}, UPDOWN = {0, -20, 20, -45, -70};
    private static final Minecraft mc = Minecraft.getInstance();
    private final Hands hands;
    private final Rockets rockets = new Rockets();
    private Phase phase = Phase.OFF;
    private Sky sky;
    private BlockPos target, spot, home;
    /** Why it lands before it's there. */
    private String early;
    private String doing = "";
    /** So long it climbs beside a place that floats before it lands wherever it can. */
    private static final int ROUND = 500;
    private int ticks, blind, shut, turn = 1, flipped, round;
    private double height, asideBefore, yaw, pitch;
    /** On and on in a direction, at a height of one's own choosing, instead of to a place. */
    private boolean onward, waves, climbing, rose;
    private double course, hold, peak;
    private Pace pace = Pace.NORMAL;

    Flyer(Hands hands) {
        this.hands = hands;
    }

    boolean flying() {
        return phase != Phase.OFF;
    }

    String doing() {
        return doing;
    }

    String early() {
        return early;
    }

    /** Why flying isn't possible from here, or null. */
    static String cant(BlockPos target) {
        LocalPlayer me = mc.player;
        int wear = Rockets.wear();
        if (wear == 0) return "You aren't wearing an elytra that works";
        if (wear < Rockets.FRESH) return "The elytra is nearly worn out";
        if (me.isFallFlying()) return null;
        if (Rockets.count() < 2) return "There are no rockets in the hotbar or the other hand";
        if (me.isInWater() || me.isInLava() || me.isPassenger()) return "You can't take off here";
        return room(new Sky(), me.getEyePosition(), target);
    }

    /** Why there's no room to take off from a place, or null. */
    private static String room(Sky sky, Vec3 eye, BlockPos target) {
        if (sky.roofed) {
            // Caves: only where it's open for a good way toward the target.
            Vec3 up = eye.add(0, 6, 0);
            float toward = (float) Hands.yaw(Vec3.atCenterOf(target).subtract(up));
            if (sky.open(eye, new Vec3(0, 1, 0), 10) < 10) return "There's no room to take off here";
            for (int aside = -30; aside <= 30; aside += 10) for (int by = -10; by <= 0; by += 10) if (sky.open(up, Vec3.directionFromRotation(by, toward + aside), CAVE + 16) >= CAVE + 16) return null;
            return "There's no room to fly here";
        }
        for (int turn = 0; turn < 360; turn += 30) if (sky.open(eye, Vec3.directionFromRotation(-45, turn), 26) >= 26) return null;
        return "There's no room to take off here";
    }

    /** The nearest place you can walk to and take off from, or null: out of the ship, the house or the cave you're in. */
    static BlockPos outside(BlockPos target) {
        LocalPlayer me = mc.player;
        if (Rockets.wear() < Rockets.FRESH || Rockets.count() < 2 || me.isPassenger()) return null;
        BlockPos at = me.blockPosition();
        Flood flood = new Flood(at.offset(-OUTSIDE, -OUTSIDE, -OUTSIDE), at.offset(OUTSIDE, OUTSIDE, OUTSIDE));
        Sky sky = new Sky();
        Flood.Spot s;
        for (int i = 0; i < SPOTS && (s = flood.next()) != null; i++) if (!mc.level.getBlockState(s.cell()).liquid() && room(sky, s.at().add(0, me.getEyeHeight(), 0), target) == null) return s.cell();
        return null;
    }

    void start(BlockPos target) {
        onward = false;
        this.target = target;
        sky = new Sky();
        phase = Phase.RISE;
        ticks = blind = shut = flipped = round = 0;
        spot = home = null;
        early = null;
        height = mc.player.getY() + 20;
        yaw = mc.player.getYRot();
        pitch = 0;
        asideBefore = 0;
    }

    /** Takes off, or goes on from where one is gliding already. */
    void start(double course, double hold, Pace pace) {
        start(mc.player.blockPosition());
        on(course, hold, pace);
        // For a moment after it touched down it still counts as gliding.
        if (mc.player.isFallFlying() && !mc.player.onGround()) phase = Phase.CRUISE;
    }

    void on(double course, double hold, Pace pace) {
        if (!onward) {
            waves = climbing = false;
            height = hold;
        }
        onward = true;
        this.course = course;
        this.hold = hold;
        this.pace = pace;
    }

    void to(BlockPos target) {
        onward = false;
        this.target = target;
        // Being asked to stop counts for nothing once there's somewhere else to go.
        if ("".equals(early)) early = null;
        if (phase == Phase.LAND && early == null) phase = Phase.CRUISE;
        spot = null;
    }

    /** Comes down as soon as it can. */
    void land(String why) {
        if (phase == Phase.OFF || early != null) return;
        early = why;
        if (phase == Phase.RISE) return;
        spot = null;
        phase = Phase.LAND;
        ticks = 0;
    }

    void end() {
        phase = Phase.OFF;
        rockets.done();
    }

    /**
     * Where it will most likely fly in the next seconds: a point every {@link #APART} blocks, worked out with Minecraft's own
     * sums for an elytra and with what the autopilot does at each height and speed.
     */
    List<Vec3> way(int points) {
        LocalPlayer me = mc.player;
        List<Vec3> out = new ArrayList<>(points);
        Vec3 at = me.position(), v = me.getDeltaMovement();
        out.add(at);
        if (phase == Phase.LAND && spot != null) {
            // Down to its place in a bend, however many circles that takes.
            Vec3 to = Vec3.atBottomCenterOf(spot), on = v.multiply(1, 0, 1);
            double far = at.distanceTo(to);
            Vec3 bend = at.add(on.lengthSqr() < 1e-4 ? to.subtract(at).scale(0.5) : on.normalize().scale(far * 0.5));
            for (int i = 1, n = (int) Math.min(points - 1, Math.max(1, far / APART)); i <= n; i++) {
                double t = (double) i / n, u = 1 - t;
                out.add(at.scale(u * u).add(bend.scale(2 * u * t)).add(to.scale(t * t)));
            }
            return out;
        }
        double y = me.getYRot(), p = me.getXRot(), left = 0, turnY = 0, turnP = 0, top = peak;
        boolean climb = climbing, risen = rose;
        int boost = rockets.left();
        double toward = onward ? course : Hands.yaw(Vec3.atCenterOf(target).subtract(at));
        if (blind > 10) toward = y + 60;
        for (int t = 0; t < 160 && out.size() < points; t++) {
            double up = height - at.y, speed = v.horizontalDistance(), want;
            if (phase == Phase.RISE) want = -45;
            else if (onward && waves) {
                if (!climb && at.y < Math.min(height, top) - WAVE) {
                    climb = true;
                    risen = false;
                }
                risen |= v.y > 0.1;
                if (climb && (risen && v.y <= 0 || at.y > height)) {
                    climb = false;
                    top = at.y;
                }
                want = climb ? -40 : 39;
            } else {
                want = onward ? level(up, speed, boost > 0) : slope(up, speed, boost > 0);
                boolean low = up > 5 && v.y < 0.2;
                if (boost <= 0 && Rockets.count() > 0 && (low || speed < (onward ? pace.least : 1.05))) boost = 28;
            }
            // What it steers round lies right ahead; after that it's back on its way.
            boolean round = t < 14 && asideBefore != 0;
            float most = onward && waves ? 6 : 12;
            turnY = View.speed(Mth.wrapDegrees((float) ((round ? yaw : toward) - y)), (float) turnY, most);
            turnP = View.speed((float) ((t < 3 ? pitch : want) - p), (float) turnP, most);
            y += turnY;
            p += turnP;
            v = Glide.next(v, y, p, boost-- > 0, me.getGravity());
            Vec3 to = at.add(v);
            double step = v.length();
            while (left + step >= APART && out.size() < points) {
                double part = (APART - left) / step;
                at = at.add(to.subtract(at).scale(part));
                out.add(at);
                step = at.distanceTo(to);
                left = 0;
            }
            left += step;
            at = to;
        }
        return out;
    }

    List<Vec3> ahead() {
        Vec3 me = mc.player.position();
        if (onward && spot == null) return List.of(me, me.add(Vec3.directionFromRotation(0, (float) course).scale(64)).add(0, height - me.y, 0));
        BlockPos to = spot != null ? spot : target;
        double high = Math.max(me.y, to.getY());
        return List.of(me, new Vec3(to.getX() + 0.5, high, to.getZ() + 0.5), Vec3.atBottomCenterOf(to));
    }

    Going tick() {
        LocalPlayer me = mc.player;
        rockets.tick();
        ticks++;
        if (phase == Phase.RISE) return rise(me);
        if (me.onGround() || me.isInWater()) return Going.LANDED;
        // Hit something, or the elytra gave up: open it again rather than fall.
        if (!me.isFallFlying()) {
            hands.jump(ticks % 2 == 0);
            return Going.ON;
        }
        hands.jump(false);
        if (ticks % 10 == 0) watch(me);
        boolean landing = phase == Phase.LAND;
        if (landing) land(me);
        else cruise(me);
        boolean brake = brake(me, landing);
        // The turn from a dive to a climb costs speed when it's sharp.
        hands.look(yaw, pitch, brake ? 35 : landing ? 9 : onward && waves ? 6 : 12);
        return Going.ON;
    }

    /** Heading for a wall: looking away from where it's going is what slows an elytra down. */
    private boolean brake(LocalPlayer me, boolean landing) {
        Vec3 going = landing ? me.getDeltaMovement().multiply(1, 0, 1) : me.getDeltaMovement(), eye = me.position().add(0, 0.6, 0);
        double speed = going.length(), need = 3 + speed * 14;
        if (speed < 0.45 || sky.open(eye, going.scale(1 / speed), need) >= need) return false;
        // A boost goes where one looks: then it's the open direction that helps, and quickly.
        if (rockets.boosting()) return true;
        float on = (float) Hands.yaw(going);
        double right = sky.open(eye, Vec3.directionFromRotation(0, on + 70), 24), left = sky.open(eye, Vec3.directionFromRotation(0, on - 70), 24);
        yaw = on + (right >= left ? 120 : -120);
        pitch = -8;
        return true;
    }

    // ------------------------------------------------------------ up

    private Going rise(LocalPlayer me) {
        doing = "Taking off";
        if (early != null && me.onGround()) return Going.LANDED;
        if (ticks > 100) {
            early = "Taking off didn't work";
            return Going.FAILED;
        }
        double toward = onward ? course : Hands.yaw(Vec3.atCenterOf(target).subtract(me.position()));
        if (ticks % 5 == 1) steer(me, toward, -45, 26);
        hands.look(yaw, pitch, 30);
        if (me.isFallFlying() && !me.onGround()) {
            hands.jump(false);
            // Not into the wall one still looks at.
            if (me.getXRot() < -20 && Math.abs(Mth.wrapDegrees(yaw - me.getYRot())) < 30 && rockets.fire()) {
                phase = Phase.CRUISE;
                ticks = 0;
            }
            return Going.ON;
        }
        // Once from the ground, and again in the air to open the elytra.
        if (me.onGround()) hands.jump(ticks > 6 && ticks % 12 < 2);
        else hands.jump(me.getDeltaMovement().y < 0.1 && ticks % 2 == 0);
        return Going.ON;
    }

    // ------------------------------------------------------------ on

    private void cruise(LocalPlayer me) {
        if (onward && early == null) {
            onward(me);
            return;
        }
        BlockPos goal = early != null && home != null ? home : target;
        Vec3 at = me.position(), by = new Vec3(goal.getX() + 0.5 - at.x, 0, goal.getZ() + 0.5 - at.z);
        double left = by.horizontalDistance(), speed = me.getDeltaMovement().horizontalDistance();
        doing = early != null ? early + ", so it's going back to solid ground" : "Flying, " + Math.round(left) + " blocks to go";
        if (ticks % 5 == 0 && left < 170 && Sky.received(goal.getX(), goal.getZ()) && (spot == null || ticks % 40 == 0 && left > 60)) spot = sky.landing(goal.getX(), goal.getY(), goal.getZ(), from(at), 32);
        // Some places float: from below there's no landing on them.
        boolean under = spot != null && at.y < spot.getY() + 6 && Rockets.count() > 0;
        if (left < 60 && spot != null && !under) {
            phase = Phase.LAND;
            ticks = 0;
            return;
        }
        if (under && left < 60 && round < ROUND) {
            round++;
            height = spot.getY() + 16;
            doing = "Going up beside it to land on top";
            spiral(me, Vec3.atBottomCenterOf(spot).subtract(at));
            return;
        }
        if (left < 20 && Sky.received(goal.getX(), goal.getZ())) {
            land("There's nowhere to land right there");
            return;
        }
        double toward = Hands.yaw(by), dx = by.x / Math.max(1, left), dz = by.z / Math.max(1, left);
        if (ticks % 5 == 1) {
            int good = sky.cruise(at, dx, dz, Math.min(left, 96));
            if (good != Sky.NONE) height = good;
            if (spot != null) height = Math.max(height, spot.getY() + 16);
        }
        boolean dark = !Sky.received(at.x + dx * 48, at.z + dz * 48) && left > 48;
        blind = dark ? blind + 1 : Math.max(0, blind - 2);
        if (dark && blind > 10) {
            doing = "Circling until the ground ahead has loaded";
            toward = me.getYRot() + 25;
            if (blind > 400) land("The ground ahead isn't loading");
        }
        double up = height - at.y, want = slope(up, speed, rockets.boosting());
        double free = steer(me, toward, want, 12 + Math.max(0.6, me.getDeltaMovement().length()) * 20);
        // Nowhere to go but back and forth.
        double line = sky.roofed ? sky.open(at.add(0, 0.4, 0), Vec3.directionFromRotation((float) pitch, (float) yaw), CAVE) : free;
        shut = line < (sky.roofed ? 28 : 12) ? shut + 1 : Math.max(0, shut - 2);
        if (shut > (sky.roofed ? 12 : 50)) {
            land("There's no room to fly on");
            return;
        }
        boolean slow = speed < (sky.roofed ? 0.6 : 1.05), low = up > 5 && me.getDeltaMovement().y < 0.2;
        if ((slow || low) && line >= (sky.roofed ? CAVE : 20) && Math.abs(Mth.wrapDegrees(yaw - me.getYRot())) < 25) {
            // Up first, then the push goes there too.
            if (low) pitch = Math.min(pitch, -Math.min(40, 10 + up));
            rockets.fire();
        }
    }

    private void onward(LocalPlayer me) {
        Vec3 at = me.position(), way = Vec3.directionFromRotation(0, (float) course);
        double speed = me.getDeltaMovement().horizontalDistance(), fall = me.getDeltaMovement().y, toward = course;
        doing = "Flying on";
        if (ticks % 5 == 1) {
            int over = sky.cruise(at, way.x, way.z, 160);
            // Its own margin is for flights that follow the ground.
            height = over == Sky.NONE || sky.roofed ? hold : Math.max(hold, over - 12);
        }
        if (height > hold + 1) doing = "Flying over what's in the way";
        // Above everything that can be built there's nothing to run into.
        boolean dark = at.y < mc.level.getMaxY() && !Sky.received(at.x + way.x * 48, at.z + way.z * 48);
        blind = dark ? blind + 1 : Math.max(0, blind - 2);
        if (blind > 10) {
            doing = "Circling until the ground ahead has loaded";
            toward = me.getYRot() + 25;
        }
        double up = height - at.y, want;
        boolean boost = rockets.boosting(), none = pace == Pace.NO_ROCKETS || Rockets.count() == 0 && !boost;
        if (none && !waves) {
            peak = at.y;
            climbing = false;
        }
        waves = none && !sky.roofed;
        if (waves) {
            // Down for speed and up again with it: that wins a little more height than it costs.
            if (!climbing && at.y < Math.min(height, peak) - WAVE) {
                climbing = true;
                rose = false;
            }
            rose |= fall > 0.1;
            if (climbing && (rose && fall <= 0 || at.y > height)) {
                climbing = false;
                peak = at.y;
            }
            want = climbing ? -40 : 39;
            doing += climbing ? ", climbing without rockets" : ", diving for speed";
        } else {
            want = level(up, speed, boost);
        }
        double free = steer(me, toward, want, 12 + Math.max(0.6, me.getDeltaMovement().length()) * 20);
        double line = sky.roofed ? sky.open(at.add(0, 0.4, 0), Vec3.directionFromRotation((float) pitch, (float) yaw), CAVE) : free;
        shut = line < (sky.roofed ? 28 : 12) ? shut + 1 : Math.max(0, shut - 2);
        if (shut > (sky.roofed ? 12 : 50)) {
            land("There's no room to fly on");
            return;
        }
        // In waves they only bring one up there.
        boolean slow = !waves && speed < pace.least, low = waves ? up > WAVE + 25 : up > 5 && fall < 0.2;
        if ((slow || low) && line >= (sky.roofed ? CAVE : 20) && Math.abs(Mth.wrapDegrees(yaw - me.getYRot())) < 25) {
            if (low) pitch = Math.min(pitch, -Math.min(40, 10 + up));
            rockets.fire();
        }
    }

    /** How steep to fly to a height of one's own choosing that's so much further up. */
    private double level(double up, double speed, boolean boost) {
        double rise = Mth.clamp(up * 0.08, -0.6, 0.6), slope = Math.toDegrees(Math.atan2(rise, Math.max(speed, 0.3)));
        return boost ? Mth.clamp(-slope, -35, 15) : Mth.clamp(-slope - 3, speed > pace.least ? -20 : -4, 15);
    }

    /** The same on the way to a place, where the height is the ground's. */
    private static double slope(double up, double speed, boolean boost) {
        double want = up > 4 ? -Math.min(45, 10 + up * 1.2) : up < -12 ? Math.min(20, -up * 0.5) : Mth.clamp(-up, -10, 6);
        // Without a boost, climbing only makes you slow.
        return boost ? want : Math.max(want, speed < 0.7 ? 5 : -8);
    }

    private int from(Vec3 at) {
        return sky.roofed ? (int) at.y : mc.level.getMaxY() + 1;
    }

    /** Up beside something that floats. Straight at it one would only end up underneath. */
    private void spiral(LocalPlayer me, Vec3 by) {
        double off = by.horizontalDistance(), toward = Hands.yaw(by);
        // Nearer than that, away from it; further off, back; and round it in between.
        double open = steer(me, toward + Mth.clamp(90 + (28 - off) * 4, 20, 170) * turn, -38, 20);
        if (open < 8) turn = -turn;
        if (me.getXRot() < -15 && open >= 8) rockets.fire();
    }

    /** Picks the open direction nearest to the wanted one. @return how far it's open */
    private double steer(LocalPlayer me, double wantYaw, double wantPitch, double far) {
        Vec3 eye = me.position().add(0, 0.4, 0);
        double least = Double.POSITIVE_INFINITY, reach = 0, longest = -1, longYaw = wantYaw, longPitch = wantPitch, bestAside = 0;
        for (double aside : ASIDE) for (double by : UPDOWN) {
            double p = Mth.clamp(wantPitch + by, -80, 60);
            // Staying on the side it already chose keeps it from dithering.
            double cost = Math.abs(aside) + Math.abs(by) * 0.8 + (aside * asideBefore < 0 ? 30 : 0);
            if (cost >= least) continue;
            double open = sky.open(eye, Vec3.directionFromRotation((float) p, (float) (wantYaw + aside)), far);
            if (open >= far) {
                least = cost;
                reach = open;
                bestAside = aside;
                yaw = wantYaw + aside;
                pitch = p;
            } else if (open > longest) {
                longest = open;
                longYaw = wantYaw + aside;
                longPitch = p;
            }
        }
        if (least == Double.POSITIVE_INFINITY) {
            yaw = longYaw;
            pitch = longPitch;
            return longest;
        }
        asideBefore = bestAside;
        return reach;
    }

    /** Whether there's enough left to go on, and where the last solid ground was. */
    private void watch(LocalPlayer me) {
        Vec3 at = me.position();
        int x = me.getBlockX(), z = me.getBlockZ(), ground = sky.surface(x, z, me.getBlockY());
        if (ground != Sky.NONE && !sky.deadly(x, ground, z) && ticks % 20 == 0) {
            BlockPos here = sky.landing(at.x, at.z, from(at), 8);
            if (here != null) home = here;
        }
        if (early != null) return;
        int count = Rockets.count(), wear = Rockets.wear();
        double fall = ground == Sky.NONE ? 0 : at.y - ground, reach = Math.min(count * 28 + fall * 5, (wear - KEEP) * 20.0);
        boolean elytra = wear < KEEP + 10;
        String why = elytra ? "The elytra is nearly worn out" : "The rockets are running out";
        double left = onward ? 1e6 : Math.hypot(target.getX() - at.x, target.getZ() - at.z);
        // Waves need no rockets, only the elytra.
        if (onward && !sky.roofed) reach = (wear - KEEP) * 20.0;
        // Nothing below: turn round while it's still enough for the way back.
        double back = home == null ? 0 : Math.hypot(home.getX() - at.x, home.getZ() - at.z);
        if (ground == Sky.NONE && home != null && !sky.roofed && reach < back * 1.4 + 60 && reach < left * 1.4 + 60) {
            early = why;
            spot = null;
            phase = Phase.CRUISE;
        } else if (ground != Sky.NONE && (elytra || count == 0 && !rockets.boosting() && (onward ? fall < (sky.roofed ? 60 : 25) : fall * 6 < left))) {
            land(why);
        }
    }

    // ------------------------------------------------------------ down

    private void land(LocalPlayer me) {
        Vec3 at = me.position(), going = me.getDeltaMovement();
        double speed = going.horizontalDistance();
        if (spot == null || ticks % 400 == 0) {
            // Where it was going when that's near, and otherwise where it's heading anyway.
            boolean near = !onward && target != null && Math.hypot(target.getX() + 0.5 - at.x, target.getZ() + 0.5 - at.z) < 96;
            if (near) spot = sky.landing(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, from(at), 32);
            if (spot == null || !near) spot = sky.landing(at.x + going.x * 12, at.z + going.z * 12, from(at), 32);
            if (spot == null && home != null) {
                phase = Phase.CRUISE;
                return;
            }
        }
        doing = early != null && !early.isEmpty() ? early + ", so it's landing" : "Landing";
        int ground = sky.surface(me.getBlockX(), me.getBlockZ(), me.getBlockY());
        double over = ground == Sky.NONE ? 99 : at.y - ground;
        if (spot == null) {
            yaw = me.getYRot();
            pitch = 0;
            return;
        }
        Vec3 by = Vec3.atBottomCenterOf(spot).subtract(at);
        double off = by.horizontalDistance(), above = -by.y;
        if ((over < 7 && off > 3 && sky.deadly(me.getBlockX(), ground, me.getBlockZ()) || above < -3) && Rockets.count() > 0) {
            // Too low over something that kills, or under where it's going: up again and round.
            spiral(me, by);
            return;
        }
        if (off > (over > 10 ? 9 : 4)) {
            yaw = Hands.yaw(by);
            if (off > 16) {
                pitch = Mth.clamp(Math.toDegrees(Math.atan2(above - 16, off)), -6, 30);
                if (sky.open(at.add(0, 0.4, 0), Vec3.directionFromRotation((float) pitch, (float) yaw), 24) < Math.min(24, off - 6)) steer(me, yaw, pitch, 24);
                if (speed < 0.45 && above < 8 && off > 30) {
                    pitch = -20;
                    rockets.fire();
                }
                return;
            }
        } else {
            flipped--;
            if (flipped <= 0 && sky.open(at.add(0, 0.4, 0), Vec3.directionFromRotation(0, me.getYRot() + 20 * turn), 4 + speed * 8) < 4 + speed * 8) {
                turn = -turn;
                flipped = 25;
            }
            yaw = me.getYRot() + 20 * turn;
        }
        // Slow first, then down fast, then gently.
        pitch = speed > 0.75 ? -4 : over > 16 ? 40 : over > 9 ? 20 : 0;
    }
}

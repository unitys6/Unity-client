package unity.travel;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.modules.Module;
import unity.rendering.camera.CameraRig;
import unity.utils.Behind;

/**
 * Takes you somewhere, on foot or with an elytra, for one module at a time. It turns your view and works your ordinary
 * keys, over ground that was received, and never breaks or places anything. Press a movement key and it's yours again.
 *
 * <p>Client thread only.
 */
public final class Travel {
    /**
     * IDLE also after {@link #stop} and when you took over; {@link #reason} says which.
     */
    public enum State { IDLE, PLANNING, MOVING, ARRIVED, STUCK }

    /** AUTO flies when an elytra is worn, rockets are there and it's far, and walks otherwise and in the Nether. STEADY walks and sneaks wherever it's a long way down. */
    public enum Way { WALK, STEADY, FLY, AUTO }

    private static final Travel INSTANCE = new Travel();
    private static final int BUDGET = 150_000, TRIES = 3, STARTS = 4;
    private static final Minecraft mc = Minecraft.getInstance();

    private final Hands hands = new Hands();
    private final Ground ground = new Ground();
    private final Walker walker = new Walker(hands);
    private final Flyer flyer = new Flyer(hands);
    private boolean started;

    private State state = State.IDLE;
    private String reason = "";
    private Module owner;
    private BlockPos target;
    private int within;
    private Way way = Way.AUTO;
    /** No flight from here on: it was tried, or it's near enough. */
    private boolean grounded;
    /** Where it's going first because it can take off there, or null; and whether it has looked for such a place. */
    private BlockPos outlet;
    private boolean tried;
    /** How often it took off again after touching the ground too early. */
    private int starts;
    private boolean stopping;
    /** Flying on and on instead of to somewhere. */
    private boolean onward;

    /** The planning job that counts; older ones are ignored. */
    private volatile int job;
    private boolean copying, planning;
    private Planner.End end = Planner.End.NO_WAY;
    private int arrivals, tries, waited, ticks, detours, lastLeft, still;
    private final List<int[]> avoid = new ArrayList<>();
    private float health, lost;
    private double setBack;

    private Travel() {}

    public static Travel get() {
        return INSTANCE;
    }

    /** Listens to the game. Done by itself when somebody first wants to go somewhere. */
    public void start(EventManager events) {
        if (started) return;
        started = true;
        events.on(Events.Tick.class, e -> tick());
        events.on(Events.WorldChange.class, e -> {
            ground.clear();
            if (travelling()) finish(State.IDLE, "You left the world it was travelling in");
        });
        events.on(Events.ChunkLoad.class, e -> {
            if (travelling()) ground.arrived(e.chunk().getPos().x, e.chunk().getPos().z);
        });
        events.on(Events.ChunkUnload.class, e -> ground.changed(e.chunk().getPos().x, e.chunk().getPos().z));
        events.on(Events.BlockChange.class, e -> ground.changed(e.pos().getX() >> 4, e.pos().getZ() >> 4));
        events.on(Events.Correction.class, e -> {
            if (!travelling()) return;
            setBack++;
            if (e.before().distanceToSqr(e.after()) > 64 && !flyer.flying()) replan();
        });
    }

    /**
     * Goes to within some blocks of a place. Asking again for the same owner changes the target.
     *
     * @return false if another module is travelling, or you aren't in a world
     */
    public boolean go(Module owner, BlockPos target, int within, Way way) {
        if (mc.player == null || mc.level == null || travelling() && this.owner != owner) return false;
        start(UnityClient.get().events);
        boolean same = travelling() && !stopping && target.equals(this.target);
        this.within = Math.max(0, within);
        this.way = way;
        if (same) return true;
        this.owner = owner;
        this.target = target.immutable();
        stopping = grounded = onward = tried = false;
        outlet = null;
        tries = detours = still = starts = 0;
        setBack = lost = 0;
        health = mc.player.getHealth();
        avoid.clear();
        if (flyer.flying()) {
            flyer.to(this.target);
            return true;
        }
        walker.clear();
        state(State.PLANNING, "Looking for a way");
        replan();
        return true;
    }

    /**
     * Flies on and on in a direction and at a height, until it's stopped or has to land. Asking again changes how. Your
     * movement keys don't end this one.
     *
     * @return false if another module is travelling, or flying isn't possible; {@link #reason} says why
     */
    public boolean onward(Module owner, double yaw, double height, Pace pace) {
        if (mc.player == null || mc.level == null || travelling() && this.owner != owner) return false;
        if (onward && flyer.flying() && !stopping) {
            flyer.on(yaw, height, pace);
            return true;
        }
        start(UnityClient.get().events);
        this.owner = owner;
        target = mc.player.blockPosition();
        way = Way.FLY;
        String cant = Flyer.cant(BlockPos.containing(mc.player.position().add(Vec3.directionFromRotation(0, (float) yaw).scale(200))));
        if (cant != null) {
            finish(State.STUCK, cant);
            return false;
        }
        job++;
        copying = planning = stopping = grounded = false;
        walker.clear();
        lost = 0;
        health = mc.player.getHealth();
        onward = true;
        flyer.start(yaw, height, pace);
        state(State.MOVING, "Taking off");
        return true;
    }

    /** Degrees you've turned your view yourself since this was last asked, while it's flying onward. */
    public float turned() {
        return onward ? hands.turned() : 0;
    }

    /** Comes down where it is, as soon as it can, and is IDLE then. */
    public void land(Module owner, String why) {
        if (travelling() && this.owner == owner && flyer.flying()) flyer.land(why);
    }

    /** Gives you back the controls at once, also in the air. */
    public void letGo(Module owner) {
        if (travelling() && this.owner == owner) finish(State.IDLE, "You took over");
    }

    /** Stops. In the air it comes down first, and is IDLE once it has. */
    public void stop(Module owner) {
        if (!travelling() || this.owner != owner) return;
        if (flyer.flying()) {
            stopping = true;
            flyer.land("");
        } else {
            finish(State.IDLE, "Stopped");
        }
    }

    public boolean travelling() {
        return state == State.PLANNING || state == State.MOVING;
    }

    public State state() {
        return state;
    }

    /** In plain words, what it's doing or why it stopped. */
    public String reason() {
        return reason;
    }

    /** Whoever it's travelling for, or did last. */
    public Module owner() {
        return owner;
    }

    public BlockPos target() {
        return target;
    }

    /** What's still ahead, for drawing. */
    public List<Vec3> path() {
        if (!travelling() || mc.player == null) return List.of();
        return flyer.flying() ? flyer.ahead() : walker.ahead();
    }

    /** Where it will most likely fly in the next seconds, a point every two blocks. Empty unless it's in the air. */
    public List<Vec3> flight(int points) {
        return travelling() && mc.player != null && flyer.flying() && !mc.player.onGround() ? flyer.way(points) : List.of();
    }

    // ------------------------------------------------------------ every tick

    private void state(State now, String why) {
        state = now;
        reason = why;
    }

    private void finish(State now, String why) {
        job++;
        copying = planning = stopping = onward = false;
        hands.release();
        flyer.end();
        walker.clear();
        ground.clear();
        state(now, why);
    }

    private void tick() {
        if (!travelling()) return;
        LocalPlayer me = mc.player;
        ticks++;
        if (me.isDeadOrDying()) {
            finish(State.IDLE, "You died");
            return;
        }
        if (!onward && hands.yours()) {
            finish(State.IDLE, "You took over");
            return;
        }
        float now = me.getHealth(), by = Math.max(0, health - now);
        health = now;
        lost = lost * 0.95f + by;
        setBack *= 0.98;
        boolean hurt = lost >= 6 || by > 0 && now <= 6;
        if (flyer.flying()) {
            if (hurt && !onward) flyer.land("You were hurt");
            fly();
            return;
        }
        if (hurt) finish(State.STUCK, "You were hurt, so it stopped");
        else if (setBack > 6) finish(State.STUCK, "The server keeps setting you back");
        else if (me.isPassenger()) finish(State.STUCK, "You're riding something");
        else if (Behind.busy()) pause("Waiting until you close the screen");
        else if (CameraRig.get() != null && CameraRig.get().still()) pause("Waiting until Freecam is off");
        else walk(me);
    }

    private void pause(String why) {
        hands.release();
        reason = why;
        walker.rest();
    }

    // ------------------------------------------------------------ flying

    private double away() {
        return Math.hypot(target.getX() + 0.5 - mc.player.getX(), target.getZ() + 0.5 - mc.player.getZ());
    }

    /** @return whether it's flying now, or has given up */
    private boolean takeOff() {
        // Under the roof of the Nether there's too little room to fly far, so only when it's asked for.
        if (way == Way.WALK || way == Way.STEADY || way == Way.AUTO && mc.level.dimensionType().hasCeiling() || grounded || away() < Flyer.WORTH) return false;
        String cant = Flyer.cant(target);
        if (cant == null) {
            job++;
            copying = planning = false;
            walker.clear();
            hands.release();
            flyer.start(target);
            state(State.MOVING, "Taking off");
            return true;
        }
        if (way == Way.AUTO || outlet != null || !tried && out()) return false;
        finish(State.STUCK, cant);
        return true;
    }

    /** Sets off on foot to where it can take off, if there's such a place. Once for every journey. */
    private boolean out() {
        if (tried || grounded || way == Way.WALK || way == Way.STEADY || way == Way.AUTO && mc.level.dimensionType().hasCeiling() || away() < Flyer.WORTH) return false;
        tried = true;
        outlet = Flyer.outside(target);
        if (outlet == null || outlet.equals(mc.player.blockPosition())) {
            outlet = null;
            return false;
        }
        walker.clear();
        state(State.PLANNING, "Going outside to take off");
        replan();
        return true;
    }

    private void fly() {
        Flyer.Going going = flyer.tick();
        reason = flyer.doing();
        if (going == Flyer.Going.ON) return;
        String early = flyer.early();
        flyer.end();
        hands.release();
        if (stopping) finish(State.IDLE, "Stopped");
        else if (onward) finish(State.STUCK, early == null || early.isEmpty() ? "Landed" : early);
        else if ("You were hurt".equals(early)) finish(State.STUCK, "You were hurt, so it landed");
        else if (early != null && way == Way.FLY && away() > Flyer.WORTH) finish(State.STUCK, early + ", " + Math.round(away()) + " blocks before the end");
        else {
            // Touched the ground long before the end: up again, and only if that keeps happening is the rest on foot.
            grounded = early != null || away() < Flyer.WORTH || ++starts >= STARTS;
            tries = 0;
            state(State.PLANNING, grounded ? "Landed, looking for the rest of the way" : "Touched the ground, taking off again");
            replan();
        }
    }

    // ------------------------------------------------------------ walking

    private void replan() {
        job++;
        planning = false;
        copying = true;
        ground.want(mc.player.blockPosition(), target);
    }

    private void again(String why) {
        if (++tries > TRIES) {
            finish(State.STUCK, why);
            return;
        }
        walker.clear();
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) ground.changed(cx + x, cz + z);
        replan();
    }

    private boolean there(BlockPos at) {
        int dx = at.getX() - target.getX(), dy = at.getY() - target.getY(), dz = at.getZ() - target.getZ();
        return within == 0 ? dx == 0 && dz == 0 && Math.abs(dy) <= 1 : dx * dx + dy * dy + dz * dz <= within * within;
    }

    private void walk(LocalPlayer me) {
        if (there(me.blockPosition()) && (me.onGround() || me.isInWater())) {
            finish(State.ARRIVED, "There");
            return;
        }
        if ((ticks % 40 == 0 || walker.left() == 0 && copying) && me.onGround() && takeOff()) return;
        if (copying && ground.copy()) plan(me);
        if (walker.left() == 0) {
            hands.walk(me.getYRot(), false, me.isInWater(), false, false);
            if (copying || planning) {
                if (state != State.PLANNING) state(State.PLANNING, "Looking for a way");
            } else {
                edge();
            }
            return;
        }
        if (ticks % 5 == 0 && !walker.holds()) {
            again("Something keeps getting in the way");
            return;
        }
        switch (walker.tick()) {
            case LOST -> again("Couldn't get past " + me.blockPosition().toShortString());
            case DONE -> {
                walker.clear();
                hands.walk(me.getYRot(), false, me.isInWater(), false, false);
                if (outlet != null) {
                    outlet = null;
                    if (!takeOff()) replan();
                } else if (end == Planner.End.THERE) finish(State.ARRIVED, "There");
                else if (end == Planner.End.CLOSER && !copying && !planning) replan();
                waited = 0;
            }
            case ON -> {
                int left = walker.left();
                if (left < lastLeft && ++still > 12) tries = still = 0;
                lastLeft = left;
                state(State.MOVING, "Walking, " + Math.round(away()) + " blocks to go");
                // More has arrived since: look on from here while walking.
                if (end != Planner.End.THERE && left < 24 && ground.arrivals() > arrivals && !copying && !planning) replan();
            }
        }
    }

    /** At the end of the ground that's known. */
    private void edge() {
        waited++;
        state(State.PLANNING, "Waiting for the ground ahead to load");
        if (ground.arrivals() > arrivals && waited > 10) {
            replan();
        } else if (waited > 100) {
            waited = 0;
            avoid.add(new int[] {mc.player.getBlockX(), mc.player.getBlockZ()});
            if (avoid.size() > 4) finish(State.STUCK, "The ground further on isn't loading");
            else replan();
        }
    }

    private void plan(LocalPlayer me) {
        copying = false;
        planning = true;
        int mine = ++job;
        arrivals = ground.arrivals();
        Ground.Snapshot snapshot = ground.snapshot();
        double x = me.getX(), feet = me.getY() * 16, z = me.getZ();
        BlockPos to = outlet != null ? outlet : target;
        int near = outlet != null ? 0 : within;
        List<int[]> not = List.copyOf(avoid);
        boolean steady = way == Way.STEADY;
        UnityClient.get().workers.analysis(() -> {
            Planner.Plan plan;
            try {
                Planner planner = new Planner(snapshot.terrain(), steady);
                plan = planner.plan(planner.start(x, feet, z), to.getX(), to.getY(), to.getZ(), near, not, BUDGET, () -> job != mine);
            } catch (RuntimeException error) {
                UnityClient.LOG.error("Looking for a way failed", error);
                plan = new Planner.Plan(List.of(), Planner.End.NO_WAY, 0);
            }
            Planner.Plan found = plan;
            mc.execute(() -> {
                if (job == mine && planning) take(found, to);
            });
        });
    }

    private void take(Planner.Plan plan, BlockPos to) {
        planning = false;
        switch (plan.end()) {
            case CANCELLED -> {}
            case NO_START -> {
                if (++waited > 5) finish(State.STUCK, "Can't tell what you're standing on");
                else replan();
            }
            case NO_WAY -> {
                // On the way already: that end may still be of use.
                if (walker.left() > 0) return;
                if (outlet == null && out()) return;
                finish(State.STUCK, grounded && way != Way.WALK && way != Way.STEADY && away() < Flyer.WORTH ? "This is as near as it gets without digging or building" : "There's no way there on foot without digging or building");
            }
            default -> {
                // The target is known and still it leads away: only so often.
                if (plan.end() == Planner.End.EDGE && Sky.received(to.getX(), to.getZ())) {
                    Planner.Step last = plan.steps().getLast();
                    avoid.add(new int[] {last.x(), last.z()});
                    if (++detours > 3) {
                        if (outlet == null && out()) return;
                        finish(State.STUCK, "There's no way there on foot without digging or building");
                        return;
                    }
                }
                end = plan.end();
                waited = 0;
                lastLeft = Integer.MAX_VALUE;
                if (plan.steps().size() > 1 || end == Planner.End.THERE) walker.follow(plan.steps());
                else walker.clear();
            }
        }
    }
}

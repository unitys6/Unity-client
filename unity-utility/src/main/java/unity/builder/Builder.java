package unity.builder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import unity.modules.Module;
import unity.travel.Flood;
import unity.travel.Travel;
import unity.travel.View;
import unity.utils.Behind;
import unity.utils.UseKey;

/**
 * Builds a design the way you would: it walks to a good spot, looks at the side of a block, presses the use button, and
 * goes on. It has nothing but Minecraft's own keys, mouse buttons and camera to work with, and never sends anything
 * itself. What it does comes in this order, each tick:
 *
 * <ol>
 * <li>see what the server has said about the last clicks ({@link Waiting}),
 * <li>place whatever can be placed from here ({@link Shot}), in the order of the {@link Plan},
 * <li>otherwise look for a better place to stand ({@link Scout}): on foot, or on a few helper blocks ({@link Scaffold}),
 * <li>otherwise get helpers out of the way, prop up what floats, or leave what can't be done.
 * </ol>
 */
public final class Builder {
    public enum State { IDLE, BUILDING, PAUSED, DONE }

    /** What the player has set, asked anew every time. */
    public interface Wishes {
        /** Blocks a second, at most. */
        double speed();

        /** Whether other blocks in the way are taken out. */
        boolean clears();

        /** What to stand on where it's too high, the best first, by id. */
        Collection<String> helpers();
    }

    /** What the player should be told. */
    public interface Teller {
        void tell(boolean good, String title, String text);
    }

    private static final Minecraft mc = Minecraft.getInstance();
    /** The most a tick may take of the game's time, in nanoseconds. */
    private static final long THINK = 2_500_000;
    /** Ticks to get the crosshair right, and how many blocks to each side it looks for something to place. */
    private static final int AIMING = 50, REACH = 5;

    private final Module owner;
    private final Wishes wishes;
    private final Teller teller;
    private final Waiting waiting = new Waiting();
    private final Satchel satchel = new Satchel();
    private final Hands hands = new Hands();
    private final Doors doors = new Doors(hands);
    private final Digger digger;
    private final Scaffold scaffold;

    private Site site;
    private Progress progress;
    private Plan plan;
    private State state = State.IDLE;
    private String doing = "";
    /** Paused until these are there. */
    private Set<Item> needs = Set.of();

    private Shot shot;
    private Scout scout;
    private int patience, pace, clock, grace, level, placed, failures, missed;
    /** Where the feet were on the ground before the jump. */
    private double base;
    /** From here these can't be placed, until something changes. */
    private final Set<Integer> cannot = new HashSet<>();
    private BlockPos stood = BlockPos.ZERO;
    private boolean tidying;
    /** Going up on helpers here, to this height. */
    private BlockPos climb;
    /** Ticks spent building, and on which of them something was placed. */
    private int worked;
    private final Deque<Integer> times = new ArrayDeque<>();
    private int top;
    /** Leaning over this edge of that block, and whether it's on its way back. */
    private Direction over;
    private BlockPos ledge;
    private boolean back, leant;
    /** Up to this layer the helpers inside have been taken away. */
    private int cleared;
    private Scout.Found going;

    public Builder(Module owner, Wishes wishes, Teller teller) {
        this.owner = owner;
        this.wishes = wishes;
        this.teller = teller;
        digger = new Digger(hands, satchel, wishes);
        scaffold = new Scaffold(wishes);
    }

    // ------------------------------------------------------------ what you tell it

    /** Takes on a design at its place. It doesn't begin until {@link #start}. */
    public void set(Site site) {
        letGo();
        this.site = site;
        waiting.clear();
        progress = new Progress(site, waiting);
        plan = new Plan(site, progress);
        scaffold.clear();
        digger.forget();
        doors.forget();
        state = State.PAUSED;
        doing = "Ready to begin";
        placed = failures = level = worked = cleared = 0;
        times.clear();
        needs = Set.of();
    }

    /** Begins, or goes on after a pause. */
    public void start() {
        if (site == null || state == State.BUILDING) return;
        progress.again();
        plan.forget();
        state = State.BUILDING;
        needs = Set.of();
        level = 0;
        grace = 15;
        fresh();
    }

    public void pause(String why) {
        if (state != State.BUILDING) return;
        letGo();
        state = State.PAUSED;
        doing = why;
    }

    /** Forgets the design. What stands, stands. */
    public void cancel() {
        letGo();
        site = null;
        progress = null;
        state = State.IDLE;
        doing = "";
    }

    /** Another world: nothing that was seen counts any more. */
    public void elsewhere() {
        waiting.clear();
        if (site == null) return;
        letGo();
        progress.forget();
        if (state == State.BUILDING) {
            state = State.PAUSED;
            doing = "You left. Press Resume to go on";
        }
    }

    private void fresh() {
        shot = null;
        scout = null;
        going = null;
        climb = null;
        over = null;
        back = false;
        cannot.clear();
        patience = 0;
        tidying = false;
        doors.stop();
    }

    /** Lets go of every key it holds, except the ones you hold yourself. */
    private void letGo() {
        satchel.stop();
        hands.letGo();
        digger.stop();
        if (Travel.get().owner() == owner && Travel.get().travelling()) Travel.get().letGo(owner);
        fresh();
    }

    // ------------------------------------------------------------ what it tells you

    public Site site() {
        return site;
    }

    public Progress progress() {
        return progress;
    }

    public State state() {
        return state;
    }

    /** In plain words, what it's at or why it stopped. */
    public String doing() {
        return doing;
    }

    /** What it's waiting for you to bring. */
    public Set<Item> needs() {
        return needs;
    }

    /** Where the next block goes, or null. */
    public BlockPos next() {
        return shot == null ? digger.next() : shot.at();
    }

    /** How many it has placed in the last minute of building. */
    public int perMinute() {
        while (!times.isEmpty() && worked - times.peek() > 1200) times.poll();
        return worked < 100 ? 0 : (int) (times.size() * 1200L / Math.min(1200, worked));
    }

    /** Clicks that worked out, and that didn't. */
    public int placed() {
        return placed;
    }

    public int failures() {
        return failures;
    }

    public int delayMillis() {
        return waiting.delayMillis();
    }

    public Set<BlockPos> helpers() {
        return scaffold.all();
    }

    /** Helpers from before a restart. */
    public void helpers(Collection<BlockPos> from) {
        scaffold.addAll(from);
    }

    // ------------------------------------------------------------ what its parts need to know

    Wishes wishes() {
        return wishes;
    }

    Plan plan() {
        return plan;
    }

    Scaffold scaffold() {
        return scaffold;
    }

    /** Whether everything stands and only the helpers are left. */
    boolean finishing() {
        return level >= 10;
    }

    /** How far the view may turn in a tick. */
    static float turning(Wishes wishes) {
        return (float) Math.min(60, 14 + wishes.speed() * 4);
    }

    // ------------------------------------------------------------ each tick

    public void changed(BlockPos p) {
        if (progress == null) return;
        progress.look(p);
        if (p.distSqr(stood) < 100) cannot.clear();
    }

    public void tick() {
        if (site == null) return;
        clock++;
        plan.tick();
        plan.clears = wishes.clears() && level == 0;
        for (Waiting.Answer a : waiting.tick()) answered(a);
        progress.sweep(state == State.BUILDING || !progress.seen() ? 1_000_000 : 200_000);
        if (state == State.PAUSED && !needs.isEmpty() && !Behind.busy() && clock % 10 == 0 && needs.stream().anyMatch(i -> plan.carried(i) > 0)) {
            teller.tell(true, "Going on", "You've got some of what was missing");
            start();
        }
        if (state != State.BUILDING) return;
        worked++;
        if (!mc.player.isAlive() || mc.player.isSpectator()) {
            pause("You died");
            return;
        }
        if (satchel.busy()) {
            doing = "Getting blocks out of the inventory";
            // It opens for nobody who sneaks or walks, and the last block may have been one for sneaking.
            if (!satchel.open()) hands.letGo();
            satchel.tick();
            if (satchel.shut()) pause("Your inventory won't open. Press Resume to try again");
            return;
        }
        if (!UseKey.handsFreeBehind()) {
            hands.letGo();
            doing = Behind.busy() ? "Waiting until you close the window" : "Waiting until your hands are free";
            return;
        }
        if (grace > 0) grace--;
        else if (Hands.yours()) {
            pause("You took over. Press Resume to go on");
            return;
        }
        if (!progress.seen()) {
            doing = "Looking at what's there";
            return;
        }
        if (pace > 0) pace--;
        if (Travel.get().travelling()) {
            if (Travel.get().owner() != owner) doing = "Waiting for " + Travel.get().owner().name;
            return;
        }
        if (waiting.hangs()) {
            hands.letGo();
            doing = "The server isn't answering";
            return;
        }
        if (digger.next() != null) {
            dig();
            return;
        }
        if (doors.busy()) {
            doors.step(turning(wishes));
            return;
        }
        if (shot != null) {
            work();
            return;
        }
        // In the air or still sliding there's nothing to be planned.
        if (over != null ? lean() : !settled()) return;
        if (going != null) {
            arrived();
            return;
        }
        if (climb != null && climb()) return;
        if (tidying) {
            tidy();
            return;
        }
        if (scout == null && choose()) {
            if (shot != null) work();
            return;
        }
        seek();
    }

    private static boolean settled() {
        return mc.player.onGround() && still();
    }

    private static boolean still() {
        return mc.player.getDeltaMovement().horizontalDistance() < 0.02;
    }

    private void answered(Waiting.Answer a) {
        Shot s = a.shot();
        int i = site.index(s.at());
        cannot.clear();
        if (i >= 0) progress.look(i);
        if (a.placed()) {
            placed++;
            times.add(worked);
            scaffold.props().remove(s.at());
            // A helper brings nothing nearer by itself: what didn't work before it may not work now.
            if (!fromDesign(s)) return;
            level = missed = 0;
            plan.placed(i);
            plan.anyOrder = false;
            digger.placed(s.at());
            return;
        }
        failures++;
        scaffold.remove(s.at());
        if (i >= 0 && s.piece() == site.piece(i)) plan.fail(i);
        // The rest that builds on it may not hold either.
        else climb = null;
    }

    // ------------------------------------------------------------ placing

    /** Looks for something to place from right here. @return whether there's something, or more to look at */
    private boolean choose() {
        BlockPos cell = mc.player.blockPosition();
        if (!cell.equals(stood)) {
            stood = cell;
            cannot.clear();
            missed = 0;
        }
        // It looked good from here twice, and wasn't.
        if (missed >= 2) return false;
        if (waiting.full()) {
            doing = "Waiting for the server";
            return true;
        }
        long until = System.nanoTime() + THINK;
        Vec3 feet = mc.player.position();
        BlockPos dig = digs(feet);
        if (dig != null) {
            digger.add(dig);
            return true;
        }
        for (BlockPos p : scaffold.props()) {
            if (!mc.level.getBlockState(p).canBeReplaced()) continue;
            Piece with = scaffold.block(plan);
            shot = with == null ? null : Shot.find(feet, Shot.From.FLOOR, p, with);
            if (shot != null) return begin();
        }
        List<Integer> near = near(feet);
        near.sort(Comparator.comparingDouble(i -> cost(i, feet)));
        for (int hop = 0; hop < 2; hop++) {
            if (hop == 1 && !Scout.headroom(cell)) break;
            for (int i : near) {
                int key = i * 6 + hop;
                if (cannot.contains(key)) continue;
                if (hop == 1 && site.pos(i).getY() < cell.getY()) continue;
                shot = Shot.find(feet, hop == 1 ? Shot.From.JUMP : Shot.From.FLOOR, site.pos(i), site.piece(i));
                if (shot != null) return begin();
                cannot.add(key);
                // The rest on the next tick.
                if (System.nanoTime() > until) return true;
            }
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!Scout.edge(cell, d)) continue;
            Vec3 out = Vec3.atBottomCenterOf(cell).add(d.getUnitVec3().scale(Shot.LEAN));
            for (int i : near) {
                int key = i * 6 + 2 + d.get2DDataValue();
                if (cannot.contains(key)) continue;
                shot = Shot.find(out, Shot.From.EDGE, d, site.pos(i), site.piece(i));
                if (shot != null) return begin();
                cannot.add(key);
                if (System.nanoTime() > until) return true;
            }
        }
        return false;
    }

    private boolean begin() {
        patience = 0;
        base = mc.player.getY();
        doing = scaffold.has(shot.at()) || !fromDesign(shot) ? "Putting up something to stand on" : "Placing " + shot.piece().want().getBlock().getName().getString();
        return true;
    }

    private boolean fromDesign(Shot s) {
        int i = site.index(s.at());
        return i >= 0 && site.piece(i) == s.piece();
    }

    /** Open places near a spot, by their number. */
    List<Integer> near(Vec3 feet) {
        int r = REACH;
        List<Integer> out = new ArrayList<>();
        BlockPos at = BlockPos.containing(feet), c = site.corner;
        boolean outside = site.outside(feet);
        for (int y = Math.max(0, at.getY() - 5 - c.getY()); y <= Math.min(site.high - 1, at.getY() + 7 - c.getY()); y++)
            for (int z = Math.max(0, at.getZ() - r - c.getZ()); z <= Math.min(site.deep - 1, at.getZ() + r - c.getZ()); z++)
                for (int x = Math.max(0, at.getX() - r - c.getX()); x <= Math.min(site.wide - 1, at.getX() + r - c.getX()); x++) {
                    int i = (y * site.deep + z) * site.wide + x;
                    if (progress.is(i) == Progress.MISSING && plan.open(i) && (outside || plan.outside.isEmpty() || !plan.outside.contains(site.pos(i)))) out.add(i);
                }
        return out;
    }

    /** What to do first: small things that would be shut in, then from below, and then whatever needs the least turning. */
    private double cost(int i, Vec3 feet) {
        Vec3 by = Vec3.atCenterOf(site.pos(i)).subtract(feet.add(0, Shot.STANDING, 0));
        double turn = Math.abs(net.minecraft.util.Mth.wrapDegrees(Look.yaw(by) - mc.player.getYRot())) + Math.abs(Look.pitch(by) - mc.player.getXRot());
        return (site.piece(i).kind() == Piece.Kind.DECOR ? 0 : 1000) + site.layer(i) * 100 + turn * 0.25 - by.length() * 3;
    }

    /** Gets one click right: the block in the hand, the view, the sneaking or the jump, and then the button. */
    private void work() {
        if (!mc.level.getBlockState(shot.at()).canBeReplaced() && Match.of(mc.level.getBlockState(shot.at()), shot.piece().want()) != Match.PART) {
            drop();
            return;
        }
        Satchel.Got got = satchel.hold(shot.piece().item(), plan.soon(6));
        if (got != Satchel.Got.YES) {
            if (got == Satchel.Got.NONE) drop();
            hands.jump(false);
            return;
        }
        if (++patience > AIMING) {
            int i = site.index(shot.at());
            if (fromDesign(shot)) {
                cannot.add(i * 6 + (shot.over() != null ? shot.over().get2DDataValue() + 2 : shot.hops() ? 1 : 0));
                plan.stale(mc.player.blockPosition(), 0);
                missed++;
            } else climb = null;
            drop();
            return;
        }
        hands.sneak(shot.sneaks());
        if (shot.over() != null && !leans(shot.over())) return;
        if (pace <= 0 && !waiting.full() && (shot.hops() || settled()) && still() && shot.ready()) {
            hands.use();
            waiting.add(shot);
            if (!fromDesign(shot)) scaffold.add(shot.at());
            int i = site.index(shot.at());
            if (i >= 0) progress.look(i);
            pace = Math.max(1, (int) Math.round(20 / wishes.speed()));
            shot = null;
            hands.jump(false);
            return;
        }
        // Before a jump it already looks where it has to from up there.
        double eye = shot.hops() && mc.player.onGround() ? base + Shot.HOP + Shot.STANDING : mc.player.getEyeY();
        Vec3 by = shot.point().subtract(mc.player.getX(), eye, mc.player.getZ());
        float yaw = Math.hypot(by.x, by.z) < 0.05 ? mc.player.getYRot() : Look.yaw(by), pitch = Look.pitch(by);
        View.toward(yaw, pitch, turning(wishes));
        boolean looks = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - mc.player.getYRot())) < 6 && Math.abs(pitch - mc.player.getXRot()) < 6;
        hands.jump(shot.hops() && mc.player.onGround() && looks && pace <= 2 && !waiting.full());
    }

    // ------------------------------------------------------------ over the edge

    /** Sneaks out over the edge of the block it stands on. @return whether it's there, and still */
    private boolean leans(Direction to) {
        if (over == null) {
            over = to;
            ledge = mc.player.blockPosition();
            leant = false;
        }
        // What was just placed may be in the way of going any further, and needn't be.
        boolean there = leant || mc.player.horizontalCollision || out() >= Shot.LEAN - 0.06;
        hands.walk(there ? null : to);
        return there && still();
    }

    /** How far it's out from the middle of its block. */
    private double out() {
        return mc.player.position().subtract(Vec3.atBottomCenterOf(ledge)).dot(over.getUnitVec3());
    }

    /** Out there: whatever else can be placed, and back when that's all. @return whether it's still at it */
    private boolean lean() {
        if (waiting.full()) return true;
        if (back) {
            hands.sneak(true);
            hands.walk(out() > 0.25 ? over.getOpposite() : null);
            if (out() > 0.25 && ++patience < AIMING) return true;
            over = null;
            back = false;
            patience = 0;
            hands.letGo();
            return false;
        }
        Vec3 feet = mc.player.position();
        List<Integer> near = near(feet);
        near.sort(Comparator.comparingDouble(i -> cost(i, feet)));
        for (int i : near) {
            if (cannot.contains(i * 6 + 2 + over.get2DDataValue())) continue;
            shot = Shot.find(feet, Shot.From.EDGE, over, site.pos(i), site.piece(i));
            if (shot != null) {
                leant = true;
                return begin();
            }
        }
        // What was just placed has to be there before the next one can hold on to it.
        if (!waiting.none()) return true;
        back = true;
        patience = 0;
        return true;
    }

    private void drop() {
        shot = null;
        hands.jump(false);
        hands.sneak(false);
    }

    // ------------------------------------------------------------ helpers

    /** One more helper under the feet. @return whether it's still at it */
    private boolean climb() {
        BlockPos cell = mc.player.blockPosition();
        if (cell.getX() != climb.getX() || cell.getZ() != climb.getZ() || cell.getY() >= top) {
            climb = null;
            return false;
        }
        if (!waiting.none()) return true;
        Piece with = scaffold.block(plan);
        if (with == null) {
            lacks(Set.of(), "It's too high from the ground. It needs a few blocks to stand on, such as dirt or cobblestone");
            return true;
        }
        shot = Scout.headroom(cell) ? Shot.find(mc.player.position(), Shot.From.JUMP, cell, with) : null;
        if (shot == null) {
            plan.stale(cell, 0);
            climb = null;
            return false;
        }
        begin();
        doing = "Going up, " + (top - cell.getY()) + " to go";
        return true;
    }

    /** Takes its helpers away again, from the top down. */
    private void tidy() {
        scaffold.look();
        if (scaffold.isEmpty()) {
            tidying = false;
            scout = null;
            return;
        }
        BlockPos dig = scaffold.removable(mc.player.position());
        if (dig != null) {
            doing = "Taking its helper blocks away";
            digger.add(dig);
            return;
        }
        if (scout == null) scout = new Scout(this, true);
        if (!scout.step(System.nanoTime() + THINK)) return;
        Scout.Found to = scout.best();
        scout = null;
        if (to != null && Travel.get().go(owner, to.spot().cell(), 0, Travel.Way.STEADY)) {
            if (to.lift() > 0) going = to;
            else plan.stale(to.spot().cell(), Plan.TIDYING);
            return;
        }
        tidying = false;
    }

    // ------------------------------------------------------------ breaking

    /** Something to take out from there, if it's time for that. */
    BlockPos digs(Vec3 feet) {
        return digger.wanted(level == 0) ? digger.here(feet, site, progress, plan, scaffold) : null;
    }

    /** Everything that could be taken out now, from wherever. */
    List<BlockPos> digs() {
        return digger.wanted(level == 0) ? digger.all(site, progress, plan, scaffold) : List.of();
    }

    private void dig() {
        BlockPos p = digger.next();
        if (!scaffold.has(p)) doing = "Taking out " + mc.level.getBlockState(p).getBlock().getName().getString();
        switch (digger.step()) {
            case GONE -> cannot.clear();
            case STUCK -> plan.stale(p, Plan.DIGGING);
            default -> {
            }
        }
    }

    // ------------------------------------------------------------ somewhere else

    private void seek() {
        BlockPos me = mc.player.blockPosition(), low = site.corner, far = site.far();
        int dx = Math.max(0, Math.max(low.getX() - me.getX(), me.getX() - far.getX())), dz = Math.max(0, Math.max(low.getZ() - me.getZ(), me.getZ() - far.getZ()));
        if (Math.max(dx, dz) > 20) {
            BlockPos to = new BlockPos(Math.clamp(me.getX(), low.getX(), far.getX()), Math.clamp(me.getY(), low.getY(), far.getY()), Math.clamp(me.getZ(), low.getZ(), far.getZ()));
            doing = "Walking to the site";
            if (Travel.get().state() == Travel.State.STUCK && Travel.get().owner() == owner && clock > 100) {
                stop("It can't get there", Travel.get().reason());
                return;
            }
            Travel.get().go(owner, to, 12, Travel.Way.WALK);
            return;
        }
        if (scout == null) {
            // What stands inside has to go before the roof is on.
            if (progress.lowest() > cleared) {
                cleared = progress.lowest();
                if (scaffold.within(site)) {
                    tidying = true;
                    return;
                }
            }
            plan.lacking.clear();
            scout = new Scout(this, false);
        }
        doing = "Looking for a good place to stand";
        if (!scout.step(System.nanoTime() + THINK)) return;
        Scout.Found to = scout.best();
        boolean shut = scout.shut();
        scout = null;
        if (to == null) {
            otherwise(shut);
            return;
        }
        // Rather in through the door and up the stairs than up outside on helpers.
        if (to.lift() > 2 && door(true)) return;
        going = to;
        if (to.spot().cell().equals(me)) return;
        doing = "Walking to a better place";
        if (!Travel.get().go(owner, to.spot().cell(), 0, Travel.Way.STEADY)) going = null;
    }

    /** The walk is over, one way or another. */
    private void arrived() {
        Scout.Found to = going;
        going = null;
        BlockPos me = mc.player.blockPosition();
        // If nothing comes of it, it isn't chosen again.
        plan.stale(to.spot().cell(), tidying ? Plan.TIDYING - 10 * to.lift() : to.lift());
        if (me.getX() != to.spot().x() || me.getZ() != to.spot().z() || to.lift() == 0) return;
        climb = me;
        top = me.getY() + to.lift();
    }

    /** Nothing can be placed from anywhere, as things are. One way out after the other. */
    private void otherwise(boolean shut) {
        if (progress.count(Progress.MISSING) == 0) {
            finish(shut);
            return;
        }
        if (!plan.lacking.isEmpty()) {
            lacks(Set.copyOf(plan.lacking), null);
            return;
        }
        if (plan.resting()) {
            doing = "Trying again in a moment";
            return;
        }
        switch (level++) {
            // It may stand in its own way.
            case 0 -> tidying = !scaffold.isEmpty();
            case 1 -> scaffold.prop(site, progress, plan);
            case 2 -> plan.anyOrder = true;
            case 3 -> {
                // Doors come first, and each lets it try everything once more.
                if (door(true)) level = doors.busy() ? 0 : 3;
                else if (shut) breakOut();
            }
            default -> {
                level = 0;
                for (int i = 0; i < site.size(); i++) if (plan.next(i)) progress.leave(i);
                plan.anyOrder = false;
                scaffold.props().clear();
            }
        }
    }

    private void finish(boolean shut) {
        if (!scaffold.isEmpty() && level < 10) {
            level = 10;
            tidying = true;
            return;
        }
        if (!scaffold.isEmpty() && shut && door(true)) {
            level = doors.busy() ? 9 : 10;
            return;
        }
        if (door(false)) return;
        if (shut && level < 11 && !hasDoors()) {
            level = 11;
            breakOut();
            return;
        }
        letGo();
        state = State.DONE;
        List<String> rest = new ArrayList<>();
        if (progress.left() > 0) rest.add(progress.left() + " couldn't be placed");
        if (progress.wrong() > 0) rest.add(progress.wrong() + " have another block in their place");
        if (progress.yours() > 0) rest.add(progress.yours() + " are left for you, such as water");
        if (!scaffold.isEmpty()) rest.add(scaffold.all().size() + " helper blocks are still there");
        doing = rest.isEmpty() ? "Finished" : "Finished, but " + String.join(", ", rest);
        teller.tell(rest.isEmpty(), site.design.name() + " is built", progress.done() + " of " + progress.all() + " blocks" + (rest.isEmpty() ? "" : ". " + String.join(", ", rest)));
    }

    private void stop(String title, String why) {
        pause(title + ". " + why);
        teller.tell(false, title, why);
    }

    private void lacks(Set<Item> items, String why) {
        letGo();
        state = State.PAUSED;
        needs = items.isEmpty() ? scaffold.items() : items;
        doing = why != null ? why : items.size() == 1 ? "Out of " + items.iterator().next().getName(new net.minecraft.world.item.ItemStack(items.iterator().next())).getString() : "Out of " + items.size() + " kinds of blocks";
        teller.tell(false, "Paused: blocks are missing", doing + ". It goes on by itself once you have some");
    }

    /** Goes to the nearest door that's to be opened, or closed again, and does it. @return false when there's none */
    private boolean door(boolean open) {
        Flood.Spot s = doors.find(site, open);
        if (s == null) return false;
        doing = open ? "Opening the door" : "Closing the door again";
        if (s.cell().equals(mc.player.blockPosition())) doors.begin(site, open);
        else if (Travel.get().go(owner, s.cell(), 0, Travel.Way.STEADY)) going = new Scout.Found(s, 0, 1);
        else return false;
        return true;
    }

    private boolean hasDoors() {
        for (int i = 0; i < site.size(); i++) if (site.piece(i).kind() == Piece.Kind.DOOR) return true;
        return false;
    }

    /** It has walled itself in: opens the wall where it's thinnest, two blocks high, and closes it again from outside. */
    private void breakOut() {
        Flood flood = new Flood(site.corner.offset(-1, -1, -1), site.far().offset(1, 1, 1));
        Flood.Spot s;
        while ((s = flood.next()) != null) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos in = s.cell().relative(d), out = in.relative(d);
                if (site.outside(Vec3.atCenterOf(in)) || !site.outside(Vec3.atCenterOf(out)) || !Scout.free(out) || !Scout.free(out.above()) || Scout.free(out.below()) && Scout.free(out.below(2)) && Scout.free(out.below(3)) || !own(in) || !own(in.above())) continue;
                // What hangs on the wall may be in the way of it.
                Vec3 eye = s.at().add(0, Shot.STANDING, 0);
                if (!Scout.free(in) && Digger.seen(eye, in) == null || !Scout.free(in.above()) && Digger.seen(eye, in.above()) == null) continue;
                if (!s.cell().equals(mc.player.blockPosition())) {
                    going = new Scout.Found(s, 0, 1);
                    level--;
                    Travel.get().go(owner, s.cell(), 0, Travel.Way.STEADY);
                    return;
                }
                for (BlockPos p : List.of(in.above(), in)) if (!Scout.free(p)) {
                    digger.add(p);
                    plan.outside.add(p);
                }
                return;
            }
        }
    }

    private boolean own(BlockPos p) {
        return Scout.free(p) || digger.mine(p);
    }
}

package unity.modules.exploration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.*;
import unity.travel.Travel;
import unity.travel.View;
import unity.utils.Finds;
import unity.utils.Keys;
import unity.utils.UseKey;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.underground.UndergroundIntel;

/**
 * Digs a hole straight down with the ordinary attack key, to what stands out nearby or to a height. Before every block it
 * looks at what the server has sent around and under it, and stops where there's lava, water, a drop, or nothing known.
 */
@ModuleInfo(id = "dig-down", name = "Dig Down", category = Category.EXPLORATION, icon = "shovel", since = "1.8", description = "Goes to what stands out nearby, such as a sus chunk, and digs straight down to it. Stops before lava, water or a drop, and when a tool is nearly worn out.")
public final class DigDown extends Module {
    public enum Where { FIND, HEIGHT }

    private enum Step { GO, CENTRE, DIG, DONE }

    /** How it ended: at what it dug to, on something with things in it, for want of a tool, because the ground wasn't sent, because you took over, or for any other reason. */
    public enum End { ARRIVED, BLOCK, TOOL, UNSENT, YOURS, OTHER }

    /** Ticks to wait for ground the server holds back, and to give up on a block that won't break. */
    private static final int PATIENCE = 120, STUBBORN = 1200;

    private final ModeSetting<Where> where = add(new ModeSetting<>("Dig to", "Find: what stands out the most nearby, hidden blocks first. Height: straight down from where you stand.", Where.FIND));
    private final NumberSetting range = add(Setting.when(() -> where.get() == Where.FIND, new NumberSetting("Look within", "How far around you it looks for one.", 128, 16, 512, 16, " m")));
    private final NumberSetting above = add(Setting.when(() -> where.get() == Where.FIND, new NumberSetting("Stop above it", "So many blocks over what it digs to, so you don't fall into a base.", 3, 1, 16, 1, " m")));
    private final NumberSetting height = add(Setting.when(() -> where.get() == Where.HEIGHT, new NumberSetting("Height", "Where it stops.", -50, -63, 320, 1, "")));
    private final NumberSetting drop = add(new NumberSetting("Deepest drop", "It stops before a fall of more than this. Three doesn't hurt.", 3, 1, 20, 1, " m"));
    private final BoolSetting wet = add(new BoolSetting("Stop at water", "Lava always stops it.", true));
    private final NumberSetting spare = add(new NumberSetting("Protect tools below", "Stops when the best one has this little durability left.", 5, 0, 50, 1, "%"));
    private final BoolSetting back = add(new BoolSetting("Switch back", "Returns to what you held when it's done.", true));

    /** The holes it has dug in this world. */
    private final List<int[]> dug = new ArrayList<>();
    private Step step = Step.DONE;
    private Finds.Hit goal;
    private BlockPos column, asked, digging;
    private int bottom, waited, stuck, before = -1;
    private float health;
    private boolean holding, walking;
    private String why = "";
    private End end = End.OTHER;
    /** What another module sent it to, or null. */
    private Finds.Hit given;

    public DigDown() {
        on(Events.WorldChange.class, e -> {
            dug.clear();
            if (step != Step.DONE) stop("You're in another world now", false);
        });
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    /** Called once every module exists: what stands out is worked out while it's on. */
    public void connect(UndergroundIntel underground, WorldIntel world) {
        underground.user(() -> isEnabled() && where.get() == Where.FIND);
        world.user(this::isEnabled);
    }

    /** Digs to one place, and right down to it. Ends by switching itself off, see {@link #end}. */
    public void to(Finds.Hit hit) {
        if (isEnabled()) setEnabled(false);
        given = hit;
        setEnabled(true);
    }

    private void begin() {
        why = "";
        // Until it says otherwise: switched off from outside.
        end = End.YOURS;
        goal = null;
        column = asked = digging = null;
        waited = stuck = 0;
        before = -1;
        health = mc.player.getHealth();
        if (given == null && where.get() == Where.HEIGHT) {
            column = mc.player.blockPosition();
            bottom = height.i();
            step = Step.CENTRE;
            return;
        }
        step = Step.GO;
    }

    private void tick() {
        if (step == Step.DONE) return;
        waited++;
        float now = mc.player.getHealth();
        boolean hurt = now < health - 0.01f;
        health = now;
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) stop("You can't dig now", false);
        else if (hurt && step != Step.GO) stop("You were hurt", false);
        else if (step != Step.GO && yours()) stop("You took over", End.YOURS);
        else if (step != Step.GO && !UseKey.handsFreeBehind()) release();
        else switch (step) {
            case GO -> go();
            case CENTRE -> centre();
            case DIG -> dig();
            default -> {}
        }
    }

    /** A shaft it dug before is no find. */
    private boolean yours(Evidence e) {
        int[] b = e.box();
        return b != null && dug.stream().anyMatch(d -> d[0] >= b[0] - 1 && d[0] <= b[3] + 1 && d[1] >= b[2] - 1 && d[1] <= b[5] + 1);
    }

    private static boolean yours() {
        var o = mc.options;
        return mc.screen == null && (Keys.held(o.keyUp) || Keys.held(o.keyDown) || Keys.held(o.keyLeft) || Keys.held(o.keyRight) || Keys.held(o.keyJump));
    }

    // ------------------------------------------------------------ getting there

    private void go() {
        if (goal == null) {
            if (waited % 10 != 1) return;
            goal = given != null ? given : Finds.best(mc.player.chunkPosition().x, mc.player.chunkPosition().z, range.i() / 16, mc.player.getBlockY() - above.i(), this::yours);
            if (goal == null) {
                // Reports take a while after joining.
                if (waited > 100 && UnityClient.get().world.waiting() == 0 || waited > 600) stop("Nothing stands out within " + range.i() + " m", false);
                return;
            }
            int over = given != null ? 1 : above.i();
            if (goal.y() + over >= mc.player.getBlockY() && Math.hypot(goal.x() - mc.player.getX(), goal.z() - mc.player.getZ()) < 8) {
                stop(capital(goal.what()) + " is right here, not under you", true);
                return;
            }
            bottom = goal.y() + over;
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Digging to a find", goal.what() + ", at " + goal.x() + " " + goal.y() + " " + goal.z());
            waited = 0;
        }
        if (asked == null) {
            // Its height comes with its chunk.
            if (!mc.level.getChunkSource().hasChunk(goal.x() >> 4, goal.z() >> 4)) {
                stop("It's too far away", false);
                return;
            }
            asked = place();
            if (asked == null) {
                stop("There's nowhere to dig from over it", false);
                return;
            }
        }
        Travel t = Travel.get();
        if (mc.player.blockPosition().equals(asked) && mc.player.onGround()) {
            if (t.owner() == this && t.travelling()) t.stop(this);
            arrive();
            return;
        }
        if (t.owner() == this && asked.equals(t.target())) {
            if (t.state() == Travel.State.ARRIVED) {
                arrive();
                return;
            }
            if (t.state() == Travel.State.STUCK) {
                stop("Can't get over it: " + t.reason(), false);
                return;
            }
            if (t.state() == Travel.State.IDLE && waited > 5) {
                stop(t.reason(), End.YOURS);
                return;
            }
        }
        if (waited % 20 == 1) t.go(this, asked, 0, Travel.Way.WALK);
    }

    private void arrive() {
        column = mc.player.blockPosition();
        step = Step.CENTRE;
        waited = 0;
    }

    /** Dry ground to stand on, right over the find or as near to that as it gets. */
    private BlockPos place() {
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        // Not at the bottom of a hole that's there already.
        int[] heights = new int[81];
        for (int i = 0; i < 81; i++) heights[i] = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, goal.x() + i % 9 - 4, goal.z() + i / 9 - 4);
        java.util.Arrays.sort(heights);
        for (int x = goal.x() - 4; x <= goal.x() + 4; x++) for (int z = goal.z() - 4; z <= goal.z() + 4; z++) {
            if (!mc.level.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
            BlockPos at = new BlockPos(x, mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            BlockState under = mc.level.getBlockState(at.below());
            double far = Math.hypot(x - goal.x(), z - goal.z());
            if (far >= least || at.getY() < heights[40] - 3 || !under.getFluidState().isEmpty() || !mc.level.getFluidState(at).isEmpty() || !under.isCollisionShapeFullBlock(mc.level, at.below())) continue;
            least = far;
            best = at;
        }
        return best;
    }

    /** On the middle of the block: standing on two of them, breaking one doesn't let you down. */
    private void centre() {
        double dx = column.getX() + 0.5 - mc.player.getX(), dz = column.getZ() + 0.5 - mc.player.getZ(), off = Math.hypot(dx, dz);
        look(off > 0.12 ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : mc.player.getYRot(), 60);
        boolean aimed = Math.abs(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot())) < 25;
        walking = true;
        Keys.set(mc.options.keyShift, off > 0.12);
        Keys.set(mc.options.keyUp, off > 0.12 && aimed && waited % 3 != 0);
        if (off <= 0.12 && mc.player.onGround() && mc.player.getDeltaMovement().horizontalDistance() < 0.02 || waited > 200) {
            still();
            step = Step.DIG;
            waited = stuck = 0;
            dug.add(new int[] {column.getX(), column.getZ()});
        }
    }

    // ------------------------------------------------------------ digging

    private void dig() {
        look(mc.player.getYRot(), 90);
        BlockPos feet = BlockPos.containing(mc.player.getX(), mc.player.getY() + 0.2, mc.player.getZ());
        if (!mc.player.onGround()) return;
        if (feet.getY() <= bottom) {
            stop(goal == null ? "Down at " + feet.getY() : capital(goal.what()) + (feet.getY() - goal.y() > 1 ? " is " + (feet.getY() - goal.y()) + " blocks under you" : " is right here"), true);
            return;
        }
        BlockPos next = feet.below();
        // What isn't a whole block, such as a slab or a path.
        if (mc.level.getBlockState(feet).getDestroySpeed(mc.level, feet) >= 0 && !mc.level.getBlockState(feet).getCollisionShape(mc.level, feet).isEmpty()) next = feet;
        String no = danger(next);
        if (no != null) {
            release();
            // Servers that hold the ground back send it once you're near.
            if (no.equals(UNKNOWN) && ++stuck < PATIENCE) return;
            stop(no, no.equals(UNKNOWN) ? End.UNSENT : mc.level.getBlockState(next).hasBlockEntity() ? End.BLOCK : End.OTHER);
            return;
        }
        if (!next.equals(digging)) {
            digging = next;
            stuck = 0;
            String tool = tool(mc.level.getBlockState(next));
            if (tool != null) {
                stop(tool, End.TOOL);
                return;
            }
        }
        if (++stuck > STUBBORN) {
            stop("The block under you doesn't break", false);
            return;
        }
        boolean there = mc.player.getXRot() > 80 && mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().getX() == next.getX() && hit.getBlockPos().getZ() == next.getZ();
        holding = true;
        Keys.set(mc.options.keyAttack, there);
    }

    private static final String UNKNOWN = "The server hasn't sent what's under you";

    /** Why the block under you had better stay, or null. */
    private String danger(BlockPos p) {
        BlockState state = mc.level.getBlockState(p);
        if (p.getY() < mc.level.getMinY() + 1) return "That's the bottom of the world";
        if (!known(p)) return UNKNOWN;
        if (state.hasBlockEntity()) return "There's " + a(state.getBlock().getName().getString()) + " under you";
        if (!state.isAir() && state.getDestroySpeed(mc.level, p) < 0) return state.getBlock().getName().getString() + " can't be broken";
        for (Direction d : Direction.values()) {
            if (d == Direction.UP) continue;
            BlockPos beside = p.relative(d);
            String fluid = fluid(beside);
            if (fluid != null) return "There's " + fluid + (d == Direction.DOWN ? " under the next block" : " beside the next block");
            // What falls can have lava behind it.
            if (d != Direction.DOWN && mc.level.getBlockState(beside).getBlock() instanceof FallingBlock) for (int up = 1; up <= 2; up++) {
                fluid = fluid(beside.above(up));
                if (fluid != null && beside.getY() + up < column.getY()) return "There's " + fluid + " beside the next block";
            }
        }
        // How far one falls once it's gone.
        int fall = 1;
        for (BlockPos q = p.below(); mc.level.getBlockState(q).getCollisionShape(mc.level, q).isEmpty(); q = q.below(), fall++) {
            if (!known(q)) return UNKNOWN;
            String fluid = fluid(q);
            if (fluid != null) return "There's " + fluid + " " + fall + " blocks under you";
            if (fall > drop.i()) {
                int deep = fall;
                while (q.getY() > mc.level.getMinY() && mc.level.getBlockState(q).getCollisionShape(mc.level, q).isEmpty() && fluid(q) == null) {
                    q = q.below();
                    deep++;
                }
                // Only the End has no floor. Elsewhere the server just hasn't said what's there.
                if (q.getY() <= mc.level.getMinY() && !mc.level.dimension().equals(net.minecraft.world.level.Level.END)) return UNKNOWN;
                return "There's a drop of " + deep + " blocks under you" + (fluid(q) != null ? ", into " + fluid(q) : "");
            }
        }
        return null;
    }

    private String fluid(BlockPos p) {
        var f = mc.level.getFluidState(p);
        return f.isEmpty() ? null : f.is(FluidTags.LAVA) ? "lava" : wet.get() ? "water" : null;
    }

    /** Whether what's here really was sent. A server that holds back the ground sends air or plain rock in its place. */
    private static boolean known(BlockPos p) {
        if (!mc.level.isLoaded(p)) return false;
        ChunkReport r = UnityClient.get().world.report(p.getX() >> 4, p.getZ() >> 4);
        return r == null || !r.masked.hides(p.getY());
    }

    /** Takes the best tool into the hand. @return why there's no going on, or null */
    private String tool(BlockState state) {
        if (mc.player.isCreative()) return null;
        Inventory all = mc.player.getInventory();
        int held = all.getSelectedSlot(), best = -1;
        double top = 0;
        boolean worn = false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = all.getItem(i);
            double speed = stack.getDestroySpeed(state);
            boolean fits = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
            if (stack.isDamageableItem() && (stack.getMaxDamage() - stack.getDamageValue()) * 100.0 / stack.getMaxDamage() < Math.max(1, spare.get())) {
                worn |= speed > 1;
                continue;
            }
            double score = (fits ? speed : speed / 100) + (i == held ? 0.01 : 0) + (stack.isDamageableItem() && speed <= 1 ? -0.5 : 0);
            if (score <= top) continue;
            top = score;
            best = i;
        }
        if (state.requiresCorrectToolForDrops() && top < 0.5) return worn ? "Your tools are nearly worn out" : "There's no tool in your hotbar for " + state.getBlock().getName().getString().toLowerCase(Locale.ROOT);
        if (best >= 0 && best != held) {
            if (before < 0) before = held;
            all.setSelectedSlot(best);
        }
        return null;
    }

    private static void look(float yaw, float pitch) {
        View.toward(yaw, pitch, 25);
    }

    // ------------------------------------------------------------ on and off

    private void still() {
        if (!walking) return;
        walking = false;
        for (var key : new net.minecraft.client.KeyMapping[] {mc.options.keyUp, mc.options.keyShift}) Keys.set(key, mc.screen == null && Keys.held(key));
    }

    private void release() {
        still();
        if (!holding) return;
        holding = false;
        Keys.set(mc.options.keyAttack, mc.screen == null && Keys.held(mc.options.keyAttack));
    }

    private void halt() {
        release();
        if (Travel.get().owner() == this && Travel.get().travelling()) Travel.get().stop(this);
        if (back.get() && before >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(before);
        before = -1;
        step = Step.DONE;
    }

    private void stop(String reason, boolean good) {
        stop(reason, good ? End.ARRIVED : End.OTHER);
    }

    private void stop(String reason, End how) {
        boolean good = how == End.ARRIVED;
        halt();
        why = reason;
        end = how;
        if (mc.player != null) {
            UnityClient.get().notifications.post(good ? NotificationManager.Type.SUCCESS : NotificationManager.Type.WARNING, good ? "You're there" : "Dig Down stopped", reason);
            CommandManager.say("Dig Down: " + reason + ".");
            if (good) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
        }
        setEnabled(false);
    }

    private static String capital(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String a(String name) {
        return ("AEIOU".indexOf(name.charAt(0)) >= 0 ? "an " : "a ") + name.toLowerCase(Locale.ROOT);
    }

    private void draw(WorldCanvas c) {
        if (step == Step.DONE || goal == null && column == null) return;
        int own = Theme.accent();
        double x = (column != null ? column.getX() : goal.x()) + 0.5, z = (column != null ? column.getZ() : goal.z()) + 0.5;
        c.throughWalls(true);
        Vec3 me = mc.player.position();
        c.fill(new AABB(x - 0.5, bottom, z - 0.5, x + 0.5, column != null ? Math.max(bottom, me.y) : Math.max(bottom, asked == null ? me.y : asked.getY()), z + 0.5), Theme.fade(own, 0.2f), Theme.fade(own, 0.05f));
        if (goal != null) c.corners(new AABB(goal.x(), goal.y(), goal.z(), goal.x() + 1, goal.y() + 1, goal.z() + 1).inflate(0.03), 0.3f, 2, own);
    }

    /** What it said last when it stopped, or "" while it's at work. */
    public String why() {
        return why;
    }

    /** How it ended the last time. */
    public End end() {
        return end;
    }

    @Override
    protected void onEnable() {
        if (mc.player == null || mc.level == null) {
            step = Step.DONE;
            return;
        }
        begin();
    }

    @Override
    protected void onDisable() {
        if (step != Step.DONE) halt();
        given = null;
    }

    @Override
    public String status() {
        return switch (step) {
            case GO -> goal == null ? "looking" : "going there";
            case CENTRE, DIG -> mc.player == null ? null : Math.max(0, mc.player.getBlockY() - bottom) + " m to go";
            case DONE -> null;
        };
    }
}

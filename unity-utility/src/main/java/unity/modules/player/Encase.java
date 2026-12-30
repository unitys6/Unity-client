package unity.modules.player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.craft.Afoot;
import unity.craft.Place;
import unity.craft.Shell;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.travel.Aim;
import unity.travel.Travel;
import unity.utils.Clicks;
import unity.utils.Keys;
import unity.utils.UseKey;

/**
 * Builds a shell or a room around the block you look at. Every block goes against a side you can see and reach from
 * where you stand, one click at a time; for the rest it walks around, and what's out of reach stays outlined.
 */
@ModuleInfo(id = "encase", name = "Encase", category = Category.PLAYER, icon = "brick-wall", since = "2.5", description = "Look at a spawner, a chest or anything else and switch this on: it builds a shell around it, or a dark room for a mob farm, with the blocks you hold.")
public final class Encase extends Module {
    /** Where to stand is looked for this far from the shell; so often in a row nothing may come of it. */
    private static final int AROUND = 4, PATIENCE = 60, SPOTS = 4000;
    /** How much higher the eyes are for a few ticks in the middle of a jump. */
    private static final double JUMP = 1.1;

    private final ModeSetting<Shell.Shape> shape = add(new ModeSetting<>("Shape", "Sides: the six blocks that touch it. Box: corners as well. Room: with space inside, for a mob farm.", Shell.Shape.BOX));
    private final NumberSetting wide = add(Setting.when(this::room, new NumberSetting("Space to each side", "Mobs come up to 4 blocks from a spawner.", 4, 1, 6, 1, "")));
    private final NumberSetting above = add(Setting.when(this::room, new NumberSetting("Space above", "Extra blocks of room above you.", 1, 0, 6, 1, "")));
    private final NumberSetting below = add(Setting.when(this::room, new NumberSetting("Space below", "Extra blocks of room below you.", 1, 0, 6, 1, "")));
    private final BoolSetting door = add(Setting.when(this::room, new BoolSetting("Leave a way in", "Two blocks high, on the side you stand on.", true)));
    private final NumberSetting pace = add(new NumberSetting("Pause", "Between two blocks.", 4, 1, 20, 1, " ticks"));
    private final BoolSetting walk = add(new BoolSetting("Walk around it", "Goes to where the rest can be reached. Otherwise you do that.", true));
    private final BoolSetting others = add(new BoolSetting("Other blocks too", "Goes on with any other full block you carry when the ones in your hand are used up.", false));

    private final Set<BlockPos> tried = new HashSet<>();
    private List<BlockPos> plan = List.of(), left = List.of();
    private BlockPos middle;
    private Item with;
    private Place next;
    private int clock, wait, still, all, before;
    /** {@code more}: not every place to stand has been looked at yet. {@code hop}: the next one can only be put while jumping. */
    private boolean sneaks, told, more, hop, jumps;
    /** Placed only to stand on, and taken away in the end. */
    private BlockPos step;
    private String said = "";

    public Encase() {
        on(Events.WorldChange.class, e -> setEnabled(false));
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    private boolean room() {
        return shape.get() == Shell.Shape.ROOM;
    }

    @Override
    protected void onEnable() {
        plan = left = List.of();
        middle = null;
        next = null;
        with = null;
        said = "";
        tried.clear();
        clock = wait = still = 0;
        told = more = hop = false;
        step = null;
    }

    /** What it goes around is whatever is in the crosshair on the first tick. */
    private boolean begin() {
        HitResult hit = mc.player.pick(6, 1, false);
        if (!(hit instanceof BlockHitResult at) || hit.getType() != HitResult.Type.BLOCK) {
            stop("Look at a block", "It builds around the one in your crosshair", false);
            return false;
        }
        middle = at.getBlockPos();
        Vec3 to = mc.player.position().subtract(Vec3.atCenterOf(middle));
        Direction side = Direction.getApproximateNearest(to.x, 0, to.z);
        plan = Shell.around(middle, shape.get(), wide.i(), above.i(), below.i(), door.get() ? side : null);
        if (holds(mc.player.getMainHandItem())) with = mc.player.getMainHandItem().getItem();
        else for (int i = 0; i < 9 && with == null; i++) if (holds(mc.player.getInventory().getItem(i))) with = mc.player.getInventory().getItem(i).getItem();
        if (with == null) {
            stop("No blocks", "Hold the ones it should build with, or have some in your hotbar", false);
            return false;
        }
        all = (int) plan.stream().filter(Place::free).count();
        return true;
    }

    /** A full block that stays where it's put. */
    private static boolean holds(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        Block b = item.getBlock();
        return !(b instanceof FallingBlock) && !b.defaultBlockState().hasBlockEntity() && b.defaultBlockState().isCollisionShapeFullBlock(mc.level, BlockPos.ZERO);
    }

    private void tick() {
        clock++;
        if (!mc.player.isAlive() || mc.player.isSpectator()) {
            setEnabled(false);
            return;
        }
        if (middle == null && !begin()) return;
        if (clock % 5 == 1) left = plan.stream().filter(p -> mc.level.isLoaded(p) && Place.free(p)).toList();
        if (left.isEmpty() && step != null && !Place.free(step)) {
            tidy();
            return;
        }
        if (left.isEmpty()) {
            stop("Built", all == 0 ? "Everything was there already" : all + " blocks around " + mc.level.getBlockState(middle).getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT), true);
            return;
        }
        if (wait > 0) wait--;
        if (!UseKey.handsFreeBehind()) return;
        if (Travel.get().travelling()) {
            // It looks where it walks; the hands wait.
            if (Travel.get().owner() == this && ++still > 200) Travel.get().stop(this);
            return;
        }
        if (!ready()) return;
        if (next == null || !Place.free(next.at())) choose();
        if (next == null) {
            jump(false);
            go();
            return;
        }
        if (hop && !mc.player.onGround()) {
            // From up there it can be a better spot on that side.
            Place now = Place.from(mc.player.getEyePosition(), next.at());
            if (now != null) next = now;
        }
        still = 0;
        // A chest or a door would open otherwise.
        boolean menu = mc.level.getBlockState(next.against()).getMenuProvider(mc.level, next.against()) != null;
        sneak(menu);
        Aim.at(next.point(), hop ? 60 : 30);
        jump(hop && wait == 0 && mc.player.onGround());
        if (wait > 0 || !next.aimed() || menu && !mc.player.isShiftKeyDown()) {
            if (++before > PATIENCE) {
                next = null;
                before = 0;
            }
            return;
        }
        before = 0;
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, Aim.block());
        mc.player.swing(InteractionHand.MAIN_HAND);
        wait = pace.i();
        next = null;
        jump(false);
        tried.clear();
    }

    private void jump(boolean on) {
        if (jumps == on) return;
        jumps = on;
        Keys.set(mc.options.keyJump, on || Keys.held(mc.options.keyJump));
    }

    /** Breaks the step it built for itself, also from on top of it: that's a drop of one block. */
    private void tidy() {
        jump(false);
        // Or it would be missing again as soon as it's gone.
        if (plan.contains(step)) {
            plan = plan.stream().filter(p -> !p.equals(step)).toList();
            before = 0;
        }
        if (Travel.get().travelling()) return;
        if (!bare(mc.player.getEyePosition(), step)) {
            // Often it stands on the other side of a wall.
            Keys.set(mc.options.keyAttack, false);
            BlockPos me = mc.player.blockPosition(), from = null;
            for (BlockPos p : walkable(me, step.offset(-12, -4, -12), step.offset(12, 4, 12))) {
                if (p.equals(me) || !bare(Vec3.atBottomCenterOf(p).add(0, mc.player.getEyeHeight(), 0), step)) continue;
                from = p;
                break;
            }
            if (from == null || (before += 60) > 600 || !Travel.get().go(this, from, 0, Travel.Way.WALK)) step = null;
            return;
        }
        Keys.set(mc.options.keyAttack, Aim.on(step, 24));
        // By hand it takes ten seconds.
        if (++before > 600) step = null;
    }

    /** Whether a block is near enough and nothing is in front of it. */
    private static boolean bare(Vec3 eye, BlockPos p) {
        Vec3 at = Vec3.atCenterOf(p);
        if (eye.distanceToSqr(at) > Aim.REACH * Aim.REACH) return false;
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, at, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p);
    }

    /** The furthest first, so that nothing it has built is in the way of the rest. */
    private void choose() {
        sneak(false);
        Vec3 eye = mc.player.getEyePosition();
        next = null;
        for (BlockPos p : left.stream().filter(p -> p.distToCenterSqr(eye) < 30).sorted(Comparator.comparingDouble(p -> -p.distToCenterSqr(eye))).toList()) {
            Place way = Place.from(eye, p);
            if (way == null || !way.clear()) continue;
            next = way;
            hop = false;
            return;
        }
        // The top of a wall as high as you are is only seen in a jump.
        if (!mc.player.onGround() || !open(BlockPos.containing(eye).above())) return;
        Vec3 up = eye.add(0, JUMP, 0);
        for (BlockPos p : left.stream().filter(p -> p.distToCenterSqr(up) < 30).sorted(Comparator.comparingDouble(p -> -p.distToCenterSqr(up))).toList()) {
            Place way = Place.from(up, p);
            if (way == null || !way.clear()) continue;
            next = way;
            hop = true;
            return;
        }
    }

    /** Has the right block in the hand. */
    private boolean ready() {
        Inventory inventory = mc.player.getInventory();
        if (mc.player.getMainHandItem().is(with)) return true;
        int best = -1;
        for (int i = 0; i < 36 && best < 0; i++) if (inventory.getItem(i).is(with)) best = i;
        if (best < 0 && others.get()) for (int i = 0; i < 36 && best < 0; i++) if (holds(inventory.getItem(i))) best = i;
        if (best < 0) {
            stop("Out of blocks", left.size() + " are still missing", false);
            return false;
        }
        with = inventory.getItem(best).getItem();
        if (best < 9) inventory.setSelectedSlot(best);
        else if (Clicks.free() && Clicks.still()) Clicks.swap(Clicks.menu(best), inventory.getSelectedSlot());
        return best < 9;
    }

    // ------------------------------------------------------------ walking around

    /** To the nearest place where one of the missing ones can be put from. */
    private void go() {
        if (clock % 10 != 0 && !more) return;
        if (walk.get()) {
            BlockPos at = stand();
            if (at != null) {
                tried.add(at);
                still = 0;
                Travel.get().go(this, at, 0, Travel.Way.WALK);
                return;
            }
            if (more) return;
        }
        if (told) return;
        told = true;
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, left.size() + " blocks are out of reach", "Go nearer to the outlined ones, and it goes on");
    }

    private BlockPos stand() {
        more = false;
        BlockPos least = middle, most = middle, me = mc.player.blockPosition();
        for (BlockPos p : left) {
            least = BlockPos.min(least, p);
            most = BlockPos.max(most, p);
        }
        BlockPos from = BlockPos.min(least.offset(-AROUND, -3, -AROUND), me), to = BlockPos.max(most.offset(AROUND, 2, AROUND), me);
        // Only where it can walk to: the roof it has just built would be nearer as the crow flies.
        List<BlockPos> spots = new ArrayList<>(walkable(me, from, to));
        spots.removeIf(p -> tried.contains(p) || left.contains(p) || p.equals(me));
        int looks = 0;
        for (BlockPos p : spots) {
            Vec3 eye = Vec3.atBottomCenterOf(p).add(0, mc.player.getEyeHeight(), 0);
            for (BlockPos missing : left) {
                if (missing.distToCenterSqr(eye) > 25 || new AABB(missing).intersects(new AABB(p).setMaxY(p.getY() + 1.8))) continue;
                if (Place.from(eye, missing) != null || open(p.above(2)) && Place.from(eye.add(0, JUMP, 0), missing) != null) return p;
                // Enough for one tick; the others are looked at next time.
                if (++looks > 1500) {
                    more = true;
                    return null;
                }
            }
            tried.add(p);
        }
        return step == null ? step(spots) : null;
    }

    /** Where one can walk to from there without leaving a box. */
    private static List<BlockPos> walkable(BlockPos me, BlockPos from, BlockPos to) {
        return Afoot.from(me, p -> BlockPos.max(p, from).equals(p) && BlockPos.min(p, to).equals(p), Encase::open, p -> mc.level.getBlockState(p).isFaceSturdy(mc.level, p, Direction.UP), SPOTS);
    }

    /** Nothing more can be reached from the ground: where a block to stand on would help. It's placed like all the others. */
    private BlockPos step(List<BlockPos> spots) {
        BlockPos me = mc.player.blockPosition();
        for (BlockPos p : spots.stream().sorted(Comparator.comparingDouble(p -> p.distSqr(me))).toList()) {
            if (plan.contains(p) || !open(p.above()) || !open(p.above(2)) || !open(p.above(3))) continue;
            Vec3 eye = Vec3.atBottomCenterOf(p.above()).add(0, mc.player.getEyeHeight() + JUMP, 0);
            if (left.stream().noneMatch(m -> m.distToCenterSqr(eye) < 25 && Place.from(eye, m) != null)) continue;
            step = p;
            tried.clear();
            List<BlockPos> with = new ArrayList<>(plan);
            with.add(p);
            plan = List.copyOf(with);
            return null;
        }
        return null;
    }

    private static boolean open(BlockPos p) {
        return mc.level.isLoaded(p) && mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty() && mc.level.getFluidState(p).isEmpty();
    }

    private void sneak(boolean on) {
        if (sneaks == on) return;
        sneaks = on;
        Keys.set(mc.options.keyShift, on || Keys.held(mc.options.keyShift));
    }

    private void stop(String title, String why, boolean good) {
        said = title;
        UnityClient.get().notifications.post(good ? NotificationManager.Type.SUCCESS : NotificationManager.Type.WARNING, title, why);
        setEnabled(false);
    }

    private void draw(WorldCanvas c) {
        if (middle == null) return;
        c.throughWalls(true);
        int n = 0;
        for (BlockPos p : left) {
            if (++n > 600) break;
            c.edges(new AABB(p).deflate(0.04), 1, Theme.fade(Theme.accent(), 0.35f));
        }
        if (next != null) c.fill(new AABB(next.at()).deflate(0.02), Theme.fade(Theme.accent(), 0.3f), Theme.fade(Theme.accent(), 0.15f));
    }

    @Override
    protected void onDisable() {
        sneak(false);
        jump(false);
        if (step != null) Keys.set(mc.options.keyAttack, Keys.held(mc.options.keyAttack));
        if (Travel.get().owner() == this && Travel.get().travelling()) Travel.get().stop(this);
        middle = null;
        next = null;
        left = List.of();
    }

    /** What it said last. */
    public String said() {
        return said;
    }

    /** Where blocks are still missing. */
    public List<BlockPos> left() {
        return left;
    }

    @Override
    public String status() {
        return left.isEmpty() ? null : left.size() + " left";
    }
}

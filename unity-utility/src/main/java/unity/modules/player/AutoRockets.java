package unity.modules.player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.craft.Bench;
import unity.craft.RocketPlan;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.travel.Aim;
import unity.travel.Travel;
import unity.utils.Clicks;
import unity.utils.Keys;
import unity.utils.UseKey;

/**
 * Makes firework rockets from what's around: cuts sugar cane above its root, takes gunpowder out of chests, makes the
 * paper at a crafting table and the rockets in your inventory. It walks, looks and clicks as you would, one thing at a time.
 */
@ModuleInfo(id = "auto-rockets", name = "Auto Rockets", category = Category.PLAYER, icon = "rocket", since = "2.5", description = "Makes rockets for your elytra by itself: cuts sugar cane nearby, takes gunpowder out of chests, and crafts the paper and the rockets.")
public final class AutoRockets extends Module {
    private enum Step { THINK, CUT, COLLECT, CHEST, TABLE, PAPER, ROCKETS, TIDY }

    /** Ticks without getting anywhere before something is given up on. */
    private static final int LONG = 400, SHORT = 60;

    private final NumberSetting want = add(new NumberSetting("Rockets", "How many you'd like to have.", 64, 3, 640, 1, ""));
    private final NumberSetting power = add(new NumberSetting("Gunpowder in each", "More of it makes them burn longer.", 1, 1, 3, 1, ""));
    private final BoolSetting cane = add(new BoolSetting("Cut sugar cane", "Leaves the root, so it grows back.", true));
    private final BoolSetting chests = add(new BoolSetting("Take from chests", "Looks into chests, barrels and shulker boxes nearby for gunpowder, paper and sugar cane.", true));
    private final NumberSetting reach = add(Setting.when(() -> cane.get() || chests.get(), new NumberSetting("Look around", "How far it goes for them.", 32, 4, 64, 4, " m")));
    private final BoolSetting stay = add(new BoolSetting("Keep refilling", "Stays on, and makes new ones when you're down to a quarter.", false));

    private final Set<BlockPos> seen = new HashSet<>(), hopeless = new HashSet<>();
    private Step step = Step.THINK;
    private BlockPos target;
    private int clock, since, table;
    private Bench bench;
    /** The crafting table it put down itself. */
    private BlockPos own;
    private boolean noCane, resting;
    private String said = "";

    public AutoRockets() {
        on(Events.WorldChange.class, e -> reset());
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> {
            if (target == null || step == Step.THINK) return;
            e.canvas().throughWalls(true);
            e.canvas().edges(new AABB(target).inflate(0.01), 2, Theme.accent());
        });
    }

    // ------------------------------------------------------------ what's next

    private void tick() {
        clock++;
        since++;
        if (!mc.player.isAlive() || mc.player.isSpectator()) return;
        if (Travel.get().travelling() && Travel.get().owner() != this) {
            // You're on the way somewhere: later.
            step = Step.THINK;
            return;
        }
        switch (step) {
            case THINK -> think();
            case CUT -> cut();
            case COLLECT -> collect();
            case CHEST -> chest();
            case TABLE -> table();
            case PAPER -> craft(Step.THINK);
            case ROCKETS -> craft(Step.THINK);
            case TIDY -> tidy();
        }
    }

    private void go(Step next, BlockPos at) {
        Keys.set(mc.options.keyAttack, false);
        step = next;
        target = at;
        since = 0;
        bench = null;
    }

    private static int count(Predicate<ItemStack> what) {
        Inventory inventory = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < 41; i++) if ((i < 36 || i == 40) && what.test(inventory.getItem(i))) n += inventory.getItem(i).getCount();
        return n;
    }

    private static int count(Item item) {
        return count(s -> s.is(item));
    }

    private void think() {
        if (clock % 10 != 0 || !UseKey.handsFreeBehind() || !mc.player.onGround() && !mc.player.isInWater()) return;
        int rockets = count(Items.FIREWORK_ROCKET);
        if (resting && rockets > want.get() / 4) return;
        if (resting) {
            resting = false;
            seen.clear();
            noCane = false;
        }
        BlockPos box = chests.get() ? nextChest() : null;
        BlockPos stalk = cane.get() && !noCane ? nextCane() : null;
        // A chest can hold cane and paper too, so all of them are looked into before any is cut.
        RocketPlan plan = RocketPlan.next(rockets, want.i(), count(Items.PAPER), count(Items.SUGAR_CANE), count(Items.GUNPOWDER), power.i(), box != null, box != null || stalk != null);
        switch (plan.step()) {
            case ENOUGH -> {
                if (own != null) {
                    go(Step.TIDY, own);
                    return;
                }
                done(rockets + " rockets ready");
            }
            case FETCH_POWDER -> go(Step.CHEST, box);
            case FETCH_CANE -> go(box != null ? Step.CHEST : Step.CUT, box != null ? box : stalk);
            case MAKE_PAPER -> go(Step.TABLE, null);
            case MAKE_ROCKETS -> go(Step.ROCKETS, null);
            case NO_POWDER -> give("Gunpowder is missing", plan.amount() + " more. Creepers, witches and ghasts drop it. Carry some, or put it in a chest near you");
            case NO_PAPER -> give("Paper is missing", "No sugar cane within " + reach.i() + " m, and none in the chests around");
        }
    }

    private void done(String what) {
        if (!said.equals(what)) {
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Auto Rockets", what);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.4f, 0.5f));
        }
        said = what;
        if (stay.get()) resting = true;
        else setEnabled(false);
    }

    private void give(String title, String why) {
        if (!title.equals(said)) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, title, why);
        said = title;
        if (own != null) go(Step.TIDY, own);
        else setEnabled(false);
    }

    // ------------------------------------------------------------ getting there

    /** Walks to a place until it's in reach. Whether you're there; gives up on it by itself. */
    private boolean near(BlockPos at, Vec3 point) {
        Travel t = Travel.get();
        if (Aim.inReach(point)) {
            if (t.travelling() && t.owner() == this) t.stop(this);
            return !t.travelling();
        }
        if (t.owner() == this && at.equals(t.target()) && since > 5) {
            if (t.state() == Travel.State.IDLE && t.reason().contains("took over")) {
                give("Auto Rockets stopped", "You took over");
                return false;
            }
            if (t.state() == Travel.State.STUCK || t.state() == Travel.State.ARRIVED || t.state() == Travel.State.IDLE || since > LONG * 3) {
                hopeless.add(at);
                go(Step.THINK, null);
            }
            return false;
        }
        t.go(this, at, 2, Travel.Way.WALK);
        return false;
    }

    // ------------------------------------------------------------ sugar cane

    /** Cane that can be cut: it stands on more cane. */
    private static boolean ripe(BlockPos p) {
        return mc.level.getBlockState(p).is(Blocks.SUGAR_CANE) && mc.level.getBlockState(p.below()).is(Blocks.SUGAR_CANE);
    }

    private BlockPos nextCane() {
        BlockPos me = mc.player.blockPosition(), best = null;
        int r = reach.i();
        double least = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-r, -8, -r), me.offset(r, 8, r))) {
            double far = p.distSqr(me);
            if (far >= least || far > r * r || !ripe(p) || mc.level.getBlockState(p.below(2)).is(Blocks.SUGAR_CANE) || hopeless.contains(p)) continue;
            least = far;
            best = p.immutable();
        }
        if (best == null) noCane = true;
        return best;
    }

    private void cut() {
        if (!UseKey.handsFreeBehind()) {
            Keys.set(mc.options.keyAttack, false);
            return;
        }
        if (!ripe(target)) {
            // The next one that's in reach, or what fell down.
            BlockPos next = nextCane();
            noCane = false;
            if (next != null && Aim.inReach(Vec3.atCenterOf(next)) && missingCane() > 0) go(Step.CUT, next);
            else go(Step.COLLECT, null);
            return;
        }
        if (!near(target, Vec3.atCenterOf(target))) return;
        Aim.at(Vec3.atCenterOf(target), 24);
        // Any stalk in front will do, as long as it isn't the root.
        boolean on = Aim.block() != null && ripe(Aim.block().getBlockPos());
        Keys.set(mc.options.keyAttack, on);
        if (since > LONG) {
            hopeless.add(target);
            go(Step.THINK, null);
        }
    }

    private int missingCane() {
        return want.i() - count(Items.FIREWORK_ROCKET) - 3 * (count(Items.PAPER) + count(Items.SUGAR_CANE)) - 3 * lying().stream().mapToInt(i -> i.getItem().getCount()).sum();
    }

    private static List<ItemEntity> lying() {
        return mc.level.getEntitiesOfClass(ItemEntity.class, mc.player.getBoundingBox().inflate(10, 4, 10), i -> i.getItem().is(Items.SUGAR_CANE) || i.getItem().is(Items.CRAFTING_TABLE));
    }

    /** Walks over what lies around. */
    private void collect() {
        if (since < 12) return;
        ItemEntity next = lying().stream().filter(i -> !hopeless.contains(i.blockPosition())).min(Comparator.comparingDouble(mc.player::distanceToSqr)).orElse(null);
        Travel t = Travel.get();
        if (next == null || mc.player.getInventory().getFreeSlot() < 0) {
            if (t.travelling() && t.owner() == this) t.stop(this);
            go(Step.THINK, null);
            return;
        }
        BlockPos at = next.blockPosition();
        if (!at.equals(target)) {
            target = at;
            since = 12;
            t.go(this, at, 0, Travel.Way.WALK);
        } else if (since > SHORT * 2 || since > 20 && !t.travelling()) {
            hopeless.add(at);
            target = null;
        }
    }

    // ------------------------------------------------------------ chests

    private BlockPos nextChest() {
        BlockPos me = mc.player.blockPosition(), best = null;
        int r = reach.i();
        for (int cx = me.getX() - r >> 4; cx <= me.getX() + r >> 4; cx++) for (int cz = me.getZ() - r >> 4; cz <= me.getZ() + r >> 4; cz++) {
            if (!mc.level.getChunkSource().hasChunk(cx, cz)) continue;
            for (BlockEntity b : mc.level.getChunk(cx, cz).getBlockEntities().values()) {
                if (!(b instanceof ChestBlockEntity || b instanceof BarrelBlockEntity || b instanceof ShulkerBoxBlockEntity)) continue;
                BlockPos p = b.getBlockPos();
                if (p.distSqr(me) > r * r || Math.abs(p.getY() - me.getY()) > 8 || seen.contains(p) || hopeless.contains(p) || best != null && best.distSqr(me) <= p.distSqr(me)) continue;
                best = p.immutable();
            }
        }
        return best;
    }

    /** Both halves of a double chest are one. */
    private void look(BlockPos p) {
        seen.add(p);
        var state = mc.level.getBlockState(p);
        if (state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock && state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE)
            seen.add(p.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(state)));
    }

    private void chest() {
        if (mc.screen instanceof AbstractContainerScreen<?> && mc.player.containerMenu != mc.player.inventoryMenu) {
            look(target);
            take();
            return;
        }
        if (seen.contains(target)) {
            go(Step.THINK, null);
            return;
        }
        if (!UseKey.handsFreeBehind() || !near(target, Vec3.atCenterOf(target))) return;
        if (open(target)) return;
        if (since > LONG) {
            hopeless.add(target);
            go(Step.THINK, null);
        }
    }

    /** Looks at a block and uses it now and then, until it opens. */
    private boolean open(BlockPos p) {
        if (!Aim.on(p, 24) || clock % 12 != 0) return false;
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, Aim.block());
        mc.player.swing(InteractionHand.MAIN_HAND);
        table++;
        if (table <= 4) return true;
        // It's locked, or something is on it.
        table = 0;
        hopeless.add(p);
        go(Step.THINK, null);
        return true;
    }

    private void take() {
        if (clock % 4 != 0) return;
        int crafts = Math.ceilDiv(Math.max(0, want.i() - count(Items.FIREWORK_ROCKET)), 3);
        int powder = crafts * power.i() - count(Items.GUNPOWDER), paper = crafts - count(Items.PAPER) - count(Items.SUGAR_CANE);
        table = 0;
        var menu = mc.player.containerMenu;
        for (Slot s : menu.slots) {
            ItemStack there = s.getItem();
            if (s.container == mc.player.getInventory() || !(there.is(Items.GUNPOWDER) && powder > 0 || (there.is(Items.PAPER) || there.is(Items.SUGAR_CANE)) && paper > 0) || mc.player.getInventory().getFreeSlot() < 0) continue;
            mc.gameMode.handleInventoryMouseClick(menu.containerId, s.index, 0, ClickType.QUICK_MOVE, mc.player);
            return;
        }
        mc.player.closeContainer();
        go(Step.THINK, null);
    }

    // ------------------------------------------------------------ crafting

    private static BlockPos nearest(Block block, int r) {
        BlockPos me = mc.player.blockPosition(), best = null;
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-r, -5, -r), me.offset(r, 5, r))) if (mc.level.getBlockState(p).is(block) && (best == null || p.distSqr(me) < best.distSqr(me))) best = p.immutable();
        return best;
    }

    /** To a crafting table: one that stands around, one you carry, or one made of four planks. */
    private void table() {
        if (mc.player.containerMenu instanceof CraftingMenu) {
            table = 0;
            go(Step.PAPER, target);
            return;
        }
        if (bench != null) {
            craft(Step.TABLE);
            return;
        }
        if (!UseKey.handsFreeBehind()) return;
        if (target == null || !mc.level.getBlockState(target).is(Blocks.CRAFTING_TABLE)) {
            BlockPos there = nearest(Blocks.CRAFTING_TABLE, Math.min(24, reach.i()));
            if (own != null && mc.level.getBlockState(own).is(Blocks.CRAFTING_TABLE)) there = own;
            if (there != null && !hopeless.contains(there)) {
                target = there;
                since = 0;
            } else if (count(Items.CRAFTING_TABLE) > 0) place();
            else if (count(s -> s.is(ItemTags.PLANKS)) >= 4) planks();
            else give("No crafting table", "Paper needs one. Carry one or four planks, or stand near one");
            return;
        }
        if (near(target, Vec3.atCenterOf(target)) && !open(target) && since > LONG) give("The crafting table doesn't open", "Something may be protecting it");
    }

    private void planks() {
        ItemStack[] kind = {ItemStack.EMPTY};
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(ItemTags.PLANKS) && mc.player.getInventory().getItem(i).getCount() >= 4) kind[0] = mc.player.getInventory().getItem(i).copy();
        if (kind[0].isEmpty()) give("No crafting table", "Paper needs one. Four planks have to be of one kind");
        else begin(List.of(new Bench.Part(s -> ItemStack.isSameItem(s, kind[0]), 0, 1, 2, 3)), 1);
    }

    /** Puts one down on the ground beside you, and remembers to take it along again. */
    private void place() {
        Inventory inventory = mc.player.getInventory();
        if (!mc.player.getMainHandItem().is(Items.CRAFTING_TABLE)) {
            if (clock % 6 != 0 || !Clicks.free()) return;
            for (int i = 0; i < 36; i++) {
                if (!inventory.getItem(i).is(Items.CRAFTING_TABLE)) continue;
                if (i < 9) inventory.setSelectedSlot(i);
                else Clicks.swap(Clicks.menu(i), inventory.getSelectedSlot());
                return;
            }
            return;
        }
        BlockPos spot = spot();
        if (spot == null) {
            give("No room for the crafting table", "Stand where there's flat ground around you");
            return;
        }
        Vec3 top = Vec3.atBottomCenterOf(spot);
        Aim.at(top, 24);
        if (Aim.block() == null || !Aim.block().getBlockPos().equals(spot.below()) || Aim.block().getDirection() != net.minecraft.core.Direction.UP || clock % 8 != 0) return;
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, Aim.block());
        mc.player.swing(InteractionHand.MAIN_HAND);
        target = own = spot;
        since = 0;
    }

    private static BlockPos spot() {
        BlockPos me = mc.player.blockPosition(), best = null;
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-3, -1, -3), me.offset(3, 1, 3))) {
            if (!mc.level.getBlockState(p).isAir() || !mc.level.getBlockState(p.below()).isFaceSturdy(mc.level, p.below(), net.minecraft.core.Direction.UP) || mc.level.getBlockState(p.below()).hasBlockEntity()) continue;
            if (!mc.level.getEntities(null, new AABB(p)).isEmpty() || !Aim.inReach(Vec3.atBottomCenterOf(p)) || p.distSqr(me) < 3) continue;
            if (best == null || p.distSqr(me) < best.distSqr(me)) best = p.immutable();
        }
        return best;
    }

    private void begin(List<Bench.Part> parts, int crafts) {
        if (!(mc.screen instanceof AbstractContainerScreen<?>)) mc.setScreen(new InventoryScreen(mc.player));
        bench = new Bench((AbstractCraftingMenu) mc.player.containerMenu, parts, crafts);
    }

    /** Works the grid until it's done, then goes on. */
    private void craft(Step after) {
        if (bench == null) {
            RocketPlan plan = RocketPlan.next(count(Items.FIREWORK_ROCKET), want.i(), count(Items.PAPER), count(Items.SUGAR_CANE), count(Items.GUNPOWDER), power.i(), false, false);
            if (step == Step.PAPER && plan.step() == RocketPlan.Step.MAKE_PAPER) begin(List.of(new Bench.Part(s -> s.is(Items.SUGAR_CANE), 0, 1, 2)), plan.amount());
            else if (plan.step() == RocketPlan.Step.MAKE_ROCKETS && (step == Step.PAPER || UseKey.handsFreeBehind())) {
                // With the table open already, the rockets are made there as well.
                int[] powder = new int[power.i()];
                for (int i = 0; i < powder.length; i++) powder[i] = i + 1;
                begin(List.of(new Bench.Part(s -> s.is(Items.PAPER), 0), new Bench.Part(s -> s.is(Items.GUNPOWDER), powder)), plan.amount());
            } else close(Step.THINK);
            return;
        }
        Bench.State state = bench.tick();
        if (state == Bench.State.WORKING) return;
        String why = bench.why();
        bench = null;
        if (state == Bench.State.FAILED) {
            if (mc.screen instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
            give("Crafting stopped", Character.toUpperCase(why.charAt(0)) + why.substring(1));
        } else if (step != Step.PAPER) close(after);
    }

    private void close(Step next) {
        if (mc.screen instanceof AbstractContainerScreen<?>) mc.screen.onClose();
        go(next, next == Step.TABLE ? target : null);
    }

    /** Takes the crafting table back that was put down. */
    private void tidy() {
        if (!UseKey.handsFreeBehind()) return;
        if (own == null || !mc.level.getBlockState(own).is(Blocks.CRAFTING_TABLE) || since > LONG || hopeless.contains(own)) {
            own = null;
            go(Step.COLLECT, null);
            return;
        }
        if (near(own, Vec3.atCenterOf(own))) Keys.set(mc.options.keyAttack, Aim.on(own, 24));
    }

    // ------------------------------------------------------------

    private void reset() {
        if (step == Step.CUT || step == Step.TIDY) Keys.set(mc.options.keyAttack, false);
        if (Travel.get().owner() == this && Travel.get().travelling()) Travel.get().stop(this);
        step = Step.THINK;
        target = null;
        bench = null;
        seen.clear();
        hopeless.clear();
        own = null;
        noCane = resting = false;
        since = table = 0;
        said = "";
    }

    /** What it said last. */
    public String said() {
        return said;
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        String last = said;
        reset();
        said = last;
    }

    @Override
    public String status() {
        if (mc.player == null) return null;
        return switch (step) {
            case THINK -> resting ? count(Items.FIREWORK_ROCKET) + " left" : null;
            case CUT, COLLECT -> "cutting sugar cane";
            case CHEST -> "looking into chests";
            case TABLE, PAPER -> "making paper";
            case ROCKETS -> "making rockets";
            case TIDY -> "tidying up";
        };
    }
}

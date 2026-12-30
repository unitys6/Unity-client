package unity.modules.player;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.*;
import unity.events.Events;
import unity.modules.*;
import unity.modules.Module;
import unity.setting.*;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import unity.utils.Keys;
import unity.utils.Leave;
import unity.utils.Strangers;

/**
 * Saves your spawners when somebody comes near. It turns your view and works Minecraft's own keys, so it's no faster
 * than you'd be. If a mined spawner doesn't end up in your inventory it stops, before any more are lost.
 */
@ModuleInfo(id = "spawner-protect", name = "Spawner Protect", category = Category.PLAYER, icon = "shield", since = "1.6", description = "When somebody comes near: warns you, leaves the server, or first mines the spawners in reach into your ender chest.")
public final class SpawnerProtect extends Module {
    public enum Then { WARN, LEAVE, MINE_AND_LEAVE }

    private enum Step { WATCH, MINE, PICK_UP, OPEN, STORE, DONE }

    private static final double REACH = 4.4;
    private final ModeSetting<Then> then = add(new ModeSetting<>("Then", "Mining needs a server where spawners drop, a pickaxe in your hotbar, and the spawners and an ender chest within reach.", Then.WARN));
    private final NumberSetting range = add(new NumberSetting("Range", "How near somebody has to be.", 64, 8, 256, 8, " m"));
    private final BoolSetting friends = add(new BoolSetting("Ignore friends", "Those marked as a friend on the Players page.", true));
    private final TextSetting ignored = add(new TextSetting("Ignore names", "Separated by commas.", "", 400));
    private final NumberSetting turn = add(Setting.when(() -> then.get() == Then.MINE_AND_LEAVE, new NumberSetting("Turning speed", "Degrees a tick.", 20, 2, 60, 1, "\u00b0")));
    private final BoolSetting sneak = add(Setting.when(() -> then.get() == Then.MINE_AND_LEAVE, new BoolSetting("Sneak while mining", "Some servers give you a whole stack of spawners that way.", false)));
    private Step step = Step.WATCH;
    private BlockPos target;
    private String who = "", lost = "";
    private int waited, before;

    public SpawnerProtect() {
        on(Events.WorldChange.class, e -> reset());
        on(Events.Tick.class, e -> {
            if (step == Step.WATCH || step == Step.DONE) watch();
            else act();
        });
    }

    private void watch() {
        var near = Strangers.within(range.get(), friends.get(), ignored.get());
        // One alarm for each visit.
        if (near.isEmpty()) step = Step.WATCH;
        if (near.isEmpty() || step == Step.DONE) return;
        who = near.getFirst().getGameProfile().name();
        lost = "";
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, who + " is near your spawners", Math.round(near.getFirst().distanceTo(mc.player)) + " m away");
        step = Step.DONE;
        if (then.get() == Then.LEAVE) leave();
        if (then.get() == Then.MINE_AND_LEAVE) {
            if (mc.screen != null) mc.player.closeContainer();
            go(Step.MINE);
        }
    }

    private void go(Step next) {
        step = next;
        target = null;
        waited = 0;
        Keys.set(mc.options.keyAttack, false);
        if (sneak.get()) Keys.set(mc.options.keyShift, next == Step.MINE);
    }

    private void act() {
        waited++;
        switch (step) {
            case MINE -> {
                if (target == null) {
                    target = nearest(Blocks.SPAWNER);
                    waited = 0;
                    before = carried();
                    if (target == null) {
                        go(carried() > 0 ? Step.OPEN : Step.DONE);
                        if (step == Step.DONE) leave();
                        return;
                    }
                    pickaxe();
                }
                if (!mc.level.getBlockState(target).is(Blocks.SPAWNER)) {
                    go(Step.PICK_UP);
                    return;
                }
                Keys.set(mc.options.keyAttack, aim(target));
                if (waited > 400) stop("A spawner couldn't be mined");
            }
            case PICK_UP -> {
                if (carried() > before) go(Step.MINE);
                else if (waited > 60) stop("The spawner didn't reach your inventory");
            }
            case OPEN -> {
                if (mc.screen instanceof ContainerScreen) {
                    go(Step.STORE);
                    return;
                }
                if (target == null) target = nearest(Blocks.ENDER_CHEST);
                if (target == null) stop("No ender chest in reach");
                else if (aim(target) && waited % 10 == 0) {
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, (BlockHitResult) mc.hitResult);
                    mc.player.swing(InteractionHand.MAIN_HAND);
                } else if (waited > 100) stop("The ender chest didn't open");
            }
            case STORE -> {
                if (waited < 5 || waited % 4 != 0) return;
                var menu = mc.player.containerMenu;
                for (Slot slot : menu.slots) {
                    if (slot.container != mc.player.getInventory() || !slot.getItem().is(Items.SPAWNER)) continue;
                    if (waited > 200) break;
                    mc.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, mc.player);
                    return;
                }
                if (carried() > 0) lost = "Your ender chest is full. ";
                mc.player.closeContainer();
                go(Step.DONE);
                leave();
            }
            default -> {}
        }
    }

    /** Something isn't as expected: no more spawners are touched, and you still get away. */
    private void stop(String why) {
        lost = why + ". ";
        go(Step.DONE);
        UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "Spawner Protect stopped", why);
        leave();
    }

    private void leave() {
        Leave.server("Unity Client left: " + who + " came near. " + lost);
    }

    private static int carried() {
        int n = 0;
        for (ItemStack s : mc.player.getInventory().getNonEquipmentItems()) if (s.is(Items.SPAWNER)) n += s.getCount();
        return n;
    }

    private static void pickaxe() {
        var inventory = mc.player.getInventory();
        int best = inventory.getSelectedSlot();
        for (int i = 0; i < 9; i++) if (inventory.getItem(i).getDestroySpeed(Blocks.SPAWNER.defaultBlockState()) > inventory.getItem(best).getDestroySpeed(Blocks.SPAWNER.defaultBlockState())) best = i;
        inventory.setSelectedSlot(best);
    }

    private static BlockPos nearest(Block block) {
        Vec3 eye = mc.player.getEyePosition();
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(eye).offset(-5, -5, -5), BlockPos.containing(eye).offset(5, 5, 5))) {
            if (mc.level.getBlockState(p).is(block) && p.distToCenterSqr(eye) < REACH * REACH && (best == null || p.distToCenterSqr(eye) < best.distToCenterSqr(eye))) best = p.immutable();
        }
        return best;
    }

    /** Turns towards a block. Whether it's what you're looking at. */
    private boolean aim(BlockPos p) {
        Vec3 d = Vec3.atCenterOf(p).subtract(mc.player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        float by = Mth.wrapDegrees(yaw - mc.player.getYRot());
        unity.travel.View.by(Mth.clamp(by, -turn.f(), turn.f()), Mth.clamp(pitch - mc.player.getXRot(), -turn.f(), turn.f()));
        return mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(p) && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
    }

    private void reset() {
        if (step != Step.WATCH && step != Step.DONE) {
            Keys.set(mc.options.keyAttack, false);
            if (sneak.get()) Keys.set(mc.options.keyShift, false);
        }
        step = Step.WATCH;
        target = null;
    }

    @Override
    protected void onDisable() {
        reset();
    }

    @Override
    public String status() {
        return step == Step.WATCH ? null : step == Step.DONE ? who + " near" : "Saving spawners";
    }
}

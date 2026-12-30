package unity.modules.player;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.UseKey;

@ModuleInfo(id = "auto-fish", name = "Auto Fish", category = Category.PLAYER, icon = "waves", since = "1.7", description = "Fishes while you hold a rod and look at water: casts, reels in when the bobber goes under, and casts again. Stops before the rod breaks and when your inventory is full. Some servers don't allow fishing without you.")
public final class AutoFish extends Module {
    /** What every entity has comes before this in its data. After it, a bobber's only yes or no is whether a fish is on. */
    private static final int OWN_DATA = 8;
    /** A bobber that hasn't found water in this many ticks won't. */
    private static final int DRY = 60;
    /** Bites come within a minute, so by then something is wrong with this cast. */
    private static final int LONG = 1800;

    private final NumberSetting reaction = add(new NumberSetting("Reaction", "How long after the bite you reel in. A fish stays on for one to two seconds.", 5, 0, 15, 1, " ticks"));
    private final NumberSetting recast = add(new NumberSetting("Cast again after", "How long the line stays in.", 15, 5, 200, 5, " ticks"));
    private final NumberSetting uses = add(new NumberSetting("Keep uses", "Stops when the rod has only this many left.", 10, 1, 60, 1, ""));
    private final BoolSetting full = add(new BoolSetting("Stop when full", "Stops when no slot is free. The catch would lie on the ground.", true));
    private final UseKey key = new UseKey();
    private int wait, out, bite, dry, slot = -1, caught;
    private float yaw, pitch;
    private String halted;

    public AutoFish() {
        on(Events.WorldChange.class, e -> reset());
        on(Events.Tick.class, e -> tick());
    }

    private void tick() {
        // One short press, as a click.
        if (key.pressed()) key.release();
        if (!UseKey.handsFreeBehind()) return;
        ItemStack rod = rod();
        if (rod == null || mc.player.getInventory().getSelectedSlot() != slot) {
            // The line comes in by itself when the rod is put away.
            reset();
            slot = rod == null ? -1 : mc.player.getInventory().getSelectedSlot();
            if (rod == null) return;
        }
        if (wait > 0) wait--;
        FishingHook hook = mc.player.fishing;
        if (hook != null) line(hook);
        else cast(rod);
    }

    /** The rod the use key would work, or null. The offhand only gets the click when the hand is empty. */
    private static ItemStack rod() {
        ItemStack hand = mc.player.getMainHandItem(), other = mc.player.getOffhandItem();
        return hand.getItem() instanceof FishingRodItem ? hand : hand.isEmpty() && other.getItem() instanceof FishingRodItem ? other : null;
    }

    private void cast(ItemStack rod) {
        if (out > 0) {
            out = 0;
            wait = recast.i();
        }
        bite = 0;
        if (Math.abs(mc.player.getYRot() - yaw) + Math.abs(mc.player.getXRot() - pitch) > 5) dry = 0;
        String why = rod.isDamageableItem() && rod.getMaxDamage() - rod.getDamageValue() <= uses.i() ? "the rod is nearly broken"
                : full.get() && mc.player.getInventory().getFreeSlot() < 0 ? "your inventory is full"
                : dry >= 3 ? "the bobber doesn't reach water" : null;
        if (why != null && !why.equals(halted)) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Auto Fish stopped", Character.toUpperCase(why.charAt(0)) + why.substring(1));
        halted = why;
        if (why != null || wait > 0 || mc.options.keyUse.isDown()) return;
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        click();
    }

    private void line(FishingHook hook) {
        halted = null;
        out++;
        if (wet(hook) && out > DRY) dry = 0;
        if (biting(hook) ? bite++ >= reaction.i() : hook.getHookedIn() != null && out > 20 || out > DRY && !wet(hook) || out > LONG) {
            if (wait > 0 || !click()) return;
            if (bite > 0) caught++;
            else if (hook.getHookedIn() == null && !wet(hook)) dry++;
            bite = 0;
        }
    }

    /** Whether a fish is on, as the server tells every client: it's what makes the bobber go under. */
    private static boolean biting(FishingHook hook) {
        var data = hook.getEntityData().getNonDefaultValues();
        return data != null && data.stream().anyMatch(v -> v.id() > OWN_DATA && Boolean.TRUE.equals(v.value()));
    }

    private static boolean wet(FishingHook hook) {
        BlockPos at = hook.blockPosition();
        return hook.isInWater() || mc.level.getFluidState(at).is(FluidTags.WATER) || mc.level.getFluidState(at.below()).is(FluidTags.WATER);
    }

    /** Works the rod once. False when something else in the crosshair would get the click. */
    private boolean click() {
        if (!key.aim(e -> e instanceof Enemy || e instanceof FishingHook)) return false;
        key.press();
        // The server's answer takes a moment.
        wait = 20;
        return true;
    }

    private void reset() {
        key.release();
        wait = 5;
        out = bite = dry = 0;
        halted = null;
    }

    /** Bites reeled in so far. */
    public int caught() {
        return caught;
    }

    /** Why it has stopped casting, or null. */
    public String halted() {
        return halted;
    }

    @Override
    protected void onEnable() {
        slot = -1;
    }

    @Override
    protected void onDisable() {
        reset();
    }

    @Override
    public String status() {
        return halted != null ? halted : slot < 0 ? "hold a rod" : caught > 0 ? caught + " reeled in" : null;
    }
}

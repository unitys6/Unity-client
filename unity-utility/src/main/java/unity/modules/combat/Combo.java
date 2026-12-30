package unity.modules.combat;

import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.core.Keybind;
import unity.events.Events;
import unity.mixin.ClickPaceAccessor;
import unity.modules.Module;
import unity.setting.BoolSetting;
import unity.setting.KeySetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.travel.View;
import unity.utils.Blast;
import unity.utils.Keys;
import unity.utils.UseKey;

/**
 * Several clicks in a row while a button is held. Every click is an ordinary one at what's under the crosshair, within
 * the reach the game gives you, and what can't be done is said above the hotbar instead of nothing happening.
 */
abstract class Combo extends Module {
    /** Turning by hand further than this in a tick means that you want to aim at something else. */
    private static final float BY_HAND = 2.5f;
    protected final KeySetting key;
    protected final BoolSetting aims = add(new BoolSetting("Aims for you", "Turns your view to what's next when it isn't under the crosshair. Turning by hand always wins.", true));
    private final NumberSetting turn = add(Setting.when(aims::get, new NumberSetting("Turns", "The most it turns in a tick.", 24, 4, 60, 1, "\u00b0")));
    protected final BoolSetting careful = add(new BoolSetting("Not if it kills you", "Doesn't set anything off that would leave you with too little health while you hold no totem.", true));
    private final NumberSetting least = add(Setting.when(careful::get, new NumberSetting("Leaves you with", "So many hearts at least.", 2, 0, 10, 0.5, " hearts")));
    /** The slot to go back to, or -1 when it isn't at work. */
    private int home = -1;
    /** What's worked on, once it's known. */
    protected BlockPos spot;
    private boolean keyed;
    private float yaw, pitch;
    /** Ticks since the last click and since the slot last changed. */
    protected int since = 99, held = 99;
    private String why;
    private int stuck, turning, turned;

    Combo(String what) {
        key = add(new KeySetting("Key", "Hold it to start from whatever you have in your hand: it takes " + what + " out of your hotbar and goes back when you let go. Holding right click with them in your hand always works, too.", Keybind.NONE, () -> {}));
        on(Events.WorldChange.class, e -> stop());
        on(Events.Tick.class, e -> tick());
    }

    /** What it starts with in your hand. */
    abstract Item with();

    abstract boolean inHand();

    /** One tick of it. Says what's in the way, or null when it goes on. */
    abstract String step(Inventory all);

    /** Started anew. */
    void begin() {}

    /** You turned to something else yourself. */
    void away() {}

    private void tick() {
        since++;
        held++;
        turned++;
        keyed = Keys.held(key.get());
        boolean button = mc.options.keyUse.isDown() && (home >= 0 || inHand());
        if (!UseKey.handsFree() || !keyed && !button) {
            stop();
            return;
        }
        Inventory all = mc.player.getInventory();
        if (home < 0) {
            home = all.getSelectedSlot();
            spot = null;
            stuck = 0;
            begin();
        } else if (Math.abs(mc.player.getYRot() - yaw) > BY_HAND || Math.abs(mc.player.getXRot() - pitch) > BY_HAND) {
            spot = null;
            away();
        }
        // Minecraft clicks by itself while the button is down, in the middle of whatever is going on.
        ((ClickPaceAccessor) mc).unity$rightClickDelay(4);
        String now = step(all);
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        stuck = now == null ? 0 : stuck + 1;
        why = now;
        // A moment of it is usual while one thing follows another.
        if (stuck > 6 && stuck % 10 == 7) mc.gui.setOverlayMessage(Component.literal(name + ": " + now), false);
    }

    /** Takes a slot in the hand. Says whether a click may follow: servers mind both in one tick. */
    protected boolean hold(Inventory all, int slot) {
        if (all.getSelectedSlot() != slot) {
            all.setSelectedSlot(slot);
            held = 0;
        }
        return held > 0;
    }

    protected void use() {
        Keys.click(mc.options.keyUse);
        since = 0;
    }

    protected void hit() {
        Keys.click(mc.options.keyAttack);
    }

    protected static int slot(Inventory all, Item what) {
        if (all.getItem(all.getSelectedSlot()).is(what)) return all.getSelectedSlot();
        for (int i = 0; i < 9; i++) if (all.getItem(i).is(what)) return i;
        return -1;
    }

    /** Turns there. Says why not, or null. */
    protected String aim(Vec3 at, String what) {
        if (!aims.get()) return "look at " + what;
        turning = turned > 1 ? 0 : turning + 1;
        turned = 0;
        // It would be there long ago if it could be seen.
        if (turning > 30) return "something is in front of " + what;
        Vec3 to = at.subtract(mc.player.getEyePosition());
        View.toward(Math.toDegrees(Math.atan2(-to.x, to.z)), -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))), turn.f());
        return null;
    }

    /** How many degrees the crosshair is from it. */
    protected double off(Vec3 at) {
        return Math.toDegrees(Math.acos(Math.clamp(at.subtract(mc.player.getEyePosition()).normalize().dot(mc.player.getLookAngle()), -1, 1)));
    }

    /** The block under the crosshair, or null. */
    protected BlockHitResult block() {
        return mc.hitResult instanceof BlockHitResult b && b.getType() != HitResult.Type.MISS ? b : null;
    }

    /** Where a block put against this one would go, or null when something is in its way. */
    protected BlockPos room(BlockHitResult b) {
        BlockPos at = mc.level.getBlockState(b.getBlockPos()).canBeReplaced() ? b.getBlockPos() : b.getBlockPos().relative(b.getDirection());
        BlockState there = mc.level.getBlockState(at);
        return there.canBeReplaced() && mc.level.getEntities(null, new AABB(at)).stream().noneMatch(e -> e.blocksBuilding) ? at : null;
    }

    /** The middle of that side of a block that's seen best from here. */
    protected Vec3 face(BlockPos at) {
        Vec3 eye = mc.player.getEyePosition();
        if (eye.y > at.getY() + 1.3) return new Vec3(at.getX() + 0.5, at.getY() + 0.98, at.getZ() + 0.5);
        Direction best = Direction.getApproximateNearest(eye.subtract(at.getCenter()));
        return at.getCenter().add(best.getStepX() * 0.48, best.getStepY() * 0.48, best.getStepZ() * 0.48);
    }

    protected boolean deadly(Vec3 centre, float power) {
        return careful.get() && Blast.tooMuch(centre, power, least.get() * 2);
    }

    /** How long the server's answer to a click takes, in ticks, with some to spare. */
    protected int answer() {
        PlayerInfo me = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return 3 + (me == null ? 0 : Math.min(20, Math.max(0, me.getLatency()) / 50));
    }

    protected boolean keyed() {
        return keyed;
    }

    protected int home() {
        return home;
    }

    void stop() {
        if (home >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(home);
        home = -1;
        spot = null;
        why = null;
        since = held = turned = 99;
    }

    @Override
    protected void onDisable() {
        stop();
    }

    /** What's in the way right now, or null. */
    public String why() {
        return why;
    }

    @Override
    public String status() {
        return home < 0 ? null : why == null ? "at it" : why.toLowerCase(java.util.Locale.ROOT);
    }
}

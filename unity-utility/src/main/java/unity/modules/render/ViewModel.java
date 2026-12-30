package unity.modules.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import unity.core.Keybind;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.items.Showing;
import unity.setting.BoolSetting;
import unity.setting.KeySetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "view-model", name = "View Model", category = Category.RENDER, icon = "hand", description = "Where your hands are in your view, and how big. Keeps the shield low and your hand up when you hit. Others don't see any of it.", since = "1.2")
public final class ViewModel extends Module {
    /** One hand's place. */
    private final class Hand {
        final NumberSetting x, y, z, size, turn, tilt, roll;

        Hand(String prefix, boolean off) {
            x = add(on(off, new NumberSetting(prefix + "aside", "Away from the middle, or towards it.", 0, -100, 100, 1, "%")));
            y = add(on(off, new NumberSetting(prefix + "up", "Up, or down.", 0, -100, 100, 1, "%")));
            z = add(on(off, new NumberSetting(prefix + "away", "Further off, or closer.", 0, -100, 100, 1, "%")));
            size = add(on(off, new NumberSetting(prefix + "size", "Of the item.", 100, 20, 200, 5, "%")));
            turn = add(on(off, new NumberSetting(prefix + "turn", "Around the upright axis.", 0, -180, 180, 5, "°")));
            tilt = add(on(off, new NumberSetting(prefix + "tilt", "Forwards or back.", 0, -180, 180, 5, "°")));
            roll = add(on(off, new NumberSetting(prefix + "roll", "Like a wheel.", 0, -180, 180, 5, "°")));
        }

        private <T extends Setting<?>> T on(boolean off, T setting) {
            return off ? Setting.when(() -> !same.get(), setting) : setting;
        }
    }

    /** How an item moves when you hit or dig with it. */
    public enum Swing { USUAL, PUSH, SLASH, SPIN, STILL }

    private final BoolSetting same = new BoolSetting("Off hand the same", "Mirrors the main hand's place.", true);
    private final Hand main = new Hand("Main hand ", false);
    private final Hand off;
    private final NumberSetting shield = add(new NumberSetting("Shield lower", "Keeps a shield you carry out of the way. It still blocks just the same.", 45, 0, 100, 5, "%"));
    private final NumberSetting raised = add(new NumberSetting("Shield while blocking", "How far down it is while you block with it.", 35, 0, 100, 5, "%"));
    private final BoolSetting steady = add(new BoolSetting("No dip when you hit", "Minecraft drops your hand after every hit until the next one is charged. This keeps it up. It still goes down when you take something else.", true));
    private final ModeSetting<Swing> swing = add(new ModeSetting<>("Swing", "How the item moves when you hit: as usual, thrust forwards, sweep sideways, turn over, or not at all.", Swing.USUAL));

    /** Where a shield is now, and since when. */
    private double low;
    private long lowAt;
    /** What's in the main hand, and whether it's just being changed for something else. */
    private ItemStack held = ItemStack.EMPTY;
    private int heldSlot = -1;
    private long clock, switched, shown;
    private boolean switching;

    public ViewModel() {
        add(same);
        off = new Hand("Off hand ", true);
        on(Events.Tick.class, e -> tick());
        add(new KeySetting("Inspect", "Holds the item up and turns it once around.", Keybind.NONE, this::inspect));
    }

    /** Shows the item in the main hand from all sides. */
    public void inspect() {
        Showing.start(Showing.Style.TURN, 2.6);
    }

    private Hand hand(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND || same.get() ? main : off;
    }

    private void tick() {
        clock++;
        ItemStack now = mc.player.getMainHandItem();
        int slot = mc.player.getInventory().getSelectedSlot();
        if (slot != heldSlot || !ItemStack.isSameItem(now, held)) {
            switching = true;
            switched = clock;
        }
        heldSlot = slot;
        held = now.copy();
    }

    /** How far the hand is lowered, 0 to 1. Only taking something else in it lowers it. */
    public float lowered(InteractionHand which, ItemStack item, float usual) {
        if (which != InteractionHand.MAIN_HAND || !isEnabled() || !steady.get() || mc.player.isHandsBusy() || !ItemStack.isSameItem(item, mc.player.getMainHandItem())) return usual;
        if (switching && (usual < 0.1f || clock - switched > 12)) {
            switching = false;
            shown = System.nanoTime();
        }
        return switching ? usual : Math.min(usual, Math.max(0, 1 - (System.nanoTime() - shown) / 2e8f));
    }

    /** How far down a shield is held, in blocks. It glides from one place to the other. */
    private double lowers(InteractionHand hand, ItemStack item) {
        if (!(item.getItem() instanceof ShieldItem) || mc.player == null) return 0;
        long now = System.nanoTime();
        double to = (mc.player.isUsingItem() && mc.player.getUsedItemHand() == hand ? raised : shield).get() / 100 * 0.6;
        low += (to - low) * (1 - Math.exp(-Math.min(0.2, (now - lowAt) / 1e9) * 18));
        lowAt = now;
        return low;
    }

    /** Moves the hand. {@code side} is 1 for the right and -1 for the left. */
    public void place(PoseStack pose, InteractionHand hand, ItemStack item, int side) {
        if (!isEnabled()) return;
        Hand h = hand(hand);
        double lower = lowers(hand, item);
        pose.translate(side * h.x.get() / 100, h.y.get() / 100 - lower, -h.z.get() / 100);
    }

    /** Turns and sizes the item in its place. */
    public void turn(PoseStack pose, InteractionHand hand, int side) {
        if (!isEnabled()) return;
        Hand h = hand(hand);
        if (h.turn.get() != 0) pose.mulPose(Axis.YP.rotationDegrees(side * h.turn.f()));
        if (h.tilt.get() != 0) pose.mulPose(Axis.XP.rotationDegrees(h.tilt.f()));
        if (h.roll.get() != 0) pose.mulPose(Axis.ZP.rotationDegrees(side * h.roll.f()));
        float size = h.size.f() / 100;
        pose.scale(size, size, size);
    }

    /** Moves the item through a swing, {@code t} from 0 to 1. False if Minecraft's own way is wanted. */
    public boolean swing(PoseStack pose, float t, int side) {
        if (!isEnabled() || swing.get() == Swing.USUAL) return false;
        float s = (float) Math.sin(Math.sqrt(t) * Math.PI);
        switch (swing.get()) {
            case PUSH -> {
                pose.translate(-side * 0.10f * s, 0.06f * s, -0.42f * s);
                pose.mulPose(Axis.XP.rotationDegrees(-22 * s));
            }
            case SLASH -> {
                pose.translate(-side * 0.42f * s, 0.10f * s, -0.18f * s);
                pose.mulPose(Axis.YP.rotationDegrees(side * 58 * s));
                pose.mulPose(Axis.ZP.rotationDegrees(side * 34 * s));
            }
            case SPIN -> pose.mulPose(Axis.XP.rotationDegrees(-360 * (1 - (1 - t) * (1 - t))));
            default -> {}
        }
        return true;
    }
}

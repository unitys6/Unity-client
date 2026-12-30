package unity.modules.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.Blast;

/** An anchor placed, charged and set off, one after the other. */
@ModuleInfo(id = "anchor-macro", name = "Anchor Macro", category = Category.COMBAT, icon = "zap", since = "2.2", description = "Hold right click with respawn anchors, or its own key with anything in your hand: places one, charges it with glowstone from your hotbar and sets it off. If something's in the way it says what.")
public final class AnchorMacro extends Combo {
    private final NumberSetting pace = add(new NumberSetting("Click every", "4 is as fast as holding the button does it, less is like clicking.", 3, 2, 10, 1, " ticks"));
    private final BoolSetting again = add(new BoolSetting("Again and again", "Places the next one after it has gone off. Off does one for each press.", true));
    private int blown, fired = -99, clock;
    private boolean once;
    /** Where the last one was put against. */
    private Vec3 put;

    public AnchorMacro() {
        super("anchors");
    }

    @Override
    Item with() {
        return Items.RESPAWN_ANCHOR;
    }

    @Override
    boolean inHand() {
        return mc.player.getMainHandItem().is(Items.RESPAWN_ANCHOR);
    }

    @Override
    void begin() {
        once = false;
        fired = -99;
        put = null;
    }

    @Override
    void away() {
        put = null;
        fired = -99;
    }

    @Override
    String step(Inventory all) {
        clock++;
        if (mc.level.dimension() == Level.NETHER) return "anchors don't explode in the Nether";
        if (once) return null;
        if (fired >= 0 && spot != null && charge(spot) < 0) {
            // It went off.
            blown++;
            fired = -99;
            spot = null;
            once = !again.get();
            if (once) return null;
        }
        // Back to where it was put, which is lower than the anchor that stood on it.
        if (spot == null && put != null && aims.get() && off(put) > 2 && aim(put, "the ground") == null) return null;
        BlockHitResult b = block();
        if (spot != null && charge(spot) >= 0 && (b == null || !b.getBlockPos().equals(spot))) return aim(face(spot), "the anchor");
        if (b == null) return mc.hitResult instanceof EntityHitResult e ? e.getEntity().getName().getString() + " is in the way" : "look at a block within reach";
        BlockPos pos = b.getBlockPos();
        int charge = charge(pos), glow = slot(all, Items.GLOWSTONE);
        if (charge < 0) {
            int anchors = slot(all, Items.RESPAWN_ANCHOR);
            if (anchors < 0) return "no anchors in your hotbar";
            if (glow < 0) return "no glowstone in your hotbar";
            BlockPos to = room(b);
            if (to == null) return "no room for an anchor there";
            if (!hold(all, anchors) || since < pace.i()) return null;
            spot = to;
            put = b.getLocation();
            use();
            return null;
        }
        spot = pos;
        if (charge == 0) {
            if (glow < 0) return "no glowstone in your hotbar";
            if (hold(all, glow) && since >= pace.i()) use();
            return null;
        }
        if (deadly(pos.getCenter(), Blast.ANCHOR)) return "that anchor would kill you: armour, a totem, or a step back";
        // The server hasn't answered yet.
        if (fired >= 0 && clock - fired < answer() + 4) return null;
        // With glowstone in the hand it would only be charged further.
        int other = all.getItem(home()).is(Items.GLOWSTONE) ? slot(all, Items.RESPAWN_ANCHOR) : home();
        if (other < 0) other = (glow + 1) % 9;
        if (!hold(all, other) || since < pace.i()) return null;
        use();
        fired = clock;
        return null;
    }

    /** How charged the anchor there is, or -1 when there's none. */
    private static int charge(BlockPos at) {
        BlockState state = mc.level.getBlockState(at);
        return state.is(Blocks.RESPAWN_ANCHOR) ? state.getValue(RespawnAnchorBlock.CHARGE) : -1;
    }

    /** Anchors set off so far. */
    public int blown() {
        return blown;
    }
}

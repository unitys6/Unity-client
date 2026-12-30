package unity.modules.combat;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.Blast;

/** Obsidian where there's none, a crystal on it, a hit on the crystal, and the next one. */
@ModuleInfo(id = "crystal-macro", name = "Crystal Macro", category = Category.COMBAT, icon = "gem", since = "2.2", description = "Hold right click with end crystals, or its own key with anything in your hand: puts obsidian down where there's none, a crystal on it, hits it, and places the next. If something's in the way it says what.")
public final class CrystalMacro extends Combo {
    private final NumberSetting place = add(new NumberSetting("Place after", "Ticks from one crystal to the next. 4 is as fast as holding the button does it, less is like clicking.", 3, 1, 10, 1, " ticks"));
    private final NumberSetting hit = add(new NumberSetting("Hit after", "Ticks from seeing a crystal to hitting it.", 1, 0, 10, 1, " ticks"));
    private final BoolSetting obsidian = add(new BoolSetting("Lays obsidian", "Puts obsidian from your hotbar down first where you look at something else.", true));
    private final BoolSetting ahead = add(new BoolSetting("Doesn't wait for the server", "Takes a crystal you hit away at once instead of when the server's answer comes, so a slow connection doesn't slow it down. Comes back if the server says otherwise.", true));
    /** Crystals taken away before the server said so, and when. */
    private final Map<Entity, Integer> early = new HashMap<>();
    private Entity struck;
    private int seen, hits, last = -1, lastHit, clock;

    public CrystalMacro() {
        super("crystals");
        on(Events.WorldChange.class, e -> early.clear());
        on(Events.PacketIn.class, e -> {
            if (e.packet() instanceof ClientboundRemoveEntitiesPacket gone) mc.execute(() -> early.keySet().removeIf(c -> gone.getEntityIds().contains(c.getId())));
        });
        on(Events.Attack.class, e -> struck = home() >= 0 && ahead.get() && e.target() instanceof EndCrystal && early.size() < 32 ? e.target() : null);
        on(Events.Tick.class, e -> {
            clock++;
            early.entrySet().removeIf(c -> {
                if (clock - c.getValue() < 20 + answer()) return false;
                // The server never took it away: it's still there.
                EndCrystal back = new EndCrystal(mc.level, c.getKey().getX(), c.getKey().getY(), c.getKey().getZ());
                back.setId(c.getKey().getId());
                back.setUUID(c.getKey().getUUID());
                if (mc.level.getEntity(back.getId()) == null) mc.level.addEntity(back);
                return true;
            });
        });
    }

    @Override
    Item with() {
        return Items.END_CRYSTAL;
    }

    @Override
    boolean inHand() {
        return mc.player.getMainHandItem().is(Items.END_CRYSTAL) || mc.player.getOffhandItem().is(Items.END_CRYSTAL);
    }

    @Override
    void begin() {
        seen = 0;
        last = -1;
        struck = null;
    }

    @Override
    String step(Inventory all) {
        if (struck != null) {
            // The hit went out: the next one can go down right behind it.
            early.put(struck, clock);
            mc.level.removeEntity(struck.getId(), Entity.RemovalReason.KILLED);
            struck = null;
            mc.gameRenderer.pick(1);
        }
        EndCrystal at = mc.hitResult instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal c ? c : null;
        if (at != null) spot = at.blockPosition().below();
        EndCrystal next = at != null ? at : standing();
        if (next != null) return strike(next, at == next);
        seen = 0;
        int crystals = mc.player.getOffhandItem().is(Items.END_CRYSTAL) ? home() : slot(all, Items.END_CRYSTAL);
        if (crystals < 0) return "no crystals in your hotbar";
        BlockHitResult b = block();
        // Something else came under the crosshair: back to where it was, unless you turned away.
        if (spot != null && (b == null || !b.getBlockPos().equals(spot)) && base(spot) && near(spot)) {
            return aim(face(spot), "the block");
        }
        if (b == null) return mc.hitResult instanceof EntityHitResult other ? other.getEntity().getName().getString() + " is in the way" : "look at a block within reach";
        BlockPos on = b.getBlockPos();
        if (base(on)) {
            String full = above(on);
            if (full != null) return full;
            spot = on;
            if (!hold(all, crystals) || since < place.i()) return null;
            use();
            return null;
        }
        if (!obsidian.get()) return "look at obsidian or bedrock";
        int stone = slot(all, Items.OBSIDIAN);
        if (stone < 0) return "look at obsidian, or put some in your hotbar";
        BlockPos to = room(b);
        if (to == null) return "no room for obsidian there";
        if (!mc.level.isEmptyBlock(to.above())) return "no room for a crystal there";
        if (!hold(all, stone) || since < place.i()) return null;
        spot = to;
        use();
        return null;
    }

    private String strike(EndCrystal c, boolean aimed) {
        // One hit does it. Again only when the server hasn't answered.
        if (c.getId() == last && clock - lastHit < answer() + 4) return null;
        if (deadly(c.position(), Blast.CRYSTAL)) return "that crystal would kill you: armour, a totem, or a step back";
        if (c.getBoundingBox().distanceToSqr(mc.player.getEyePosition()) > reach() * reach()) return "too far to hit, go closer";
        if (!aimed) {
            seen = 0;
            return aim(sight(c), "the crystal");
        }
        if (seen++ < hit.i()) return null;
        seen = 0;
        hits++;
        last = c.getId();
        lastHit = clock;
        hit();
        since = Math.max(since, place.i() - 1);
        return null;
    }

    /** The point of a crystal that's nearest to the block it stands on, so the view hardly moves in between. */
    private Vec3 sight(EndCrystal c) {
        AABB box = c.getBoundingBox();
        Vec3 eye = mc.player.getEyePosition();
        return eye.y > box.minY + 0.1 ? new Vec3(c.getX(), box.minY + 0.05, c.getZ()) : box.getCenter();
    }

    /** The crystal on the block that's worked on, or null. */
    private EndCrystal standing() {
        if (spot == null) return null;
        return mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(spot.above())).stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(Blast.crystalOn(spot)))).orElse(null);
    }

    private static boolean base(BlockPos at) {
        BlockState state = mc.level.getBlockState(at);
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
    }

    /** What keeps a crystal from being put on it, or null. The game asks for two blocks without anybody in them, one of them empty. */
    private String above(BlockPos on) {
        BlockPos up = on.above();
        if (!mc.level.isEmptyBlock(up)) return "no room on that block";
        var there = mc.level.getEntities(null, new AABB(up.getX(), up.getY(), up.getZ(), up.getX() + 1, up.getY() + 2, up.getZ() + 1));
        return there.isEmpty() ? null : there.contains(mc.player) ? "you're standing where the crystal goes" : "something is standing there";
    }

    private static boolean near(BlockPos at) {
        double reach = mc.player.blockInteractionRange();
        return new AABB(at).distanceToSqr(mc.player.getEyePosition()) < reach * reach;
    }

    private static double reach() {
        return mc.player.entityInteractionRange();
    }

    /** Crystals hit so far. */
    public int hits() {
        return hits;
    }
}

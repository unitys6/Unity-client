package unity.modules.render;

import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.utils.Crowds;

/** Leaves out most of a crowd when the world is drawn. Everything is still there: it can be hit, picked up and heard. */
@ModuleInfo(id = "farm-boost", name = "Farm Boost", category = Category.RENDER, icon = "tractor", since = "2.5", enabled = true, description = "Big farms without the lag: where dozens of the same mobs, items, TNT or minecarts are in one place, only some of them are drawn.")
public final class FarmBoost extends Module {
    private static final String MOBS = "Mobs", ITEMS = "Items and XP", TNT = "TNT and falling blocks", CARTS = "Minecarts", ARROWS = "Arrows";

    private final MultiSetting kinds = add(new MultiSetting("Thin out", "Players, bosses and anything with a name are always drawn.", List.of(MOBS, ITEMS, TNT, CARTS, ARROWS), Set.of(MOBS, ITEMS, TNT, CARTS, ARROWS)));
    private final NumberSetting most = add(new NumberSetting("Of each kind", "So many are drawn in a cube of 8 blocks.", 16, 2, 64, 1, ""));
    private final NumberSetting near = add(new NumberSetting("Always near you", "Up to here everything is drawn.", 6, 0, 24, 1, " m"));
    private final NumberSetting chests = add(new NumberSetting("Chests and signs", "How far they're drawn. 64 is as far as Minecraft does.", 64, 8, 64, 4, " m"));
    private volatile IntSet hidden = IntSets.EMPTY_SET;
    private int clock;

    public FarmBoost() {
        on(Events.WorldChange.class, e -> hidden = IntSets.EMPTY_SET);
        on(Events.Tick.class, e -> {
            if (++clock % 4 == 0) look();
        });
    }

    private void look() {
        Vec3 at = mc.gameRenderer.getMainCamera().position();
        double close = near.get() * near.get();
        List<Crowds.One> all = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            Object kind = kind(e);
            if (kind != null) all.add(new Crowds.One(e.getId(), kind, e.getX(), e.getY(), e.getZ(), e.distanceToSqr(at) < close));
        }
        hidden = all.size() <= most.i() ? IntSets.EMPTY_SET : Crowds.tooMany(all, most.i());
    }

    /** What it counts as, or null when it's always drawn. */
    private Object kind(Entity e) {
        if (e instanceof Player || e instanceof WitherBoss || e instanceof EnderDragon || e.hasCustomName() || e.isPassenger() && e.getVehicle() instanceof Player) return null;
        if (e instanceof ItemEntity || e instanceof ExperienceOrb) return kinds.has(ITEMS) ? ITEMS : null;
        if (e instanceof PrimedTnt || e instanceof FallingBlockEntity) return kinds.has(TNT) ? TNT : null;
        if (e instanceof AbstractMinecart) return kinds.has(CARTS) ? CARTS : null;
        if (e instanceof AbstractArrow) return kinds.has(ARROWS) ? ARROWS : null;
        return e instanceof LivingEntity && !(e instanceof ArmorStand) && kinds.has(MOBS) ? e.getType() : null;
    }

    /** Whether one of a crowd isn't drawn. Asked for every one of them in every frame. */
    public boolean hides(Entity e) {
        return !hidden.isEmpty() && hidden.contains(e.getId()) && isEnabled();
    }

    /** Whether a chest, a sign or the like is too far away. */
    public boolean hides(BlockEntity b, Vec3 from) {
        return chests.get() < 64 && isEnabled() && b.getBlockPos().distToCenterSqr(from) > chests.get() * chests.get();
    }

    /** How many are left out now. */
    public int hidden() {
        return hidden.size();
    }

    @Override
    protected void onDisable() {
        hidden = IntSets.EMPTY_SET;
    }

    @Override
    public String status() {
        return hidden.isEmpty() ? null : hidden.size() + " left out";
    }
}

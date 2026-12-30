package unity.modules.combat;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.utils.Blast;

/** What the crystal or anchor under your crosshair would do to you and to whoever is next to it. */
@ModuleInfo(id = "blast-damage", name = "Blast Damage", category = Category.COMBAT, icon = "flame", since = "2.2", description = "Look at a crystal, an anchor or obsidian with crystals in your hand: shows how many hearts the blast costs you and the player beside it, armour and enchantments included.")
public final class BlastDamage extends TextHud {
    private static final int GOOD = 0xFF3DD68C, BAD = 0xFFF2555A, SOME = 0xFFF5B83D;
    private final BoolSetting mobs = add(new BoolSetting("Mobs too", "Also mobs and animals, not only players.", false));

    public BlastDamage() {
        super(0.5f, 0.565f);
    }

    /** What would go off, or null. */
    private static Vec3 centre(float[] power) {
        HitResult at = mc.hitResult;
        if (at instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal c) {
            power[0] = Blast.CRYSTAL;
            return c.position();
        }
        if (!(at instanceof BlockHitResult b) || at.getType() == HitResult.Type.MISS) return null;
        BlockPos pos = b.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        if (state.is(Blocks.RESPAWN_ANCHOR) && mc.level.dimension() != Level.NETHER) {
            power[0] = Blast.ANCHOR;
            return pos.getCenter();
        }
        power[0] = Blast.CRYSTAL;
        boolean crystals = mc.player.getMainHandItem().is(Items.END_CRYSTAL) || mc.player.getOffhandItem().is(Items.END_CRYSTAL);
        return crystals && (state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK)) && mc.level.isEmptyBlock(pos.above()) ? Blast.crystalOn(pos) : null;
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        float[] power = new float[1];
        Vec3 at = mc.player == null || mc.level == null ? null : centre(power);
        if (at == null) {
            if (preview) {
                out.add(new Row("You", "2.5 hearts", GOOD));
                out.add(new Row("Steve", "8.0 hearts", GOOD));
            }
            return;
        }
        float mine = Blast.damage(at, power[0], mc.player);
        out.add(new Row("You", words(mine, mc.player), mine >= mc.player.getHealth() + mc.player.getAbsorptionAmount() ? BAD : mine > 6 ? SOME : GOOD));
        LivingEntity other = mc.level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(power[0] * 2), e -> e != mc.player && e.isAlive() && !e.isInvisibleTo(mc.player) && (e instanceof AbstractClientPlayer || mobs.get()))
            .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
        if (other == null) return;
        float theirs = Blast.damage(at, power[0], other);
        out.add(new Row(other.getName().getString(), words(theirs, other), theirs >= other.getHealth() + other.getAbsorptionAmount() ? GOOD : 0));
    }

    private static String words(float damage, LivingEntity who) {
        String hearts = String.format(Locale.ROOT, "%.1f hearts", damage / 2);
        return damage >= who.getHealth() + who.getAbsorptionAmount() && damage > 0 ? hearts + ", deadly" : hearts;
    }

    @Override
    protected boolean hasContent() {
        return mc.player != null && mc.level != null && centre(new float[1]) != null;
    }
}

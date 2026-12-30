package unity.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;

/** How much an explosion would hurt somebody, worked out as Minecraft does from what the server has sent about them. */
public final class Blast {
    public static final float CRYSTAL = 6, ANCHOR = 5;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private Blast() {}

    public static Vec3 crystalOn(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1, base.getZ() + 0.5);
    }

    /** In health points: two are a heart. */
    public static float damage(Vec3 centre, float power, LivingEntity who) {
        Minecraft mc = Minecraft.getInstance();
        double reach = power * 2, far = Math.sqrt(who.distanceToSqr(centre)) / reach;
        if (far > 1 || who instanceof Player p && (p.isCreative() || p.isSpectator())) return 0;
        double impact = (1 - far) * ServerExplosion.getSeenPercent(centre, who);
        float damage = (float) ((impact * impact + impact) / 2 * 7 * reach + 1);
        if (who instanceof Player) {
            Difficulty how = mc.level.getDifficulty();
            damage = switch (how) {
                case PEACEFUL -> 0;
                case EASY -> Math.min(damage / 2 + 1, damage);
                case NORMAL -> damage;
                case HARD -> damage * 1.5f;
            };
        }
        damage = CombatRules.getDamageAfterAbsorb(who, damage, mc.level.damageSources().explosion((Explosion) null), who.getArmorValue(), (float) who.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        var resistance = who.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) damage *= Math.max(0, 1 - 0.2f * (resistance.getAmplifier() + 1));
        int guard = 0;
        for (EquipmentSlot slot : ARMOR) guard += level(Enchantments.PROTECTION, who, slot) + 2 * level(Enchantments.BLAST_PROTECTION, who, slot);
        return CombatRules.getDamageAfterMagicAbsorb(damage, Math.min(20, guard));
    }

    private static int level(ResourceKey<Enchantment> what, LivingEntity who, EquipmentSlot slot) {
        Holder<Enchantment> holder = Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(what).orElse(null);
        return holder == null ? 0 : EnchantmentHelper.getItemEnchantmentLevel(holder, who.getItemBySlot(slot));
    }

    /** Whether you'd be left with less than this much health. A totem in your hands counts as enough. */
    public static boolean tooMuch(Vec3 centre, float power, double least) {
        Player me = Minecraft.getInstance().player;
        if (me.getMainHandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) || me.getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) return false;
        return me.getHealth() + me.getAbsorptionAmount() - damage(centre, power, me) < least;
    }
}

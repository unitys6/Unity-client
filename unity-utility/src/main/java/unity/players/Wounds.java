package unity.players;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import unity.core.EventManager;
import unity.events.Events;
import unity.utils.Blast;

/**
 * Works out how much health somebody has left on servers that keep it to themselves: from every hit the server confirms,
 * the weapon it was done with, their armor and its enchantments, and from what they eat and drink and their totems. It
 * begins at full health and stays an estimate, and is shown as one: with a "~" in front.
 */
public final class Wounds {
    /** Ticks: a hit of yours is answered within this, a hidden number shows itself after this, and somebody gone this long has healed. */
    private static final int ANSWER = 40, SILENT = 10, HEALED = 1200;
    /** Ticks from one point to the next: just so, right after eating, and with the regeneration of golden apples and totems. */
    private static final int SLOW = 80, FED = 10, REGENERATION = 25;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Minecraft mc = Minecraft.getInstance();
    private static final Wounds INSTANCE = new Wounds();

    /** What's known about one player. */
    private static final class Body {
        float points, gold;
        int hurt = -1, seen, goldEnds, healsUntil, fed, eaten;
        ItemStack eats = ItemStack.EMPTY;
        /** How high up they were since they last stood on something. */
        double high = Double.NEGATIVE_INFINITY;
        /** The number the server sent when they were last hit, and when it's looked at again. */
        float sent;
        int check = -1;

        Body(float most) {
            points = most;
        }
    }

    private record Hit(int target, float damage, int breach, int when) {}

    private record Bang(Vec3 centre, float power, int when) {}

    private final Map<UUID, Body> bodies = new HashMap<>();
    private Hit mine;
    private Bang bang;
    private int clock;

    private Wounds() {}

    public static Wounds get() {
        return INSTANCE;
    }

    /** Called once, when the client starts. */
    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> bodies.clear());
        events.on(Events.Attack.class, e -> {
            if (e.target() instanceof Player p && mc.player != null) mine = new Hit(p.getId(), swing(mc.player, p), level(Enchantments.BREACH, mc.player.getMainHandItem()), clock);
        });
        events.on(Events.PacketIn.class, e -> {
            if (e.packet() instanceof ClientboundDamageEventPacket p) mc.execute(() -> hurt(p));
            else if (e.packet() instanceof ClientboundExplodePacket p) mc.execute(() -> bang = new Bang(p.center(), p.radius(), clock));
            else if (e.packet() instanceof ClientboundEntityEventPacket p && p.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) mc.execute(() -> {
                if (mc.level != null && p.getEntity(mc.level) instanceof Player who) saved(who);
            });
        });
        events.on(Events.Tick.class, e -> tick());
    }

    /** Health in points as far as it can be worked out, never quite 0 for somebody who's standing there. */
    public float points(Player p) {
        Body b = bodies.get(p.getUUID());
        return b == null ? most(p) : Math.max(0.5f, b.points);
    }

    public float gold(Player p) {
        Body b = bodies.get(p.getUUID());
        return b == null ? 0 : b.gold;
    }

    // ------------------------------------------------------------ time

    private void tick() {
        clock++;
        if (mc.level == null) return;
        for (Player p : mc.level.players()) {
            if (p == mc.player) continue;
            Body b = bodies.computeIfAbsent(p.getUUID(), id -> new Body(most(p)));
            if (p.deathTime > 0 || clock - b.seen > HEALED) {
                b.points = most(p);
                b.gold = 0;
                b.healsUntil = b.fed = 0;
            }
            b.seen = clock;
            eats(p, b);
            heals(p, b);
            if (p.onGround() || p.isInWater() || p.isFallFlying()) b.high = p.getY();
            else b.high = Math.max(b.high, p.getY());
            if (b.check == clock) {
                b.check = -1;
                Vital.answer(p, p.getHealth() + p.getAbsorptionAmount() != b.sent);
            }
        }
    }

    private void heals(Player p, Body b) {
        if (b.gold > 0 && clock >= b.goldEnds) b.gold = 0;
        float most = most(p);
        if (b.points >= most) {
            b.points = most;
            return;
        }
        if (clock < b.healsUntil && clock % REGENERATION == 0) b.points++;
        if (b.fed > 0 && clock % FED == 0) {
            b.fed--;
            b.points++;
        } else if (clock % SLOW == 0) b.points++;
    }

    /** Notices a bite or a drink that was finished, not one that was broken off. */
    private void eats(Player p, Body b) {
        if (p.isUsingItem()) {
            b.eats = p.getUseItem().copy();
            b.eaten++;
            return;
        }
        ItemStack had = b.eats;
        int ticks = b.eaten;
        b.eats = ItemStack.EMPTY;
        b.eaten = 0;
        if (had.isEmpty() || ticks < had.getUseDuration(p) - 4) return;
        if (had.is(Items.GOLDEN_APPLE)) glows(b, 4, 2400, 100);
        else if (had.is(Items.ENCHANTED_GOLDEN_APPLE)) glows(b, 16, 2400, 400);
        if (had.has(DataComponents.FOOD)) b.fed = 6;
        PotionContents drink = had.get(DataComponents.POTION_CONTENTS);
        if (drink != null) for (MobEffectInstance effect : drink.getAllEffects()) {
            if (effect.is(MobEffects.INSTANT_HEALTH)) b.points = Math.min(most(p), b.points + (4 << effect.getAmplifier()));
            else if (effect.is(MobEffects.REGENERATION)) b.healsUntil = Math.max(b.healsUntil, clock + effect.getDuration());
        }
    }

    private void glows(Body b, float gold, int lasts, int heals) {
        b.gold = Math.max(b.gold, gold);
        b.goldEnds = clock + lasts;
        b.healsUntil = Math.max(b.healsUntil, clock + heals);
    }

    private void saved(Player p) {
        Body b = bodies.computeIfAbsent(p.getUUID(), id -> new Body(most(p)));
        b.points = 1;
        b.gold = 0;
        glows(b, 8, 100, 900);
    }

    // ------------------------------------------------------------ hits

    /** The server says that somebody was hurt, by whom and how, but not how much. */
    private void hurt(ClientboundDamageEventPacket e) {
        if (mc.level == null || !(mc.level.getEntity(e.entityId()) instanceof Player p) || p == mc.player) return;
        Body b = bodies.computeIfAbsent(p.getUUID(), id -> new Body(most(p)));
        Holder<DamageType> how = e.sourceType();
        Entity by = mc.level.getEntity(e.sourceCauseId()), with = mc.level.getEntity(e.sourceDirectId());
        float damage = how.is(DamageTypeTags.IS_EXPLOSION) ? blast(p) : reduced(p, how, raw(p, b, how, by, with), breach(p, by, with));
        b.sent = p.getHealth() + p.getAbsorptionAmount();
        if (damage >= 1) b.check = clock + SILENT;
        float gold = Math.min(b.gold, damage);
        b.gold -= gold;
        b.points = Math.max(0, b.points - (damage - gold));
        b.hurt = clock;
    }

    private float blast(Player p) {
        if (bang == null || clock - bang.when > 10) return 0;
        return Blast.damage(bang.centre, bang.power > 0 ? bang.power : Blast.CRYSTAL, p);
    }

    private int breach(Player p, Entity by, Entity with) {
        if (by != with || !(by instanceof LivingEntity who)) return 0;
        return by == mc.player && answers(p) ? mine.breach : level(Enchantments.BREACH, who.getMainHandItem());
    }

    private boolean answers(Player p) {
        return mine != null && mine.target == p.getId() && clock - mine.when <= ANSWER;
    }

    /** What it does before armor. */
    private float raw(Player p, Body b, Holder<DamageType> how, Entity by, Entity with) {
        if (how.is(DamageTypeTags.IS_FALL)) return b.high == Double.NEGATIVE_INFINITY ? 0 : (float) Math.max(0, Math.ceil(b.high - p.getY() - 3));
        if (how.is(DamageTypeTags.IS_PROJECTILE)) {
            if (how.is(DamageTypes.TRIDENT)) return 8;
            // As fast as an arrow from a bow that was drawn all the way, unless it's still there to be asked.
            double fast = with == null || with.getDeltaMovement().lengthSqr() < 0.01 ? 3 : with.getDeltaMovement().length();
            int power = by instanceof LivingEntity who ? level(Enchantments.POWER, who.getMainHandItem()) : 0;
            return (float) Math.ceil(Math.min(3.2, fast) * (2 + (power > 0 ? 0.5 * power + 0.5 : 0)));
        }
        if (by instanceof LivingEntity who && by == with) {
            if (by == mc.player && answers(p)) return mine.damage;
            return who instanceof Player other ? swing(other, p) : 4;
        }
        if (how.is(DamageTypes.LAVA)) return 4;
        if (how.is(DamageTypes.DROWN)) return 2;
        if (how.is(DamageTypes.SONIC_BOOM)) return 10;
        if (how.is(DamageTypes.LIGHTNING_BOLT)) return 5;
        if (how.is(DamageTypes.FELL_OUT_OF_WORLD)) return 4;
        if (how.is(DamageTypes.MAGIC) || how.is(DamageTypes.INDIRECT_MAGIC)) return by == null ? 1 : 6;
        return 1;
    }

    /** One swing of somebody's weapon at somebody, as they stand and fall at this moment. */
    private static float swing(Player who, Player at) {
        ItemStack weapon = who.getMainHandItem();
        boolean me = who instanceof LocalPlayer;
        // Others' recovery isn't sent. Those who mean it wait for it.
        float charged = me ? who.getAttackStrengthScale(0.5f) : 1;
        // The client doesn't add these up by itself, not even for you. Others' effects aren't sent.
        MobEffectInstance strength = who.getEffect(MobEffects.STRENGTH), weakness = who.getEffect(MobEffects.WEAKNESS);
        float strong = Math.max(0, 1 + worn(weapon, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE) + (strength == null ? 0 : 3 * (strength.getAmplifier() + 1)) - (weakness == null ? 0 : 4 * (weakness.getAmplifier() + 1)));
        boolean falls = !who.onGround() && (me ? who.fallDistance > 0 : who.getY() < who.yo) && !who.onClimbable() && !who.isInWater() && !who.isPassenger() && !who.isSprinting() && !who.hasEffect(MobEffects.BLINDNESS);
        float swing = Hurt.swing(strong, level(Enchantments.SHARPNESS, weapon), charged, falls && charged > 0.9f);
        if (weapon.is(Items.MACE) && who.fallDistance > 1.5) {
            double fell = who.fallDistance;
            swing += (float) (4 * Math.min(3, fell) + 2 * Math.clamp(fell - 3, 0, 5) + Math.max(0, fell - 8) + 0.5 * level(Enchantments.DENSITY, weapon) * fell);
        }
        return swing;
    }

    private static float reduced(Player p, Holder<DamageType> how, float damage, int breach) {
        if (damage <= 0) return 0;
        float armor = 0, tough = 0;
        int guard = 0;
        boolean fire = how.is(DamageTypeTags.IS_FIRE), fall = how.is(DamageTypeTags.IS_FALL), shot = how.is(DamageTypeTags.IS_PROJECTILE);
        for (EquipmentSlot slot : ARMOR) {
            ItemStack piece = p.getItemBySlot(slot);
            armor += worn(piece, slot, Attributes.ARMOR);
            tough += worn(piece, slot, Attributes.ARMOR_TOUGHNESS);
            guard += level(Enchantments.PROTECTION, piece);
            if (fire) guard += 2 * level(Enchantments.FIRE_PROTECTION, piece);
            if (shot) guard += 2 * level(Enchantments.PROJECTILE_PROTECTION, piece);
            if (fall) guard += 3 * level(Enchantments.FEATHER_FALLING, piece);
        }
        // The server's own number, where it sends one, also counts what isn't worn.
        armor = how.is(DamageTypeTags.BYPASSES_ARMOR) ? 0 : Math.max(armor, p.getArmorValue());
        MobEffectInstance resists = p.getEffect(MobEffects.RESISTANCE);
        return Hurt.after(damage, armor, Math.max(tough, (float) p.getAttributeValue(Attributes.ARMOR_TOUGHNESS)), how.is(DamageTypeTags.BYPASSES_ENCHANTMENTS) ? 0 : guard, resists == null ? 0 : resists.getAmplifier() + 1, breach);
    }

    private static float worn(ItemStack stack, EquipmentSlot slot, Holder<Attribute> what) {
        float[] sum = new float[1];
        stack.forEachModifier(slot, (attribute, modifier) -> {
            if (attribute.is(what) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) sum[0] += (float) modifier.amount();
        });
        return sum[0];
    }

    private static int level(ResourceKey<Enchantment> what, ItemStack on) {
        Holder<Enchantment> holder = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(what).orElse(null);
        return holder == null || on.isEmpty() ? 0 : EnchantmentHelper.getItemEnchantmentLevel(holder, on);
    }

    private static float most(Player p) {
        float most = p.getMaxHealth();
        return most >= 2 && most <= 200 ? most : 20;
    }
}

package unity.pets;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.mixin.PandaAccessor;

/**
 * A pet: one of Minecraft's own animals or a home-made one that isn't added to the world. So nothing can hit it, nothing finds it and the
 * server never hears of it. It's moved and posed here and drawn by {@link unity.modules.render.Pet}.
 */
public final class Companion implements PetBody.Surroundings {
    public final PetKind kind;
    public final ClientLevel level;
    public final LivingEntity entity;
    public final PetBody body;
    private final Puppet puppet;
    private float size = 1;
    private int glad;

    private Companion(PetKind kind, ClientLevel level, LivingEntity entity) {
        this.kind = kind;
        this.level = level;
        this.entity = entity;
        puppet = kind.homemade ? new Puppet(kind, kind.name().toLowerCase(java.util.Locale.ROOT)) : null;
        body = new PetBody(kind.flies, kind.width, kind.height, new java.util.Random());
    }

    /** Null if the server's version of the game has none of that kind. */
    public static Companion of(PetKind kind, ClientLevel level) {
        LivingEntity made = kind.make(level);
        return made == null ? null : new Companion(kind, level, made);
    }

    public void dress(String look, DyeColor collar, String name, boolean shown, float scale) {
        kind.look(entity, look);
        if (entity instanceof Cat) entity.setComponent(DataComponents.CAT_COLLAR, collar);
        if (entity instanceof Wolf) entity.setComponent(DataComponents.WOLF_COLLAR, collar);
        entity.setCustomName(name.isBlank() ? null : Component.literal(name.strip()));
        entity.setCustomNameVisible(shown && !name.isBlank());
        size = kind.size * scale;
        body.size(kind.width * size, kind.height * size);
        AttributeInstance a = entity.getAttribute(Attributes.SCALE);
        // The dragon's renderer knows no scale.
        if (a != null && kind != PetKind.DRAGON) a.setBaseValue(size);
    }

    /** What's left for the one who draws it to scale. */
    public float drawn() {
        return kind == PetKind.DRAGON ? size : 1;
    }

    /** How far it's drawn below where it stands: somebody who sits has the legs straight ahead. */
    public float lower() {
        return kind == PetKind.MINI_YOU && body.sits() ? 0.56f * size : 0;
    }

    // ------------------------------------------------------------ every tick

    public void tick(PetBody.Owner owner, boolean dances) {
        body.tick(owner, this);
        if (body.gone()) return;
        if (glad > 0) glad--;
        if ((dances || glad > 0) && entity.tickCount % 9 == 0) body.hop();
        LivingEntity e = entity;
        e.tickCount++;
        Vec3 at = body.at(), before = body.before();
        e.setPos(at);
        e.xo = e.xOld = before.x;
        e.yo = e.yOld = before.y;
        e.zo = e.zOld = before.z;
        e.setDeltaMovement(body.speed());
        e.setOnGround(body.ground());
        e.yRotO = e.yBodyRotO = body.yawBefore();
        e.yBodyRot = body.yaw();
        e.setYRot(body.yaw());
        e.yHeadRotO = body.headBefore();
        e.yHeadRot = body.head();
        e.xRotO = body.pitchBefore();
        e.setXRot(body.pitch());
        // Short legs take more steps.
        e.walkAnimation.update((float) Math.min(body.moved() * 4 / Math.sqrt(size), 1), 0.4f, (e.isBaby() ? 2.4f : 1) / (float) Math.sqrt(size));
        pose(body.sits() && !dances, dances);
        if (puppet != null && puppet.tick(body.sits() && !dances, dances, glad > 0) && kind == PetKind.TUNG_TUNG_TUNG_SAHUR) {
            sound(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.7f, 0.95f);
            sound(SoundEvents.WOOD_HIT, 0.9f, 0.75f);
        }
        if (body.came()) puff();
    }

    /** What Minecraft works out in an animal's own tick, which a pet doesn't have. */
    private void pose(boolean sits, boolean dances) {
        boolean air = !body.ground();
        switch (entity) {
            case Cat c -> c.setInSittingPose(sits);
            case Wolf w -> w.setInSittingPose(sits);
            case Fox f -> f.setSitting(sits);
            case Panda p -> {
                p.sit(sits);
                PandaAccessor a = (PandaAccessor) p;
                float now = a.unity$sitting();
                a.unity$sat(now);
                a.unity$sitting(Math.clamp(now + (sits ? 0.15f : -0.19f), 0, 1));
            }
            case MiniYou y -> y.sits(sits);
            case Chicken c -> {
                c.oFlap = c.flap;
                c.oFlapSpeed = c.flapSpeed;
                c.flapSpeed = Math.clamp(c.flapSpeed + (air ? 4 : -1) * 0.3f, 0, 1);
                c.flap += air ? 2 : 0;
            }
            case Parrot p -> {
                p.oFlap = p.flap;
                p.oFlapSpeed = p.flapSpeed;
                p.flapSpeed = Math.clamp(p.flapSpeed + 1.2f, 0, 1);
                p.flap += 1.8f;
                p.setRecordPlayingNearby(p.blockPosition(), dances);
            }
            case PetKind.DancingAllay a -> a.dances(dances);
            case Axolotl a -> {
                boolean wet = water(body.at().add(0, 0.1, 0));
                a.playingDeadAnimator.tick(false);
                a.inWaterAnimator.tick(wet);
                a.onGroundAnimator.tick(!wet);
                a.movingAnimator.tick(a.walkAnimation.isMoving());
            }
            case Frog f -> {
                f.jumpAnimationState.animateWhen(air, f.tickCount);
                if (sits && f.tickCount % 130 == 0) f.croakAnimationState.start(f.tickCount);
                if (!sits || f.tickCount % 130 == 60) f.croakAnimationState.stop();
            }
            case CopperGolem g -> {
                // Turns its head once around, as it does in the world.
                if ((sits || dances) && g.tickCount % (dances ? 40 : 220) == 0) g.getIdleAnimationState().start(g.tickCount);
                if (!sits && !dances) g.getIdleAnimationState().stop();
            }
            // Holds out its flower.
            case IronGolem g -> g.offerFlower(sits || glad > 0);
            case EnderDragon d -> {
                d.oFlapTime = d.flapTime;
                d.flapTime += 0.085f + (float) Math.min(0.1, body.moved() * 0.25);
                // It faces the other way round from everything else.
                d.flightHistory.record(body.at().y, body.yaw() + 180);
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------ drawing the home-made ones

    /** Minecraft draws the shadow and the name. The rest of the pig it takes it for stays out of sight. */
    public void prepare(EntityRenderState drawn) {
        if (puppet == null || !(drawn instanceof LivingEntityRenderState s)) return;
        s.isInvisible = s.isInvisibleToPlayer = true;
        s.shadowRadius = kind.width * size * 0.6f;
        if (s.nameTag != null) s.nameTagAttachment = new Vec3(0, kind.height * size, 0);
    }

    public void submit(EntityRenderState drawn, float partial, PoseStack pose, SubmitNodeCollector out) {
        if (puppet != null && drawn instanceof LivingEntityRenderState s) puppet.submit(s, partial, pose, out);
    }

    // ------------------------------------------------------------ on demand

    /** Strokes it: hearts, a sound and a little jump. */
    public void stroke() {
        if (body.gone()) return;
        glad = 26;
        var random = entity.getRandom();
        for (int i = 0; i < 7; i++) level.addParticle(ParticleTypes.HEART, entity.getX() + (random.nextDouble() - 0.5) * 0.9, entity.getY() + kind.height * size * (0.6 + random.nextDouble() * 0.7), entity.getZ() + (random.nextDouble() - 0.5) * 0.9, 0, 0.02, 0);
        speak(0.8f);
    }

    public void speak(float volume) {
        if (kind == PetKind.TUNG_TUNG_TUNG_SAHUR) puppet.act();
        SoundEvent voice = kind.voice(entity);
        if (voice != null && !body.gone()) level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(), voice, SoundSource.NEUTRAL, volume * (kind == PetKind.DRAGON ? 0.35f : 1), kind.pitch() + (entity.getRandom().nextFloat() - 0.5f) * 0.15f, false);
    }

    private void sound(SoundEvent what, float volume, float pitch) {
        level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(), what, SoundSource.NEUTRAL, volume, pitch, false);
    }

    private void puff() {
        var random = entity.getRandom();
        for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.POOF, entity.getX() + (random.nextDouble() - 0.5) * 0.5, entity.getY() + random.nextDouble() * 0.5, entity.getZ() + (random.nextDouble() - 0.5) * 0.5, 0, 0.01, 0);
    }

    // ------------------------------------------------------------ the world around it

    @Override
    public Vec3 collide(AABB box, Vec3 move) {
        return Entity.collideBoundingBox(null, move, box, level, List.of());
    }

    @Override
    public boolean free(AABB box) {
        return !level.getBlockCollisions(null, box).iterator().hasNext();
    }

    @Override
    public boolean known(Vec3 at) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(at.x), SectionPos.blockToSectionCoord(at.z));
    }

    @Override
    public boolean water(Vec3 at) {
        return level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER);
    }
}

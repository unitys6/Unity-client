package unity.modules.exploration;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.ChunkPos;
import unity.UnityClient;
import unity.players.LocatorBar;
import unity.world.predictions.MobNumbers;
import unity.world.predictions.MobNumbers.Reach;
import unity.world.predictions.MobNumbers.Sign;

/** Hands {@link MobNumbers} what the server sends, for Player Finder: only what counts, and where you are. */
final class OldMobs {
    private final MobNumbers numbers = new MobNumbers();
    private boolean changed = true;
    /** Your own number. It stays the same through every dimension, and is a new one on every server. */
    private int own = -1;

    void world() {
        changed = true;
    }

    /** Where you are now. Always before what's told about that place. */
    private boolean here(Minecraft mc, long now) {
        if (mc.player == null || mc.getConnection() == null) return false;
        if (changed) {
            changed = false;
            if (own == mc.player.getId()) numbers.elsewhere();
            else numbers.reset(own = mc.player.getId(), now);
        }
        ChunkPos at = mc.player.chunkPosition();
        numbers.at(at.x, at.z, mc.getConnection().serverChunkRadius, now);
        return true;
    }

    void tick(Minecraft mc) {
        here(mc, System.currentTimeMillis());
    }

    void arrived(Minecraft mc, Entity e) {
        long now = System.currentTimeMillis();
        if (!here(mc, now)) return;
        // Everything has a number that tells how far the server has counted, but not everything stays where it was made.
        if (!counts(e)) numbers.number(e.getId(), now);
        else numbers.add(e.getId(), e.chunkPosition().x, e.chunkPosition().z, !(e instanceof HangingEntity), e instanceof Animal || e instanceof HangingEntity, now);
    }

    /** What was there before you says something about its chunk only if it can't have come along with somebody, from far off or out of a plugin. */
    private static boolean counts(Entity e) {
        if (e instanceof HangingEntity || e instanceof ItemEntity) return true;
        if (e instanceof AbstractMinecart cart) return cart.getType() != EntityType.MINECART;
        return e instanceof Mob && !(e instanceof Ghast || e instanceof FlyingAnimal || e instanceof AmbientCreature || e instanceof Allay || e instanceof HappyGhast || e instanceof Phantom || e instanceof Vex || e instanceof EnderDragon || e instanceof WanderingTrader);
    }

    /** Pets, led and ridden animals came along with somebody. That's only known a moment after they turn up. */
    private static boolean brought(Entity e) {
        return e instanceof TamableAnimal t && t.isTame() || e instanceof AbstractHorse h && h.isTamed() || e instanceof Leashable l && l.isLeashed() || e instanceof LivingEntity && e.isVehicle() || e.isPassenger() || e.hasCustomName();
    }

    /** Where somebody can be who keeps chunks loaded and whom nobody has seen, the surest first. */
    List<Reach> find(Minecraft mc, List<LocatorBar.Located> located) {
        long now = System.currentTimeMillis();
        for (Sign s : numbers.signs(now)) {
            Entity e = mc.level.getEntity(s.id());
            if (e != null && brought(e)) numbers.forget(s.id());
        }
        List<int[]> known = new ArrayList<>();
        for (AbstractClientPlayer p : mc.level.players()) if (p != mc.player) known.add(new int[] {p.chunkPosition().x, p.chunkPosition().z});
        for (LocatorBar.Located l : located) if (l.known()) known.add(new int[] {(int) Math.floor(l.x() / 16), (int) Math.floor(l.z() / 16)});
        return numbers.find(known, now);
    }

    @Override
    public String toString() {
        long now = System.currentTimeMillis();
        return numbers + ", without anybody known " + numbers.find(List.of(), now) + ", before you: " + numbers.signs(now).stream().map(s -> s.cx() + " " + s.cz() + (Double.isNaN(s.seconds()) ? "" : " " + Math.round(s.seconds()) + " s")).toList();
    }

    void clear() {
        numbers.reset(-1, System.currentTimeMillis());
        changed = true;
        own = -1;
    }
}

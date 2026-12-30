package unity.utils;

import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.setting.ColorSetting;
import unity.setting.MultiSetting;

/** Sorting entities into the kinds that filters offer. */
public final class Entities {
    public static final String PLAYERS = "Players", FRIENDS = "Friends", HOSTILE = "Hostile", ANIMALS = "Animals", ITEMS = "Items", OTHER = "Other";
    public static final List<String> KINDS = List.of(PLAYERS, FRIENDS, HOSTILE, ANIMALS, ITEMS, OTHER);

    private Entities() {}

    public static MultiSetting filter(String... chosen) {
        return new MultiSetting("Entities", "Which kinds of entity to include.", KINDS, Set.of(chosen));
    }

    public static String kind(Entity e) {
        if (e instanceof Player) return UnityClient.get().players.friend(e.getUUID()) ? FRIENDS : PLAYERS;
        if (e instanceof Enemy) return HOSTILE;
        if (e instanceof ItemEntity) return ITEMS;
        if (e instanceof LivingEntity && !(e instanceof ArmorStand) && e.getType().getCategory() != MobCategory.MISC) return ANIMALS;
        return OTHER;
    }

    /** Whether a filter and a distance let an entity through. Never the player or the camera. */
    public static boolean shown(Entity e, MultiSetting filter, double distance) {
        Minecraft mc = UnityClient.mc();
        if (e == mc.player || e == mc.getCameraEntity() || !e.isAlive()) return false;
        return filter.has(kind(e)) && e.distanceToSqr(mc.player) <= distance * distance;
    }

    /** The usual colour for an entity's kind; {@code players} is for players without one of their own. */
    public static int color(Entity e, ColorSetting players) {
        if (e instanceof Player) {
            var record = UnityClient.get().players.get(e.getUUID());
            if (record != null && record.color != 0) return record.color;
        }
        return switch (kind(e)) {
            case PLAYERS -> players.argb();
            case FRIENDS -> 0xFF5DE8D4;
            case HOSTILE -> 0xFFF2555A;
            case ANIMALS -> 0xFF3DD68C;
            case ITEMS -> 0xFFF5B83D;
            default -> 0xFFB9C4D9;
        };
    }

    /** The hitbox where the entity is drawn this frame. */
    public static AABB box(Entity e, float partial) {
        Vec3 at = e.getPosition(partial);
        return e.getBoundingBox().move(at.x - e.getX(), at.y - e.getY(), at.z - e.getZ());
    }
}

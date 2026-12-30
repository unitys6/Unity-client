package unity.modules.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.players.Vital;
import unity.rendering.Canvas;
import unity.rendering.Projector;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.utils.Entities;

@ModuleInfo(id = "name-tags", name = "NameTags", category = Category.RENDER, icon = "tag", description = "Clear name labels with health, distance and equipment, readable at any range.")
public final class NameTags extends Module {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};

    private final MultiSetting entities = add(Entities.filter(Entities.PLAYERS, Entities.FRIENDS));
    private final NumberSetting scale = add(new NumberSetting("Scale", "Size of the labels.", 1, 0.5, 3, 0.1, "x"));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away to label.", 128, 8, 512, 8, " m"));
    private final ColorSetting color = add(new ColorSetting("Text colour", "Names of players without a colour of their own.", 0xFFF1F5FC));
    private final NumberSetting background = add(new NumberSetting("Background opacity", "Of the panel behind the name.", 75, 0, 100, 5, "%"));
    private final BoolSetting health = add(new BoolSetting("Health", "A bar and the number, as far as the server shares it.", true));
    private final BoolSetting range = add(new BoolSetting("Distance label", "How far away they are.", true));
    private final BoolSetting items = add(new BoolSetting("Equipment", "Held items and armour of players.", true));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Also labels entities behind blocks.", true));
    private final List<Entity> shown = new ArrayList<>();
    private final float[] point = new float[3];

    public NameTags() {
        on(Events.HudRender.class, e -> {
            shown.clear();
            for (Entity entity : mc.level.entitiesForRendering()) if (replaces(entity) && (walls.get() || mc.player.hasLineOfSight(entity))) shown.add(entity);
            // Nearest last, so it's on top.
            shown.sort(Comparator.comparingDouble(entity -> -entity.distanceToSqr(mc.player)));
            for (Entity entity : shown) label(e.canvas(), entity, e.delta().getGameTimeDeltaPartialTick(true));
        });
    }

    /** Whether this module labels the entity, so Minecraft's own label should be hidden. */
    public boolean replaces(Entity entity) {
        // Somebody who isn't in the world, such as a pet, gets no label from here.
        return isEnabled() && mc.player != null && mc.level.getEntity(entity.getId()) == entity && Entities.shown(entity, entities, distance.get()) && !entity.isInvisibleTo(mc.player)
            && (entity instanceof LivingEntity || entity instanceof ItemEntity || entity.hasCustomName());
    }

    private void label(Canvas c, Entity entity, float partial) {
        Vec3 at = entity.getPosition(partial);
        if (!Projector.project(at.x, at.y + entity.getBbHeight() + 0.35, at.z, c.scale(), point)) return;
        String name = entity instanceof ItemEntity item ? (item.getItem().getCount() > 1 ? item.getItem().getCount() + " " : "") + item.getItem().getHoverName().getString() : entity.getDisplayName().getString();
        float far = (float) Math.min(1, entity.distanceTo(mc.player) / 90);
        c.push(point[0], point[1], scale.f() * (1.05f - 0.35f * far));
        String metres = range.get() ? Math.round(entity.distanceTo(mc.player)) + " m" : null;
        boolean alive = health.get() && entity instanceof LivingEntity;
        float hp = alive ? ((LivingEntity) entity).getHealth() + ((LivingEntity) entity).getAbsorptionAmount() : 0, max = alive ? ((LivingEntity) entity).getMaxHealth() : 1;
        String hearts = alive ? String.valueOf(Math.round(hp)) : null;
        if (alive && entity instanceof Player p && p != mc.player) {
            Vital.Reading life = Vital.of(p);
            hp = life.points() + life.gold();
            max = life.most();
            hearts = life.text();
        }
        float nameW = c.width(Face.SEMIBOLD, 8.5f, name), w = nameW + 10;
        if (hearts != null) w += c.width(Face.MONO, 7.5f, hearts) + 5;
        if (metres != null) w += c.width(Face.REGULAR, 7, metres) + 5;
        float h = alive ? 16 : 13, x = -w / 2, y = -h;
        c.rect(x, y, w, h, 3, Theme.alpha(Theme.background(), Math.round(background.f() * 2.55f)));
        int nameColor = entity instanceof Player ? Entities.color(entity, color) : color.argb();
        float px = x + 5, mid = y + 6.5f;
        px += c.textMid(Face.SEMIBOLD, 8.5f, name, px, mid, nameColor) + 5;
        float share = Math.max(0, Math.min(1, hp / max));
        int life = share > 0.5f ? Theme.mix(0xFFF5B83D, 0xFF3DD68C, share * 2 - 1) : Theme.mix(0xFFF2555A, 0xFFF5B83D, share * 2);
        if (hearts != null) px += c.textMid(Face.MONO, 7.5f, hearts, px, mid, life) + 5;
        if (metres != null) c.textMid(Face.REGULAR, 7, metres, px, mid, Theme.text2());
        if (alive) {
            c.rect(x + 4, y + h - 3.5f, w - 8, 1.5f, 0.75f, 0x50FFFFFF);
            c.rect(x + 4, y + h - 3.5f, (w - 8) * share, 1.5f, 0.75f, life);
        }
        if (items.get() && entity instanceof Player player) equipment(c, player, y - 13);
        c.pop();
    }

    private static void equipment(Canvas c, Player player, float y) {
        int n = 0;
        for (EquipmentSlot slot : SLOTS) if (!player.getItemBySlot(slot).isEmpty()) n++;
        float x = -n * 12 / 2f;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            c.item(stack, x, y, 11, true);
            x += 12;
        }
    }
}

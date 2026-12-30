package unity.modules.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.WindChargeItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.rendering.WorldShapes;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.utils.Flight;

@ModuleInfo(id = "trajectories", name = "Trajectories", category = Category.RENDER, icon = "chart-spline", since = "1.9", description = "Shows where a pearl, arrow or potion will land before you let it go, and where pearls in the air are heading.")
public final class Trajectories extends Module {
    private static final String PEARLS = "Ender pearls", BOWS = "Bows and crossbows", TRIDENTS = "Tridents", POTIONS = "Potions and bottles", SMALL = "Snowballs and eggs", WIND = "Wind charges";
    private static final int LONGEST = 300;

    private final MultiSetting show = add(new MultiSetting("Show for", "What you hold. Bows and tridents once you've drawn them, crossbows once they're loaded.", List.of(PEARLS, BOWS, TRIDENTS, POTIONS, SMALL, WIND), Set.of(PEARLS, BOWS, TRIDENTS, POTIONS, SMALL, WIND)));
    private final BoolSetting flying = add(new BoolSetting("Pearls in the air", "Also where pearls that were thrown will land, yours and everybody's.", true));
    private final ColorSetting color = add(ColorSetting.accent("Colour", "Of the line and the landing spot.", 0xFF));
    private final ColorSetting target = add(new ColorSetting("Colour on a target", "When it will hit a player or a mob.", 0xFFFF4358));
    private final NumberSetting width = add(new NumberSetting("Thickness", "Of the line.", 2, 0.5, 6, 0.5, ""));
    private final BoolSetting time = add(new BoolSetting("Time and distance", "Beside the landing spot.", true));

    /** @param mark whether its landing gets a label, with several arrows only the middle one */
    private record Shown(Flight.Path path, boolean yours, boolean mark) {}

    private final List<Shown> shown = new ArrayList<>();

    public Trajectories() {
        on(Events.WorldRender.class, e -> {
            shown.clear();
            if (mc.options.hideGui) return;
            mine(e.partialTick());
            if (flying.get()) for (Entity entity : mc.level.entitiesForRendering()) if (entity instanceof ThrownEnderpearl pearl) {
                // From where it is on the screen, which is up to a tick behind.
                Flight.Path path = Flight.of(Flight.Kind.THROWN, pearl.position(), pearl.getDeltaMovement(), LONGEST, around(pearl, pearl.tickCount));
                path.points().set(0, pearl.getPosition(e.partialTick()));
                shown.add(new Shown(path, pearl.getOwner() == mc.player, true));
            }
            for (Shown s : shown) draw(e.canvas(), s);
        });
        on(Events.HudRender.class, e -> {
            if (!time.get()) return;
            int i = 0;
            for (Shown s : shown) {
                if (!s.mark || s.path.end() == null) continue;
                Vec3 at = s.path.last();
                e.labels().add("trajectory/" + i++, at.x, at.y + 0.35, at.z, String.format(java.util.Locale.ROOT, "%.1f s", s.path.ticks() / 20.0), "", paint(s), WorldLabels.Mark.DOT, 0.85f);
            }
        });
    }

    /** What you're about to throw, from either hand. */
    private void mine(float delta) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = mc.player.getItemInHand(hand);
            List<Flight.Path> paths = aimed(stack, hand, delta);
            if (paths.isEmpty()) continue;
            for (int i = 0; i < paths.size(); i++) shown.add(new Shown(paths.get(i), true, i == 0));
            // Minecraft uses the main hand first, too.
            return;
        }
    }

    /** Where what's in a hand would go right now, the middle one first. */
    public List<Flight.Path> aimed(ItemStack stack, InteractionHand hand, float delta) {
        var item = stack.getItem();
        boolean using = mc.player.isUsingItem() && mc.player.getUsedItemHand() == hand;
        if (item instanceof EnderpearlItem && show.has(PEARLS)) return thrown(Flight.Kind.THROWN, 0, EnderpearlItem.PROJECTILE_SHOOT_POWER, delta);
        if ((item instanceof SnowballItem || item instanceof EggItem) && show.has(SMALL)) return thrown(Flight.Kind.THROWN, 0, SnowballItem.PROJECTILE_SHOOT_POWER, delta);
        if (item instanceof ThrowablePotionItem && show.has(POTIONS)) return thrown(Flight.Kind.POTION, -20, ThrowablePotionItem.PROJECTILE_SHOOT_POWER, delta);
        if (item instanceof ExperienceBottleItem && show.has(POTIONS)) return thrown(Flight.Kind.BOTTLE, -20, 0.7f, delta);
        if (item instanceof WindChargeItem && show.has(WIND)) return List.of(fly(Flight.Kind.WIND, mc.player.getEyePosition(delta), look(0, WindChargeItem.PROJECTILE_SHOOT_POWER, delta), delta));
        if (item instanceof BowItem && show.has(BOWS) && using && !mc.player.getProjectile(stack).isEmpty()) {
            float power = BowItem.getPowerForTime(mc.player.getTicksUsingItem());
            return power < 0.1f ? List.of() : thrown(Flight.Kind.ARROW, 0, power * 3, delta);
        }
        // Riptide throws you instead.
        if (item instanceof TridentItem && show.has(TRIDENTS) && using && mc.player.getTicksUsingItem() >= TridentItem.THROW_THRESHOLD_TIME && EnchantmentHelper.getTridentSpinAttackStrength(stack, mc.player) == 0) return thrown(Flight.Kind.TRIDENT, 0, TridentItem.PROJECTILE_SHOOT_POWER, delta);
        if (item instanceof CrossbowItem && show.has(BOWS)) return crossbow(stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY), delta);
        return List.of();
    }

    private List<Flight.Path> thrown(Flight.Kind kind, float lift, double speed, float delta) {
        return List.of(fly(kind, hand(delta), look(lift, speed, delta), delta));
    }

    private Vec3 hand(float delta) {
        return mc.player.getEyePosition(delta).add(0, -0.1, 0);
    }

    /** The direction and the speed, with your own movement on top as in the game. */
    private Vec3 look(float lift, double speed, float delta) {
        Vec3 moved = new Vec3(mc.player.getX() - mc.player.xo, mc.player.onGround() ? 0 : mc.player.getY() - mc.player.yo, mc.player.getZ() - mc.player.zo);
        return Flight.aim(mc.player.getViewXRot(delta), mc.player.getViewYRot(delta), lift, speed).add(moved);
    }

    private List<Flight.Path> crossbow(ChargedProjectiles loaded, float delta) {
        // A rocket goes straight on until it bursts.
        if (loaded.isEmpty() || loaded.contains(Items.FIREWORK_ROCKET)) return List.of();
        List<Flight.Path> out = new ArrayList<>();
        Vec3 up = mc.player.getUpVector(delta), ahead = mc.player.getViewVector(delta);
        for (int i = 0, n = loaded.getItems().size(); i < n; i++) {
            // With Multishot, the others go ten degrees to either side. Your movement doesn't count with a crossbow.
            float turn = (i + 1) / 2 * (i % 2 == 0 ? -10f : 10f);
            Vector3f way = ahead.toVector3f().rotate(new Quaternionf().setAngleAxis(turn * Math.PI / 180, up.x, up.y, up.z));
            out.add(fly(Flight.Kind.ARROW, hand(delta), new Vec3(way).normalize().scale(3.15), delta));
        }
        return out;
    }

    private Flight.Path fly(Flight.Kind kind, Vec3 from, Vec3 speed, float delta) {
        return Flight.of(kind, from, speed, LONGEST, around(mc.player, 0));
    }

    /** @param flown how many ticks it has been in the air already, which makes it easier to hit somebody */
    private Flight.Surroundings around(Entity by, int flown) {
        return new Flight.Surroundings() {
            @Override
            public boolean water(Vec3 at) {
                BlockPos p = BlockPos.containing(at);
                FluidState fluid = mc.level.getFluidState(p);
                return fluid.is(FluidTags.WATER) && at.y < p.getY() + fluid.getHeight(mc.level, p);
            }

            @Override
            public HitResult hit(Vec3 from, Vec3 to, int tick) {
                BlockHitResult block = mc.level.clipIncludingBorder(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by));
                boolean stops = block.getType() != HitResult.Type.MISS;
                Vec3 end = stops ? block.getLocation() : to;
                // In its first ticks something thrown only hits what it goes right through.
                float margin = Math.max(0, Math.min(0.3f, (flown + tick - 2) / 20f));
                EntityHitResult entity = ProjectileUtil.getEntityHitResult(mc.level, by, from, end, new AABB(from, end).inflate(1), e -> e != mc.player && e.canBeHitByProjectile() && !(e instanceof Projectile) && !e.isPassengerOfSameVehicle(by), margin);
                return entity != null ? entity : stops ? block : null;
            }
        };
    }

    private int paint(Shown s) {
        return s.path.end() instanceof EntityHitResult ? target.argb() : s.yours ? color.argb() : Theme.mix(color.argb(), 0xFFFFFFFF, 0.45f);
    }

    private void draw(WorldCanvas c, Shown s) {
        List<Vec3> points = s.path.points();
        int paint = paint(s);
        // Your own starts at the hand that throws, not between your eyes where it would hide what you aim at.
        Vec3 aside = Vec3.ZERO;
        if (s.yours && points.getFirst().distanceToSqr(c.camera()) < 4) {
            Vector3f left = c.left(), up = c.up();
            aside = new Vec3(-left.x * 0.28 - up.x * 0.2, -left.y * 0.28 - up.y * 0.2, -left.z * 0.28 - up.z * 0.2);
        }
        c.throughWalls(false);
        double gone = 0;
        for (int i = 1; i < points.size(); i++) {
            Vec3 a = points.get(i - 1), b = points.get(i);
            double length = a.distanceTo(b), next = gone + length;
            Vec3 from = a.add(aside.scale(near(gone))), to = b.add(aside.scale(near(next)));
            c.line(from.x, from.y, from.z, to.x, to.y, to.z, width.f(), Theme.fade(paint, seen(gone)), Theme.fade(paint, seen(next)));
            gone = next;
        }
        if (s.path.end() instanceof BlockHitResult hit) {
            Vec3 at = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.012));
            WorldShapes.Plane plane = WorldShapes.Plane.face(at, hit.getDirection());
            WorldShapes.disc(c, plane, 0, 0.34, Theme.fade(paint, 0.30f), Theme.fade(paint, 0.05f));
            WorldShapes.ring(c, plane, 0.34, 0.035, paint);
            WorldShapes.ring(c, plane, 0.07, 0.03, paint);
        } else if (s.path.end() instanceof EntityHitResult hit) c.corners(hit.getEntity().getBoundingBox().inflate(0.06), 0.28f, 2, paint);
    }

    /** How much of the hand's place is left after so many metres. */
    private static double near(double metres) {
        return Math.max(0, 1 - metres / 5);
    }

    /** Fades in, so that nothing covers the middle of the screen. */
    private static float seen(double metres) {
        return (float) Math.min(1, 0.1 + metres / 6);
    }

    @Override
    protected void onDisable() {
        shown.clear();
    }

    /** What's being shown right now, for tests: where each lands. */
    public List<Flight.Path> paths() {
        return shown.stream().map(Shown::path).toList();
    }
}

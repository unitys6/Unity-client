package unity.modules.render;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldShapes;
import unity.rendering.effects.Bursts;
import unity.rendering.effects.Ribbon;
import unity.rendering.items.Sprite;
import unity.rendering.items.Tone;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** Ender pearls in other colours, in your hand and in the air. They fly and land as always. */
@ModuleInfo(id = "custom-pearls", name = "Custom Pearls", category = Category.RENDER, icon = "orbit", since = "2.1", description = "Ender pearls in a style of your choice, that shine as they fly and burst into light where they land.")
public final class CustomPearls extends Module {
    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("item/ender_pearl");
    private final ModeSetting<Tone> style = add(new ModeSetting<>("Style", "Its colours, and what flies out where it lands.", Tone.VOID));
    private final BoolSetting others = add(new BoolSetting("Others too", "Also pearls that other players hold or have thrown.", true));
    private final BoolSetting shines = add(new BoolSetting("Shines", "As bright in the dark as by day.", true));
    private final NumberSetting glow = add(new NumberSetting("Glow", "Light around it while it flies.", 60, 0, 100, 5, "%"));
    private final BoolSetting trail = add(new BoolSetting("Trail", "A ribbon of light behind it.", true));
    private final BoolSetting land = add(new BoolSetting("Landing", "A burst of light where it comes down.", true));
    private final Bursts bursts = new Bursts();
    private final Map<Integer, Ribbon> ribbons = new HashMap<>();

    public CustomPearls() {
        on(Events.EntityRemoved.class, e -> {
            // One that only left your view didn't land. Those that did are gone from close by.
            if (!land.get() || !(e.entity() instanceof ThrownEnderpearl pearl) || !shown(pearl) || pearl.distanceTo(mc.player) > 80 || pearl.getDeltaMovement().lengthSqr() < 0.01) return;
            bursts.add(pearl.position(), style.get(), 0.6, 18, 1.1);
        });
        on(Events.WorldChange.class, e -> {
            bursts.clear();
            ribbons.clear();
        });
        on(Events.WorldRender.class, e -> {
            if (glow.get() > 0 || trail.get()) {
                e.canvas().throughWalls(false);
                for (Entity entity : mc.level.entitiesForRendering()) {
                    if (!(entity instanceof ThrownEnderpearl pearl) || !shown(pearl)) continue;
                    Vec3 at = pearl.getPosition(e.partialTick());
                    if (trail.get()) ribbons.computeIfAbsent(pearl.getId(), k -> new Ribbon()).add(at.add(0, 0.14, 0));
                    if (glow.get() > 0) WorldShapes.glow(e.canvas(), at.x, at.y + 0.14, at.z, 0.75, Theme.fade(style.get().light, glow.f() / 100));
                }
            }
            // What a pearl has drawn fades by itself, also when it has landed.
            ribbons.values().removeIf(r -> !r.draw(e.canvas(), style.get().light, 0.13));
            bursts.draw(e.canvas());
        });
    }

    private boolean shown(ThrownEnderpearl pearl) {
        return mc.player != null && (others.get() || pearl.getOwner() == mc.player);
    }

    /** After Minecraft has set up the item. */
    public void restyle(ItemStackRenderState state, ItemStack stack, ItemOwner owner) {
        if (!isEnabled() || !stack.is(Items.ENDER_PEARL)) return;
        if (!others.get() && owner != null) {
            if (owner.asLivingEntity() instanceof AbstractClientPlayer holder && holder != mc.player) return;
            if (owner instanceof ThrownEnderpearl pearl && !shown(pearl)) return;
        }
        Sprite.restyle(state, TEXTURE, style.get(), shines.get());
    }

    /** Ribbons still to be seen. */
    public int ribbons() {
        return ribbons.size();
    }

    /** Landings still to be seen. */
    public int count() {
        return bursts.count();
    }

    @Override
    protected void onDisable() {
        bursts.clear();
        ribbons.clear();
    }
}

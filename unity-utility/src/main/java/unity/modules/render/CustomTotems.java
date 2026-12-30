package unity.modules.render;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.effects.Bursts;
import unity.rendering.items.Sprite;
import unity.rendering.items.Tone;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** Totems in other colours, and light to match when one goes off. The totem itself stays what it is. */
@ModuleInfo(id = "custom-totems", name = "Custom Totems", category = Category.RENDER, icon = "star", since = "2.1", description = "Totems of undying in a style of your choice, with matching light when one pops.")
public final class CustomTotems extends Module {
    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("item/totem_of_undying");
    private final ModeSetting<Tone> style = add(new ModeSetting<>("Style", "Its colours, and what flies out of it.", Tone.FROST));
    private final BoolSetting item = add(new BoolSetting("Item", "Totems look like it in your hand, in the inventory and when one saves you. Totem Skin comes first if that's on.", true));
    private final BoolSetting others = add(new BoolSetting("Others too", "Also those that other players hold.", true));
    private final BoolSetting shines = add(new BoolSetting("Shines", "As bright in the dark as by day.", true));
    private final BoolSetting pop = add(new BoolSetting("Pop effect", "Rings and sparks around whoever used one.", true));
    private final BoolSetting usual = add(new BoolSetting("Minecraft's particles", "In the colours of the style. Off: none at all.", true));
    private final NumberSetting sparks = add(new NumberSetting("Sparks", "How many fly out.", 46, 0, 120, 2, ""));
    private final NumberSetting size = add(new NumberSetting("Size", "Of the pop effect.", 100, 40, 250, 10, "%"));
    private final NumberSetting seconds = add(new NumberSetting("Duration", "Until it's gone.", 1.8, 0.5, 5, 0.1, " s"));
    private final Bursts bursts = new Bursts();

    public CustomTotems() {
        on(Events.PacketIn.class, e -> {
            if (e.packet() instanceof ClientboundEntityEventPacket p && p.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) mc.execute(() -> {
                if (isEnabled() && mc.level != null && p.getEntity(mc.level) instanceof Entity who) popped(who);
            });
        });
        on(Events.WorldChange.class, e -> bursts.clear());
        on(Events.WorldRender.class, e -> bursts.draw(e.canvas()));
    }

    private void popped(Entity who) {
        if (pop.get()) bursts.add(who.position().add(0, who.getBbHeight() * 0.5, 0), style.get(), size.get() / 100, sparks.i(), seconds.get());
    }

    /** After Minecraft has set up the item. */
    public void restyle(ItemStackRenderState state, ItemStack stack, ItemOwner owner) {
        if (!isEnabled() || !item.get() || !stack.is(Items.TOTEM_OF_UNDYING)) return;
        if (!others.get() && owner != null && owner.asLivingEntity() instanceof AbstractClientPlayer holder && holder != mc.player) return;
        Sprite.restyle(state, TEXTURE, style.get(), shines.get());
    }

    /** The colour for one of Minecraft's particles as 0xRRGGBB, or -1 for its own. */
    public int particle(double random) {
        return isEnabled() ? style.get().at(0.45 + 0.55 * random) : -1;
    }

    public boolean noParticles() {
        return isEnabled() && !usual.get();
    }

    /** Pops still to be seen. */
    public int count() {
        return bursts.count();
    }

    @Override
    protected void onDisable() {
        bursts.clear();
    }
}

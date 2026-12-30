package unity.modules.render;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelType;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.GlassLook;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "glass-skin", name = "Glass Skin", category = Category.RENDER, icon = "person-standing", since = "2.1", description = "You and your armour made of clear glass with shining edges. Only you see it.")
public final class GlassSkin extends Module {
    private final ColorSetting tint = add(new ColorSetting("Glass", "Its colour.", 0xFFCFE6FF));
    private final NumberSetting clear = add(new NumberSetting("Clearness", "How well you see through it.", 85, 0, 100, 5, "%"));
    private final NumberSetting shine = add(new NumberSetting("Shine", "Of its edges and the light on it.", 80, 0, 100, 5, "%"));
    private final BoolSetting armor = add(new BoolSetting("Armour too", "Otherwise your armour stays what it is.", true));
    private final BoolSetting hands = add(new BoolSetting("Hands too", "In first person as well.", true));
    private final BoolSetting others = add(new BoolSetting("Others too", "Every other player, on your screen.", false));

    /** Once Minecraft knows how a player is going to look. */
    public void wear(Entity who, AvatarRenderState state) {
        if (!isEnabled() || state.skin == null || !(who instanceof AbstractClientPlayer) || who != mc.player && !others.get()) return;
        state.skin = GlassLook.of(state.skin, rgb(), clear.i(), shine.i());
    }

    /** What your arm in first person looks like. */
    public Identifier arm(Identifier own) {
        if (!isEnabled() || !hands.get() || mc.player == null) return own;
        return GlassLook.skin(mc.player.getSkin().model() == PlayerModelType.SLIM, rgb(), clear.i(), shine.i());
    }

    /** Glass in the place of a piece of armour, or null to leave it. */
    public Identifier armor(Object state, Identifier own) {
        if (!isEnabled() || !armor.get() || !(state instanceof AvatarRenderState figure) || !GlassLook.is(figure.skin)) return null;
        return GlassLook.armor(own, rgb(), clear.i(), shine.i());
    }

    private int rgb() {
        return tint.argb() & 0xFFFFFF;
    }
}

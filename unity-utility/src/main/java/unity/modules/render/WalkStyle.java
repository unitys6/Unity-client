package unity.modules.render;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.moves.Figure;
import unity.players.moves.Gait;
import unity.players.moves.Posture;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "walk-style", name = "Walk Style", category = Category.RENDER, icon = "footprints", since = "2.0", description = "Your figure runs like a ninja, waddles like a penguin or moonwalks when you look at yourself from outside. Only on your screen: you're just as fast, and others see you walk as usual.")
public final class WalkStyle extends Module {
    private final ModeSetting<Gait> walk = add(new ModeSetting<>("Walking", "How it walks.", Gait.SWAGGER));
    private final BoolSetting other = add(new BoolSetting("Another one to sprint", "Sprinting looks different from walking.", true));
    private final ModeSetting<Gait> sprint = add(Setting.when(other::get, new ModeSetting<>("Sprinting", "How it runs.", Gait.NINJA)));
    private final NumberSetting much = add(new NumberSetting("How much", "Less keeps more of how Minecraft walks.", 100, 20, 100, 5, "%"));
    /** From 0 for walking to 1 for sprinting, so one goes over into the other. */
    private float sprinting;
    private long last;

    /** How it walks in this frame, or null. */
    public Figure.Layer layer(AvatarRenderState state) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        if (!isEnabled() || state.isCrouching || state.isSpectator) return null;
        sprinting = Math.clamp(sprinting + (mc.player.isSprinting() ? dt : -dt) * 5, 0, 1);
        // Falls back to standing as Minecraft's own steps do.
        float share = Math.min(1, state.walkAnimationSpeed / 0.45f) * much.f() / 100;
        if (share < 0.01f) return null;
        float phase = state.walkAnimationPos * 0.6662f + (float) Math.PI / 2, pitch = (float) Math.toRadians(state.xRot), yaw = (float) Math.toRadians(state.yRot);
        Gait run = other.get() ? sprint.get() : walk.get(), way = sprinting < 0.5f ? walk.get() : run;
        // From one way to the other through how Minecraft walks: halfway between two postures looks like neither.
        float change = walk.get() == run ? 1 : Math.abs(sprinting * 2 - 1);
        if (way == Gait.USUAL) return null;
        return new Figure.Layer(way.pose(phase, pitch, yaw, new Posture()), share * change, false);
    }
}

package unity.modules.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.Keybind;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.pets.Companion;
import unity.pets.PetBody;
import unity.pets.PetKind;
import unity.players.moves.Emote;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.KeySetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;

@ModuleInfo(id = "pet", name = "Pet", category = Category.RENDER, icon = "cat", since = "2.0", description = "Somebody who follows you around: a cat, a tiny dragon, a small you, Tung Tung Tung Sahur… It walks or flies beside you, sits down when you stand still and likes to be stroked. Only on your screen: it isn't in the world, so nobody can hit it and the server doesn't know about it.")
public final class Pet extends Module {
    private static final String USUAL = "usual";

    private final ModeSetting<PetKind> kind = add(new ModeSetting<>("Kind", "The last seven fly.", PetKind.CAT));
    private final ChoiceSetting look = add(Setting.when(() -> kind.get().varied(), new ChoiceSetting("Look", "Its coat, colour or character.", USUAL, this::looks)));
    private final ModeSetting<DyeColor> collar = add(Setting.when(() -> kind.get().collar(), new ModeSetting<>("Collar", "The colour of its collar.", DyeColor.BLUE)));
    private final TextSetting name = add(new TextSetting("Name", "What it's called.", "", 32));
    private final BoolSetting shown = add(Setting.when(() -> !name.get().isBlank(), new BoolSetting("Name above it", "The way Minecraft shows names.", true)));
    private final NumberSetting size = add(new NumberSetting("Size", "How large it is.", 100, 50, 250, 5, "%"));
    private final BoolSetting talks = add(new BoolSetting("Speaks by itself", "A quiet sound of its own every now and then.", false));

    private Companion pet;
    private EntityRenderState drawn;
    private float partial;
    private int quiet = 400;

    public Pet() {
        add(new KeySetting("Stroke", "Strokes it, or calls it if it isn't beside you.", Keybind.NONE, this::stroke));
        on(Events.Tick.class, e -> tick());
        on(Events.WorldChange.class, e -> leave());
    }

    private List<String> looks() {
        List<String> all = new ArrayList<>(List.of(USUAL));
        for (String look : kind.get().looks()) all.add(look.replace('_', ' '));
        return all;
    }

    @Override
    protected void onDisable() {
        leave();
    }

    private void leave() {
        pet = null;
        drawn = null;
    }

    private PetBody.Owner owner() {
        var p = mc.player;
        return new PetBody.Owner(p.position(), p.yBodyRot, Math.hypot(p.getX() - p.xo, p.getZ() - p.zo), p.onGround() || p.isPassenger() || p.isInWater() || p.onClimbable());
    }

    private void tick() {
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        if (pet == null || pet.kind != kind.get() || pet.level != mc.level) {
            pet = Companion.of(kind.get(), mc.level);
            if (pet == null) return;
        }
        pet.dress(look.get().replace(' ', '_'), collar.get(), name.get(), shown.get(), size.f() / 100);
        var emote = UnityClient.get().modules.get(Emotes.class).playing();
        pet.tick(owner(), emote == Emote.DANCE || emote == Emote.FLOSS);
        if (talks.get() && --quiet <= 0) {
            pet.speak(0.35f);
            quiet = 500 + pet.entity.getRandom().nextInt(900);
        }
    }

    public Companion companion() {
        return pet;
    }

    public void stroke() {
        if (pet == null || mc.player == null) return;
        if (pet.body.gone() || pet.body.at().distanceTo(mc.player.position()) > 6) pet.body.come(owner(), pet);
        pet.stroke();
    }

    // ------------------------------------------------------------ drawing

    /** What it looks like in this frame. It's worked out along with the animals of the world. */
    public void extract(float partial) {
        drawn = null;
        if (!isEnabled() || pet == null || pet.body.gone() || pet.level != mc.level) return;
        try {
            drawn = mc.getEntityRenderDispatcher().extractEntity(pet.entity, partial);
            drawn.outlineColor = 0;
            pet.prepare(drawn);
            this.partial = partial;
        } catch (RuntimeException error) {
            // Another mod's animals can be drawn in ways that don't suit one outside of the world. That's no reason to stop the game.
            drawn = null;
            fail(error);
        }
    }

    public void submit(PoseStack pose, CameraRenderState camera, SubmitNodeCollector out) {
        if (drawn == null) return;
        Vec3 eye = camera.pos;
        pose.pushPose();
        pose.translate(drawn.x - eye.x, drawn.y - eye.y - pet.lower(), drawn.z - eye.z);
        pose.scale(pet.drawn(), pet.drawn(), pet.drawn());
        mc.getEntityRenderDispatcher().submit(drawn, camera, 0, 0, 0, pose, out);
        pet.submit(drawn, partial, pose, out);
        pose.popPose();
    }
}

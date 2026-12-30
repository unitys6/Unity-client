package unity.modules.render;

import net.minecraft.client.CameraType;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.core.Keybind;
import unity.events.Events;
import unity.gui.wheel.EmoteWheel;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.moves.Emote;
import unity.players.moves.Figure;
import unity.players.moves.Posture;
import unity.setting.BoolSetting;
import unity.setting.KeySetting;
import unity.setting.ModeSetting;

@ModuleInfo(id = "emotes", name = "Emotes", category = Category.RENDER, icon = "drama", since = "2.0", description = "Hold the key for a wheel of twelve emotes and let go on one: wave, dance, dab, sit down… Your figure does it on your screen. Others don't see it, as Minecraft has no way to tell them.")
public final class Emotes extends Module {
    public enum View { FRONT, BEHIND, STAY }

    private static final float IN = 0.22f, OUT = 0.28f;

    private final KeySetting key = add(new KeySetting("Wheel", "Hold it, point at an emote and let go.", GLFW.GLFW_KEY_B, this::open));
    private final ModeSetting<View> view = add(new ModeSetting<>("Look at yourself", "Where you see it from. Back to your eyes when it's over or you walk away.", View.FRONT));
    private final BoolSetting repeat = add(new BoolSetting("Over and over", "Short ones start again until you move or choose another.", false));
    private final KeySetting again = add(new KeySetting("Again", "Does the last one once more.", Keybind.NONE, this::again));

    private Emote chosen = Emote.WAVE, now;
    private double begun, ended;
    /** What the view was before, or null while it's left alone. */
    private CameraType before, ours;

    public Emotes() {
        on(Events.Tick.class, e -> tick());
        on(Events.WorldChange.class, e -> {
            now = null;
            back();
        });
    }

    @Override
    protected void onDisable() {
        now = null;
        back();
    }

    /** The key that holds the wheel open. */
    public int key() {
        return key.get();
    }

    private void again() {
        play(chosen);
    }

    private void open() {
        if (mc.screen == null && mc.player != null && !UnityClient.get().camera.still()) mc.setScreen(new EmoteWheel(this));
    }

    public Emote chosen() {
        return chosen;
    }

    public Emote playing() {
        return now != null && ended == 0 ? now : null;
    }

    public void play(Emote emote) {
        if (!isEnabled() || mc.player == null) return;
        chosen = now = emote;
        begun = clock();
        ended = 0;
        if (view.get() != View.STAY && !UnityClient.get().camera.still() && !UnityClient.get().camera.besideYou()) {
            if (before == null) before = mc.options.getCameraType();
            ours = view.get() == View.FRONT ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK;
            mc.options.setCameraType(ours);
        }
    }

    public void stop() {
        if (now != null && ended == 0) ended = clock();
        back();
    }

    private void back() {
        // Somebody who has chosen another view meanwhile keeps it.
        if (before != null && mc.options.getCameraType() == ours) mc.options.setCameraType(before);
        before = null;
    }

    private void tick() {
        if (mc.player == null || now == null) return;
        var keys = mc.player.input.keyPresses;
        boolean walks = keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump() || keys.shift();
        boolean busy = mc.player.hurtTime > 0 || mc.player.isPassenger() || mc.player.isFallFlying() || mc.player.isSwimming() || mc.player.isUsingItem() || mc.player.swinging;
        if (ended == 0) {
            if (walks) back();
            if (busy || walks && now.whole) stop();
            else if (now.length > 0 && !repeat.get() && clock() - begun > now.length - OUT) stop();
        } else if (clock() - ended > OUT) now = null;
    }

    /** What the figure does in this frame, or null. */
    public Figure.Layer layer() {
        if (!isEnabled() || now == null) return null;
        double t = clock();
        float share = smooth((float) ((t - begun) / IN)) * (ended == 0 ? 1 : 1 - smooth((float) ((t - ended) / OUT)));
        if (share <= 0) return null;
        float at = (float) (t - begun);
        if (now.length > 0 && repeat.get()) at %= now.length;
        return new Figure.Layer(now.pose(at, new Posture()), share, true);
    }

    private static double clock() {
        return System.nanoTime() / 1e9;
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}

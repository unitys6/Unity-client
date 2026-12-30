package unity.modules.render;

import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.camera.CameraAccess;
import unity.rendering.camera.View;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "freelook", name = "Freelook", category = Category.RENDER, icon = "rotate-3d", description = "Hold its key (Left Alt) to look around yourself while you keep walking, flying or mining the way you were.", since = "1.2")
public final class Freelook extends Module implements View {
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far behind you. 0 looks around from your own eyes. The wheel changes it too.", 4, 0, 32, 0.5, " m"));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Doesn't come closer when a block is in the way.", false));
    private final BoolSetting front = add(new BoolSetting("Start in front", "Begins facing you rather than behind you.", false));
    private float yaw, pitch, back;
    private boolean placed, away;
    private long scrolled;

    public Freelook() {
        bind.first(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT, true);
        on(Events.WorldChange.class, e -> setEnabled(false));
        on(Events.NewBody.class, e -> setEnabled(false));
    }

    @Override
    protected void onEnable() {
        placed = false;
    }

    @Override
    public boolean viewing() {
        return isEnabled() && mc.player != null;
    }

    @Override
    public boolean moves() {
        return true;
    }

    /** Whether the camera is outside of the head at the moment. */
    public boolean away() {
        return away;
    }

    public boolean throughWalls() {
        return walls.get();
    }

    @Override
    public boolean turn(double x, double y) {
        yaw += (float) (x * 0.15);
        pitch = Mth.clamp(pitch + (float) (y * 0.15), -90, 90);
        return true;
    }

    @Override
    public boolean scroll(double by) {
        distance.set(distance.get() - Math.signum(by) * (distance.get() > 8 ? 2 : distance.get() > 4 ? 1 : 0.5));
        scrolled = System.currentTimeMillis();
        UnityClient.get().config.markDirty();
        return true;
    }

    @Override
    public void place(Camera camera, CameraAccess to, float partial, float dt) {
        if (!placed) {
            placed = true;
            yaw = mc.player.getViewYRot(partial) + (front.get() ? 180 : 0);
            pitch = front.get() ? -mc.player.getViewXRot(partial) : mc.player.getViewXRot(partial);
            back = 0;
        }
        back = Anim.approach(back, distance.f(), 14, dt);
        // In first person Minecraft's camera is at the eyes already, with the sneaking eased.
        Vec3 eye = mc.options.getCameraType().isFirstPerson() ? camera.position() : mc.player.getEyePosition(partial);
        to.unity$place(eye.x, eye.y, eye.z, yaw, pitch, true);
        float room = walls.get() ? back : to.unity$room(back);
        to.unity$back(room);
        away = room >= 0.4f;
        if (!away) to.unity$place(eye.x, eye.y, eye.z, yaw, pitch, false);
    }

    @Override
    public String status() {
        return Math.round(distance.get()) + "m";
    }

    @Override
    public Status viewStatus() {
        return new Status(icon, "Freelook", unity.utils.Format.number(distance.get(), distance.get() % 1 == 0 ? 0 : 1) + "m", distance.f() / 32, scrolled);
    }
}

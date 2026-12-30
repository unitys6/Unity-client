package unity.rendering.camera;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.modules.render.Freecam;
import unity.modules.render.Freelook;
import unity.modules.render.Zoom;

/**
 * Where the game looks from, when that isn't the player's eyes. All of it happens on this computer only: the
 * player's own position and direction, the ones the server hears about, stay exactly as they are.
 */
public final class CameraRig {
    /** Seconds the camera takes back into the player's head. */
    private static final float GLIDE = 0.22f;
    /** From further away it jumps. */
    private static final double GLIDE_FROM = 48;

    private Freecam freecam;
    private Freelook freelook;
    private Zoom zoom;
    private List<View> views = List.of();
    private long last;
    /** Where the camera was last put, and how much of that is still left while it glides back. */
    private Vec3 left = Vec3.ZERO;
    private float leftYaw, leftPitch, gliding;
    private double pendingX, pendingY;

    public void connect(Freecam freecam, Freelook freelook, Zoom zoom) {
        this.freecam = freecam;
        this.freelook = freelook;
        this.zoom = zoom;
        // In the order they get the camera; the wheel goes to the zoom first.
        views = List.of(freecam, freelook, zoom);
    }

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> gliding = 0);
    }

    /** What the camera does at the moment, for the view-status pill. */
    public List<View.Status> statuses() {
        List<View.Status> list = new ArrayList<>(3);
        for (View view : views) if (view.viewing()) list.add(view.viewStatus());
        return list;
    }

    /** Whether the player's keys move the camera rather than the player. */
    public boolean still() {
        return freecam != null && freecam.viewing();
    }

    /** Whether clicks shouldn't reach the world. */
    public boolean handsOff() {
        return still() && freecam.blocksClicks();
    }

    public boolean sneaking() {
        return freecam.sneaking();
    }

    /** What the body goes on doing while the camera is away. */
    public KeepGoing body() {
        return freecam.body();
    }

    /** Whether the body keeps a button down, so its clicks do reach the world. */
    public boolean keeps(KeepGoing.Key key) {
        return still() && body().keeps(key);
    }

    /** Whether the world should be drawn as for a spectator, who can be inside of blocks. */
    public boolean insideBlocks() {
        return still() || freelook != null && freelook.viewing() && freelook.throughWalls();
    }

    public boolean hidesHands() {
        return still() && freecam.hidesHands() || besideYou() || zoom != null && zoom.hidesHands();
    }

    /** Freelook from outside of the head: no hands and no crosshair, as in Minecraft's third person. */
    public boolean besideYou() {
        return !still() && freelook != null && freelook.viewing() && freelook.away();
    }

    /** Turns the player's head. */
    public interface Head {
        void turn(double x, double y);
    }

    /** Takes a turn of the mouse; whatever is left of it goes to the player. */
    public void turn(double x, double y, double seconds, Head player) {
        double scale = zoom == null ? 1 : zoom.sensitivity();
        x *= scale;
        y *= scale;
        if (zoom != null && zoom.steadies()) {
            pendingX += x;
            pendingY += y;
            double part = 1 - Math.exp(-Math.max(0, Math.min(0.1, seconds)) * 7);
            x = pendingX * part;
            y = pendingY * part;
            pendingX -= x;
            pendingY -= y;
        } else {
            pendingX = pendingY = 0;
        }
        if (x == 0 && y == 0) return;
        for (View view : views) if (view.viewing() && view.turn(x, y)) return;
        player.turn(x, y);
    }

    public boolean scroll(double by) {
        if (by == 0 || Minecraft.getInstance().screen != null) return false;
        for (int i = views.size() - 1; i >= 0; i--) if (views.get(i).viewing() && views.get(i).scroll(by)) return true;
        return false;
    }

    /** Called when Minecraft has put the camera where it wants it. */
    public void place(Camera camera, float partial) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        // Its screen stays until the place the body is in has been drawn, which never happens with the camera elsewhere.
        if (Minecraft.getInstance().screen instanceof LevelLoadingScreen) {
            gliding = 0;
            return;
        }
        CameraAccess to = (CameraAccess) camera;
        for (View view : views) {
            if (!view.moves() || !view.viewing()) continue;
            view.place(camera, to, partial, dt);
            left = camera.position();
            leftYaw = camera.yRot();
            leftPitch = camera.xRot();
            gliding = 1;
            return;
        }
        if (gliding <= 0) return;
        gliding -= dt / GLIDE;
        Vec3 home = camera.position();
        if (gliding <= 0 || home.distanceToSqr(left) > GLIDE_FROM * GLIDE_FROM) {
            gliding = 0;
            return;
        }
        float t = Anim.smooth(gliding);
        Vec3 at = home.lerp(left, t);
        to.unity$place(at.x, at.y, at.z, Mth.rotLerp(t, camera.yRot(), leftYaw), Mth.lerp(t, camera.xRot(), leftPitch), camera.isDetached() || at.distanceToSqr(home) > 0.5);
    }

    /** The field of view to use instead of {@code fov}, in degrees. */
    public float fov(float fov) {
        return zoom == null ? fov : zoom.apply(fov);
    }

    public static CameraRig get() {
        return UnityClient.ready() ? UnityClient.get().camera : null;
    }
}

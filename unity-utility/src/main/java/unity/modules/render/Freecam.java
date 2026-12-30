package unity.modules.render;

import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.camera.CameraAccess;
import unity.rendering.camera.KeepGoing;
import unity.rendering.camera.KeepGoing.Key;
import unity.rendering.camera.Orbit;
import unity.rendering.camera.View;
import unity.setting.BoolSetting;
import unity.setting.KeySetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.utils.Format;

@ModuleInfo(id = "freecam", name = "Freecam", category = Category.RENDER, icon = "video", description = "Flies the camera away while your body goes on with what it was doing: walking, mining, sneaking or standing there.", since = "1.2")
public final class Freecam extends Module implements View {
    /** Blocks a second at 1x, a little under Minecraft's own flying. */
    private static final double NORMAL = 10;
    private static final double SLOWEST = 0.1, FASTEST = 10;
    private final NumberSetting speed = add(new NumberSetting("Speed", "1x is about as fast as flying in Creative. While you fly, scroll up for faster and down for slower.", 1, SLOWEST, FASTEST, 0.1, "x"));
    private final NumberSetting boost = add(new NumberSetting("Boost", "Times faster while you hold your sprint key.", 3, 1, 10, 0.5, "x"));
    private final BoolSetting smooth = add(new BoolSetting("Smooth", "Speeds up and slows down softly.", true));
    private final BoolSetting follow = add(new BoolSetting("Fly where you look", "Forwards also means up or down. Off: jump rises, sneak sinks.", false));
    private final BoolSetting going = add(new BoolSetting("Keep going", "What you were doing when you pressed the key goes on: hold W, the mouse button or sneak, press Freecam and let go. It ends when you come back.", true));
    private final BoolSetting hands = add(new BoolSetting("Hands in the picture", "Also shows what you hold while the camera is away.", false));
    private final BoolSetting clicks = add(new BoolSetting("Block clicks", "Clicks do nothing, as you can't see what your body is aiming at.", true));
    private final BoolSetting hurt = add(new BoolSetting("Come back when hurt", "Switches off as soon as your body loses health.", true));
    private final NumberSetting circles = add(new NumberSetting("Circling speed", "While it goes round a block: degrees a second. Below 0 it goes the other way, at 0 only the mouse turns it.", 30, -180, 180, 5, "\u00b0/s"));
    private final KeepGoing body = new KeepGoing();
    private double x, y, z;
    private float yaw, pitch;
    private Vec3 velocity = Vec3.ZERO;
    private boolean placed, sneaking;
    private float health;
    private long scrolled;
    /** The block it goes round, or null. */
    private Orbit orbit;

    public Freecam() {
        add(new KeySetting("Circle a block", "While the camera is away: goes round the block you look at. The mouse turns and tilts it, scrolling or W and S go nearer and further. Press it again to fly on.", GLFW.GLFW_KEY_O, this::circle));
        on(Events.Tick.class, e -> {
            if (mc.player.isDeadOrDying()) {
                setEnabled(false);
                return;
            }
            float now = mc.player.getHealth();
            if (hurt.get() && now < health) {
                setEnabled(false);
                UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Back in your body", "You're losing health.");
            }
            health = now;
        });
        on(Events.WorldChange.class, e -> setEnabled(false));
        on(Events.NewBody.class, e -> setEnabled(false));
    }

    private void circle() {
        if (orbit != null) {
            orbit = null;
            return;
        }
        if (!placed) return;
        Vec3 from = new Vec3(x, y, z);
        // Only what the server has sent can be looked at. Water and grass don't get in the way.
        BlockHitResult hit = mc.level.clip(new ClipContext(from, from.add(Vec3.directionFromRotation(pitch, yaw).scale(Orbit.FURTHEST)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, "No block there", "Look at the one to go round.");
            return;
        }
        velocity = Vec3.ZERO;
        orbit = new Orbit(Vec3.atCenterOf(hit.getBlockPos()), mc.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString(), from);
    }

    /** What it goes round, or null. */
    public Orbit orbit() {
        return orbit;
    }

    @Override
    protected void onEnable() {
        placed = false;
        orbit = null;
        velocity = Vec3.ZERO;
        sneaking = mc.player != null && mc.player.isShiftKeyDown();
        health = mc.player == null ? 0 : mc.player.getHealth();
        body.begin(going.get());
    }

    @Override
    protected void onDisable() {
        orbit = null;
        body.end();
    }

    /** What the body goes on doing meanwhile. */
    public KeepGoing body() {
        return body;
    }

    @Override
    public boolean viewing() {
        return isEnabled() && mc.player != null;
    }

    @Override
    public boolean moves() {
        return true;
    }

    public boolean blocksClicks() {
        return clicks.get();
    }

    public boolean hidesHands() {
        return !hands.get();
    }

    /** Whether the body was sneaking when the camera left, and so keeps sneaking. */
    public boolean sneaking() {
        return sneaking;
    }

    /** Where the camera is, or null before it has left. */
    public Vec3 position() {
        return placed ? new Vec3(x, y, z) : null;
    }

    @Override
    public boolean turn(double dx, double dy) {
        if (orbit != null) {
            orbit.move(dx * 0.15, dy * 0.15, 1);
            return true;
        }
        yaw += (float) (dx * 0.15);
        pitch = Mth.clamp(pitch + (float) (dy * 0.15), -90, 90);
        return true;
    }

    @Override
    public boolean scroll(double by) {
        if (orbit != null) {
            orbit.move(0, 0, by > 0 ? 0.88 : 1 / 0.88);
            scrolled = System.currentTimeMillis();
            return true;
        }
        speed.set(faster(speed.get(), by > 0));
        scrolled = System.currentTimeMillis();
        UnityClient.get().config.markDirty();
        return true;
    }

    /** The next speed on the wheel: small steps while slow, larger ones when fast. */
    public static double faster(double speed, boolean up) {
        // Rounded, so ten steps up and ten down end where they began.
        double now = Math.round(speed * 10) / 10.0, step = now < 2 || now == 2 && !up ? 0.1 : now < 5 || now == 5 && !up ? 0.5 : 1;
        return Mth.clamp(Math.round((now + (up ? step : -step)) * 10) / 10.0, SLOWEST, FASTEST);
    }

    @Override
    public void place(Camera camera, CameraAccess to, float partial, float dt) {
        if (!placed) {
            placed = true;
            x = camera.position().x;
            y = camera.position().y;
            z = camera.position().z;
            yaw = camera.yRot();
            pitch = camera.xRot();
        }
        if (orbit != null) {
            boolean keys = mc.screen == null;
            double nearer = keys ? body.axis(Key.FORWARD, Key.BACK) : 0, side = keys ? body.axis(Key.LEFT, Key.RIGHT) : 0, up = keys ? body.axis(Key.JUMP, Key.SNEAK) : 0;
            orbit.move((circles.get() - side * 90) * dt, up * 45 * dt, Math.exp(-nearer * dt));
            Vec3 at = orbit.position();
            x = at.x;
            y = at.y;
            z = at.z;
            yaw = orbit.yaw();
            pitch = orbit.pitch();
        }
        Vec3 wish = Vec3.ZERO;
        if (orbit == null && mc.screen == null) {
            double forward = body.axis(Key.FORWARD, Key.BACK), side = body.axis(Key.LEFT, Key.RIGHT), up = body.axis(Key.JUMP, Key.SNEAK);
            Vec3 ahead = Vec3.directionFromRotation(follow.get() ? pitch : 0, yaw), left = Vec3.directionFromRotation(0, yaw - 90);
            wish = ahead.scale(forward).add(left.scale(side));
            if (wish.lengthSqr() > 1) wish = wish.normalize();
            wish = wish.add(0, up, 0).scale(speed.get() * NORMAL * (body.boosts() ? boost.get() : 1));
        }
        velocity = smooth.get() ? velocity.lerp(wish, 1 - Math.exp(-dt * 9)) : wish;
        x += velocity.x * dt;
        y += velocity.y * dt;
        z += velocity.z * dt;
        // Beyond this there's nothing to see: the server only sends what's around your body.
        double range = mc.options.getEffectiveRenderDistance() * 16;
        Vec3 home = mc.player.position();
        x = Mth.clamp(x, home.x - range, home.x + range);
        z = Mth.clamp(z, home.z - range, home.z + range);
        y = Mth.clamp(y, mc.level.getMinY() - 64, mc.level.getMaxY() + 128);
        // Your body is drawn as soon as the camera is out of its head.
        to.unity$place(x, y, z, yaw, pitch, mc.player.getEyePosition(partial).distanceToSqr(x, y, z) > 0.6 * 0.6);
    }

    @Override
    public String status() {
        return Format.number(speed.get(), 1) + "x";
    }

    @Override
    public Status viewStatus() {
        if (orbit != null) return new Status(icon, "Orbiting " + orbit.name, Format.distance(orbit.distance()), (float) (Math.log(orbit.distance() / Orbit.NEAREST) / Math.log(Orbit.FURTHEST / Orbit.NEAREST)), scrolled);
        String doing = body.words();
        return new Status(icon, "Freecam speed", doing == null ? status() : status() + " \u00b7 " + doing, (float) (Math.log(speed.get() / SLOWEST) / Math.log(FASTEST / SLOWEST)), scrolled);
    }
}

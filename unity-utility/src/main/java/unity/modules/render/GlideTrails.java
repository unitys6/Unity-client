package unity.modules.render;

import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;

/** Two fading wingtip trails, sampled once per game tick. No particles or server events. */
@ModuleInfo(id="glide-trails", name="Glide Trails", category=Category.RENDER, icon="wind", since="2.6",
    description="Two fading trails behind your elytra in third person. They follow your turns.")
public final class GlideTrails extends Module {
    private final ColorSetting tint = add(ColorSetting.accent("Colour", "Trail colour at the wing tips.", 0xFF));
    private final NumberSetting length = add(new NumberSetting("Length", "How many ticks of flight to show.", 16, 4, 32, 1, " ticks"));
    private final NumberSetting width = add(new NumberSetting("Width", "Thickness of the bright centre.", 2, 0.5, 5, 0.5, " px"));
    private final Vec3[] path = new Vec3[32];
    private final float[] yaw = new float[path.length];
    private int head, count;

    public GlideTrails() {
        on(Events.WorldChange.class, e -> count = 0);
        on(Events.Tick.class, e -> {
            if (!mc.player.isFallFlying()) { count = 0; return; }
            Vec3 now = mc.player.position();
            if (count > 0 && now.distanceToSqr(path[head]) > 100) count = 0;
            head = (head+1) % path.length;
            path[head] = now;
            yaw[head] = mc.player.yBodyRot;
            count = Math.min(count+1, path.length);
        });
        on(Events.WorldRender.class, e -> {
            if (count < 2 || !mc.player.isFallFlying() || mc.options.getCameraType().isFirstPerson()) return;
            e.canvas().throughWalls(false);
            draw(e.canvas(), -1, e.partialTick());
            draw(e.canvas(), 1, e.partialTick());
        });
    }

    private void draw(WorldCanvas c, int side, float delta) {
        int n = Math.min(count, length.i()), colour = tint.argb();
        Vec3 start = mc.player.getPosition(delta);
        double angle = Math.toRadians(net.minecraft.util.Mth.rotLerp(delta, mc.player.yBodyRotO, mc.player.yBodyRot));
        double ax = start.x + side*Math.cos(angle), ay = start.y+0.48, az = start.z + side*Math.sin(angle);
        float strength = 1;
        for (int i=1; i<n; i++) {
            int j = (head-i+path.length) % path.length;
            angle = Math.toRadians(yaw[j]);
            double bx = path[j].x + side*Math.cos(angle), by = path[j].y+0.48, bz = path[j].z + side*Math.sin(angle);
            float next = 1 - (i-1+delta)/(n-1);
            next *= next;
            float w = width.f()*(0.4f + 0.6f*strength);
            c.line(ax,ay,az,bx,by,bz,w*3,Theme.fade(colour,strength*0.18f),Theme.fade(colour,next*0.18f));
            int core = Theme.mix(colour,0xFFFFFFFF,0.45f);
            c.line(ax,ay,az,bx,by,bz,w,Theme.fade(core,strength),Theme.fade(core,next));
            ax=bx; ay=by; az=bz; strength=next;
        }
    }

    @Override protected void onDisable() { count = 0; }
}

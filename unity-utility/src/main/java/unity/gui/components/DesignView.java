package unity.gui.components;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.function.IntPredicate;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import unity.UnityClient;
import unity.builder.Design;
import unity.builder.Preview;
import unity.gui.themes.Theme;

/**
 * A design to look at from all sides: drag it round, scroll to come nearer. It's drawn away from the game's thread and
 * only when something has changed, coarsely while it moves and sharply once it rests.
 */
public final class DesignView {
    private static int serial;
    private Design design;
    private Preview preview;
    private float yaw = 215, pitch = 28, zoom = 1, fromYaw, fromPitch, fromX, fromY;
    private Identifier texture;
    private int job, width, height;
    /** What's drawn, and what was asked for last. */
    private String shown = "", asked = "";
    private boolean busy;

    public void close() {
        job++;
        if (texture != null) UnityClient.mc().getTextureManager().release(texture);
        texture = null;
        shown = asked = "";
        busy = false;
        design = null;
        preview = null;
    }

    /**
     * @param turns quarter turns the design has been given, so that it's seen as it will stand
     * @param layers how many layers are shown from the ground
     * @param missing what isn't built yet, by its number in the design, or null to show all of it as built
     * @param version changes whenever {@code missing} would say something else
     */
    public void draw(Ui ui, Design what, int turns, int layers, IntPredicate missing, int version, float x, float y, float w, float h) {
        if (what != design) {
            design = what;
            preview = new Preview(what);
            zoom = 1;
        }
        float wheel = ui.wheel(x, y, w, h);
        if (wheel != 0) zoom = Math.clamp(zoom * (float) Math.pow(1.15, wheel), 0.6f, 6);
        boolean drags = ui.drag("design/turn", x, y, w, h);
        if (drags) {
            if (!was) {
                fromYaw = yaw;
                fromPitch = pitch;
                fromX = ui.mouseX;
                fromY = ui.mouseY;
            }
            yaw = fromYaw + (ui.mouseX - fromX) * 0.8f;
            pitch = Math.clamp(fromPitch + (ui.mouseY - fromY) * 0.6f, -20, 88);
        }
        was = drags;
        // As many pixels as the screen has there, up to where it would only cost time.
        float k = ui.c.scale() * (drags ? 0.4f : 1);
        int pw = Math.clamp(Math.round(w * k), 32, 900), ph = Math.clamp(Math.round(pw * h / w), 32, 900);
        String now = what.hashCode() + "/" + turns + "/" + layers + "/" + version + "/" + Math.round(yaw * 2) + "/" + Math.round(pitch * 2) + "/" + Math.round(zoom * 50) + "/" + pw;
        if (!busy && !now.equals(shown)) ask(now, new Preview.View(yaw - turns * 90, pitch, zoom, layers), pw, ph, missing);
        if (texture == null) {
            ui.waiting(x + w / 2, y + h / 2, 7);
            return;
        }
        ui.c.image(texture, x, y, w, h, 0, 0, width, height, width, height, -1);
    }

    private boolean was;

    private void ask(String key, Preview.View view, int w, int h, IntPredicate missing) {
        busy = true;
        asked = key;
        int mine = ++job;
        Preview with = preview;
        UnityClient.get().workers.analysis(() -> {
            NativeImage image = null;
            try {
                image = with.draw(view, w, h, missing, () -> job != mine);
            } catch (RuntimeException e) {
                UnityClient.LOG.warn("The design can't be drawn", e);
            }
            NativeImage done = image;
            UnityClient.mc().execute(() -> {
                if (job != mine) {
                    if (done != null) done.close();
                    return;
                }
                busy = false;
                shown = asked;
                if (done == null) return;
                if (texture != null) UnityClient.mc().getTextureManager().release(texture);
                texture = UnityClient.id("design/" + serial++);
                width = done.getWidth();
                height = done.getHeight();
                Identifier id = texture;
                UnityClient.mc().getTextureManager().register(id, new DynamicTexture(id::toString, done));
            });
        });
    }

    /** What to put behind it. */
    public static void backdrop(Ui ui, float x, float y, float w, float h) {
        ui.c.gradientV(x, y, w, h, 6, Theme.alpha(Theme.background(), 0x90), Theme.alpha(Theme.background(), 0xD8));
        ui.c.glow(x + w / 2, y + h * 0.56f, Math.min(w, h) * 0.5f, Theme.fade(Theme.accent(), 0.10f));
        ui.c.stroke(x, y, w, h, 6, 0.6f, Theme.veil(0.12f));
    }
}

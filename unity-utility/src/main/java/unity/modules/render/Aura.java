package unity.modules.render;

import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldShapes;
import unity.rendering.WorldShapes.Plane;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "aura", name = "Aura", category = Category.RENDER, icon = "orbit", description = "A turning ring of light at the feet and sparkles in the air around players.", since = "1.2")
public final class Aura extends Module {
    private static final String RING = "Ring", SPARKLES = "Sparkles", COMETS = "Comets", ME = "Me", FRIENDS = "Friends", OTHERS = "Other players";
    private static final int STARS = 14;

    private final MultiSetting show = add(new MultiSetting("Show", "What it's made of.", List.of(RING, SPARKLES, COMETS), Set.of(RING, SPARKLES)));
    private final MultiSetting who = add(new MultiSetting("Around", "Who gets one. Yours shows when you see yourself.", List.of(ME, FRIENDS, OTHERS), Set.of(ME, FRIENDS)));
    private final ColorSetting color = add(ColorSetting.accent("Colour", "Of the ring and the comets.", 0xFF));
    private final ColorSetting second = add(new ColorSetting("Second colour", "Of the sparkles.", 0xFFCFE4FF));
    private final NumberSetting radius = add(new NumberSetting("Radius", "Of the ring.", 0.75, 0.4, 2, 0.05, " m"));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast it turns.", 1, 0, 4, 0.25, "x"));
    private final BoolSetting firstPerson = add(new BoolSetting("In first person", "Also shows your own when you look out of your own eyes.", false));
    private double seconds;
    private long last;

    public Aura() {
        on(Events.WorldRender.class, e -> {
            long now = System.nanoTime();
            seconds += Math.min(0.1, (now - last) / 1e9) * speed.get();
            last = now;
            e.canvas().throughWalls(false);
            for (Player player : mc.level.players()) if (wants(player)) around(e.canvas(), player, player.getPosition(e.partialTick()));
        });
    }

    private boolean wants(Player player) {
        if (player.isInvisible() || player.isSpectator() || player.distanceToSqr(eye()) > 96 * 96) return false;
        if (player == mc.player) return who.has(ME) && (firstPerson.get() || !mc.options.getCameraType().isFirstPerson() || UnityClient.get().camera.still() || UnityClient.get().camera.besideYou());
        return UnityClient.get().players.friend(player.getUUID()) ? who.has(FRIENDS) : who.has(OTHERS);
    }

    private static Vec3 eye() {
        return mc.gameRenderer.getMainCamera().position();
    }

    private void around(WorldCanvas c, Player player, Vec3 at) {
        double r = radius.get(), t = seconds + player.getId() * 0.7;
        int main = color.argb();
        if (show.has(RING)) {
            Plane p = Plane.ground(at.x, at.y + 0.03, at.z);
            float beat = (float) (0.75 + 0.25 * Math.sin(t * 2.4));
            WorldShapes.disc(c, p, r * 0.55, r, main & 0xFFFFFF, Theme.fade(main, 0.34f * beat));
            WorldShapes.disc(c, p, r, r * 1.22, Theme.fade(main, 0.34f * beat), main & 0xFFFFFF);
            WorldShapes.ring(c, p, r, 0.028, main);
            WorldShapes.arcs(c, p, r * 0.84, 0.02, 3, 0.62, t * 1.3, Theme.mix(main, 0xFFFFFFFF, 0.45f));
            WorldShapes.ticks(c, p, r * 1.08, r * 1.18, 0.02, 12, -t * 0.8, Theme.fade(main, 0.8f));
        }
        double tall = player.getBbHeight();
        if (show.has(SPARKLES)) {
            for (int i = 0; i < STARS; i++) {
                // Each rises on its own path and starts anew once it's gone.
                double life = (t * 0.22 + i * 0.6180339) % 1, round = Math.floor(t * 0.22 + i * 0.6180339), seed = i * 12.9898 + round * 78.233;
                double angle = frac(Math.sin(seed) * 43758.5453) * Math.PI * 2 + life * 0.9, away = r * (0.55 + 0.7 * frac(Math.sin(seed + 3.7) * 24634.6345));
                float a = (float) Math.sin(life * Math.PI);
                WorldShapes.sparkle(c, at.x + Math.cos(angle) * away, at.y + 0.1 + life * tall * 1.15, at.z + Math.sin(angle) * away, 0.05 + 0.05 * frac(seed), life * 1.6, Theme.fade(second.argb(), a));
            }
        }
        if (show.has(COMETS)) {
            for (int i = 0; i < 2; i++) {
                double px = 0, py = 0, pz = 0;
                for (int k = 0; k <= 16; k++) {
                    double back = t * 2.2 - k * 0.075, angle = back + i * Math.PI, y = at.y + tall * (0.5 + 0.42 * Math.sin(back * 0.7 + i * Math.PI));
                    double x = at.x + Math.cos(angle) * r * 0.85, z = at.z + Math.sin(angle) * r * 0.85;
                    if (k == 0) WorldShapes.glow(c, x, y, z, 0.13, Theme.mix(main, 0xFFFFFFFF, 0.5f));
                    else c.line(px, py, pz, x, y, z, 3 - k * 0.12f, Theme.fade(main, 1 - (k - 1) / 16f), Theme.fade(main, 1 - k / 16f));
                    px = x;
                    py = y;
                    pz = z;
                }
            }
        }
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }
}

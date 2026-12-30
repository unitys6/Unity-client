package unity.rendering.effects;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import unity.gui.themes.Theme;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldShapes;
import unity.rendering.WorldShapes.Plane;
import unity.rendering.items.Tone;

/** Light that bursts out of something, in the colours and shapes of a {@link Tone}. Nothing but a picture on this screen. */
public final class Bursts {
    private static final int MOST = 12;

    private record Spark(double yaw, double pitch, double speed, double size, double turn, double phase) {}

    private record Burst(Vec3 at, Tone tone, double size, double seconds, long since, List<Spark> sparks) {}

    private final List<Burst> bursts = new ArrayList<>();

    /** @param size 1 for one as large as a player */
    public void add(Vec3 at, Tone tone, double size, int sparks, double seconds) {
        List<Spark> all = new ArrayList<>();
        for (int i = 0; i < sparks; i++) all.add(new Spark(Math.random() * Math.PI * 2, Math.asin(Math.random() * 1.7 - 0.7), 0.5 + Math.random(), 0.6 + Math.random() * 0.8, Math.random() * Math.PI, Math.random() * Math.PI * 2));
        bursts.add(new Burst(at, tone, size, seconds, System.nanoTime(), all));
        if (bursts.size() > MOST) bursts.removeFirst();
    }

    public void clear() {
        bursts.clear();
    }

    public int count() {
        return bursts.size();
    }

    public void draw(WorldCanvas c) {
        long now = System.nanoTime();
        bursts.removeIf(b -> now - b.since > b.seconds * 1e9);
        if (bursts.isEmpty()) return;
        c.throughWalls(false);
        for (Burst b : bursts) draw(c, b, (now - b.since) / 1e9 / b.seconds);
    }

    private static void draw(WorldCanvas c, Burst b, double t) {
        double out = 1 - Math.pow(1 - t, 3), seconds = t * b.seconds;
        float fade = (float) (1 - t * t);
        int light = b.tone.light, core = 0xFF000000 | b.tone.at(1);
        // A flash, then two rings around it.
        if (t < 0.3) WorldShapes.glow(c, b.at.x, b.at.y, b.at.z, 1.5 * b.size * (0.4 + t * 2), Theme.fade(light, (float) (1 - t / 0.3) * 0.8f));
        Plane p = Plane.ground(b.at.x, b.at.y, b.at.z);
        double r = 2.2 * b.size * out;
        WorldShapes.disc(c, p, r * 0.7, r, Theme.fade(light, 0), Theme.fade(light, 0.35f * fade));
        WorldShapes.ring(c, p, r, 0.03 * b.size + 0.01, Theme.fade(core, fade));
        for (Spark s : b.sparks) {
            // Drawn in first and then let go, or straight out and slower and slower.
            double way = b.tone.inwards ? (t < 0.45 ? 1 - Math.pow(t / 0.45, 2) * 0.9 : 0.1 + 1.3 * (1 - Math.pow(1 - (t - 0.45) / 0.55, 3))) : 1.5 * out;
            double far = way * s.speed * b.size, yaw = s.yaw + (b.tone.inwards ? t * 5 : 0), flat = Math.cos(s.pitch) * far, sway = Math.sin(seconds * 3 + s.phase) * b.tone.sway * 0.25 * t * b.size;
            double x = b.at.x + Math.cos(yaw) * flat + sway, y = b.at.y + Math.sin(s.pitch) * far + b.tone.rise * seconds * b.size * s.speed, z = b.at.z + Math.sin(yaw) * flat + Math.cos(seconds * 2.6 + s.phase) * b.tone.sway * 0.25 * t * b.size;
            double size = 0.11 * s.size * b.size * (t < 0.08 ? t / 0.08 : 1 - t * 0.5);
            int own = Theme.fade(0xFF000000 | b.tone.at(0.62 + 0.38 * Math.sin(s.phase)), fade);
            switch (b.tone.shape) {
                case STAR -> WorldShapes.sparkle(c, x, y, z, size * 1.6, s.turn + seconds, own);
                case GLOW -> {
                    WorldShapes.glow(c, x, y, z, size * 1.3, own);
                    WorldShapes.glow(c, x, y, z, size * 0.5, Theme.fade(core, fade));
                }
                case DIAMOND -> WorldShapes.diamond(c, new Vec3(x, y, z), size * 0.8, own);
                case PETAL -> petal(c, x, y, z, size * 1.2, s.turn + seconds * 2.2 * s.speed, own);
            }
        }
    }

    /** A leaf that tumbles as it falls. */
    private static void petal(WorldCanvas c, double x, double y, double z, double size, double turn, int color) {
        Plane p = WorldShapes.facing(c, x, y, z);
        double cos = Math.cos(turn), sin = Math.sin(turn), thin = size * (0.25 + 0.3 * Math.abs(Math.cos(turn * 0.7)));
        int edge = Theme.fade(color, 0.75f);
        for (int side = -1; side <= 1; side += 2) {
            double nx = -sin * thin * side, ny = cos * thin * side;
            WorldShapes.quad(c, p, -cos * size, -sin * size, edge, nx, ny, color, cos * size, sin * size, edge, 0, 0, color);
        }
    }
}

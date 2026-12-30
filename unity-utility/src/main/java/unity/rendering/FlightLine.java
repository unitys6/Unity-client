package unity.rendering;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import unity.gui.themes.Theme;
import unity.modules.render.LinesOff;

/**
 * The way ahead as a thin line of light with small arrows on it that lie still in the air while you pass them. It ends in a
 * ring that faces you, with a beam up into the sky, so you see where you're going from anywhere.
 */
public final class FlightLine extends FlightPath {
    private static final double ARROWS = 5.5, UNDER = 1.35, SKY = 160;
    private static final int WHITE = 0xFFF6F9FF;
    private double time;

    /**
     * @param me    where you are in this frame
     * @param first whether you see it out of your own eyes: then it runs a little below you
     * @param size  of the arrows and the ring, 1 as made
     */
    public void draw(WorldCanvas c, Vec3 me, boolean first, double size, int color, float dt) {
        step(me, dt);
        time += dt;
        if (there <= 0.02f) return;
        int core = Theme.mix(WHITE, color, 0.12f);
        double end = Math.max(3, length - 1);
        c.throughWalls(false);
        final double part = 0.5;
        Vec3 from = null;
        for (double i = first ? 1.5 : 0.3; i <= end; i += part) {
            Vec3 to = point(me, i, end, first);
            if (from != null) Shapes.glow(c, from, to, 1.9f, core, color, strength(i - part, end, first), strength(i, end, first));
            from = to;
        }
        for (double at = ARROWS - flown % ARROWS + (first ? 3 : 1); at < (end - 1.5) * APART; at += ARROWS) arrow(c, me, at / APART, end, first, size, core, color);
        c.throughWalls(true);
        goal(c, point(me, end, end, first), size, core, color);
    }

    /** Where the ring is in this frame. */
    public Vec3 goal(Vec3 me) {
        return point(me, Math.max(3, length - 1), Math.max(3, length - 1), false);
    }

    private Vec3 point(Vec3 me, double i, double end, boolean first) {
        // Below you it would only be a dot; at its end it's just where you'll be.
        double low = first ? UNDER * Math.clamp(1 - i / end, 0, 1) : 0;
        return new Vec3(me.x + at(i, 0), me.y + 0.35 + at(i, 1) - low, me.z + at(i, 2));
    }

    private float strength(double i, double end, boolean first) {
        return (float) (there * Math.clamp((i - (first ? 1.5 : 0.3)) / 3, 0, 1) * (0.95 - 0.35 * i / end));
    }

    /** A chevron that points along the way and leans into its bends. */
    private void arrow(WorldCanvas c, Vec3 me, double i, double end, boolean first, double size, int core, int color) {
        Vec3 tip = point(me, i, end, first), back = point(me, i - 0.35, end, first), along = tip.subtract(back);
        double flat = Math.hypot(along.x, along.z);
        if (flat < 1e-4) return;
        double turn = (at(i + 2, 0) - at(i, 0)) * -along.z / flat + (at(i + 2, 2) - at(i, 2)) * along.x / flat, lean = Math.clamp(turn * 0.25, -0.6, 0.6);
        Vec3 side = new Vec3(-along.z / flat * Math.cos(lean), -Math.sin(lean), along.x / flat * Math.cos(lean)).scale(0.62 * size);
        // Further away they'd be too small to see.
        side = side.scale(Math.max(1, tip.distanceTo(c.camera()) / 26));
        back = tip.subtract(along.normalize().scale(side.length() * 0.62));
        float s = Math.min(1, strength(i, end, first) * 1.15f);
        Shapes.glow(c, tip, back.add(side), 2.4f, core, color, s, s * 0.55f);
        Shapes.glow(c, tip, back.subtract(side), 2.4f, core, color, s, s * 0.55f);
    }

    private void goal(WorldCanvas c, Vec3 at, double size, int core, int color) {
        Vector3f u = c.up(), l = c.left();
        Vec3 up = new Vec3(u.x(), u.y(), u.z()), left = new Vec3(l.x(), l.y(), l.z());
        double far = at.distanceTo(c.camera()), r = Math.clamp(far * 0.042, 0.55, 8) * size, thin = far * 0.0021;
        // Too close it would fill the screen.
        float near = there * (float) Math.clamp((far - 2) / 6, 0, 1);
        if (near <= 0.01f) return;
        double beat = time * 0.55 % 1;
        Shapes.disc(c, at, left, up, r * 1.7, Theme.fade(color, 0.16f * near), color & 0xFFFFFF);
        Shapes.ring(c, at, left, up, r, thin * 1.4, thin * 2.2, Theme.fade(core, 0.95f * near));
        Shapes.ring(c, at, left, up, r * (1 + 0.55 * beat), thin * 0.7, thin * 1.6, Theme.fade(color, 0.55f * near * (float) (1 - beat)));
        Shapes.ring(c, at, left, up, r * 0.52, thin * 0.8, thin * 1.4, Theme.fade(core, 0.7f * near), time * 0.12, 0.72);
        Shapes.disc(c, at, left, up, r * 0.34, Theme.fade(core, near), Theme.fade(color, 0.12f * near));
        if (!c.hides(LinesOff.BEAMS)) {
            Vec3 half = at.add(0, SKY * 0.3, 0);
            Shapes.glow(c, at, half, 1.7f, core, color, 0.95f * near, 0.6f * near);
            Shapes.glow(c, half, at.add(0, SKY, 0), 1.7f, core, color, 0.6f * near, 0);
        }
    }
}

package unity.builder;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.function.IntPredicate;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws a design from outside, with the blocks' own pictures. Every pixel sends a ray through the blocks until it meets
 * one, which any thread can do; the game itself has nothing to do with it.
 */
public final class Preview {
    /** How bright each side is: down, up, north, south, west, east. */
    private static final float[] LIGHT = {0.5f, 1, 0.8f, 0.8f, 0.62f, 0.62f};
    private final Design design;
    private final Skins.Skin[] skins;

    /** Looks up how its blocks look, so this is for the game's own thread. */
    public Preview(Design design) {
        this.design = design;
        BlockState[] palette = design.palette();
        skins = new Skins.Skin[palette.length];
        for (int i = 1; i < palette.length; i++) skins[i] = Skins.of(palette[i]);
    }

    /** The angle and size it's drawn from. {@code layers}: only so many from the ground, to look inside. */
    public record View(float yaw, float pitch, float zoom, int layers) {}

    /**
     * @param missing which places aren't built yet, by their number in the design, to be drawn as if of glass; or null
     * @param stop asked now and then whether it's still wanted
     * @return the picture, or null when it was stopped
     */
    public NativeImage draw(View view, int width, int height, IntPredicate missing, java.util.function.BooleanSupplier stop) {
        int w = design.wide(), h = Math.min(design.high(), view.layers), d = design.deep();
        double yaw = Math.toRadians(view.yaw), pitch = Math.toRadians(view.pitch);
        // Where it looks, and what's right and up on the picture.
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw), ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        if (uy < 0) {
            ux = -ux;
            uy = -uy;
            uz = -uz;
        }
        double far = Math.sqrt((double) w * w + (double) design.high() * design.high() + (double) d * d), across = Math.max(Math.abs(rx) * w + Math.abs(rz) * d, 1), tall = Math.max(Math.abs(ux) * w + Math.abs(uy) * design.high() + Math.abs(uz) * d, 1);
        double size = Math.max(across / width, tall / height) * 1.06 / view.zoom;
        double cx = w / 2.0, cy = design.high() / 2.0, cz = d / 2.0;
        NativeImage out = new NativeImage(width, height, true);
        for (int py = 0; py < height; py++) {
            if ((py & 15) == 0 && stop.getAsBoolean()) {
                out.close();
                return null;
            }
            double sy = (height / 2.0 - py - 0.5) * size;
            for (int px = 0; px < width; px++) {
                double sx = (px + 0.5 - width / 2.0) * size;
                int c = ray(cx + rx * sx + ux * sy - fx * far, cy + uy * sy - fy * far, cz + rz * sx + uz * sy - fz * far, fx, fy, fz, w, h, d, missing);
                if (c != 0) out.setPixel(px, py, c);
            }
        }
        return out;
    }

    private int ray(double ox, double oy, double oz, double dx, double dy, double dz, int w, int h, int d, IntPredicate missing) {
        // Into the box around it.
        double ix = 1 / (dx == 0 ? 1e-9 : dx), iy = 1 / (dy == 0 ? 1e-9 : dy), iz = 1 / (dz == 0 ? 1e-9 : dz);
        double x0 = Math.min(-ox * ix, (w - ox) * ix), x1 = Math.max(-ox * ix, (w - ox) * ix), y0 = Math.min(-oy * iy, (h - oy) * iy), y1 = Math.max(-oy * iy, (h - oy) * iy), z0 = Math.min(-oz * iz, (d - oz) * iz), z1 = Math.max(-oz * iz, (d - oz) * iz);
        double t = Math.max(0, Math.max(x0, Math.max(y0, z0))), end = Math.min(x1, Math.min(y1, z1));
        if (t >= end) return 0;
        int axis = x0 >= y0 && x0 >= z0 ? 0 : y0 >= z0 ? 1 : 2;
        double at = t + 1e-7;
        int x = Math.clamp((int) Math.floor(ox + dx * at), 0, w - 1), y = Math.clamp((int) Math.floor(oy + dy * at), 0, h - 1), z = Math.clamp((int) Math.floor(oz + dz * at), 0, d - 1);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double nx = (x + (sx > 0 ? 1 : 0) - ox) * ix, ny = (y + (sy > 0 ? 1 : 0) - oy) * iy, nz = (z + (sz > 0 ? 1 : 0) - oz) * iz;
        double stepX = Math.abs(ix), stepY = Math.abs(iy), stepZ = Math.abs(iz);
        int glass = 0;
        while (true) {
            int cell = (y * d + z) * w + x, id = design.cells()[cell] & 0xFFFF;
            if (id != 0) {
                int c = hit(skins[id], ox - x, oy - y, oz - z, dx, dy, dz, ix, iy, iz, t, axis);
                if (c != 0) {
                    if (missing == null || !missing.test(cell)) return glass == 0 ? c : over(glass, c);
                    // The outermost layer of what's to come is enough; behind it, what stands shines through.
                    if (glass == 0) glass = c & 0xFFFFFF | 0x4A000000;
                }
            }
            if (nx < ny && nx < nz) {
                t = nx;
                x += sx;
                nx += stepX;
                axis = 0;
                if (x < 0 || x >= w) return glass;
            } else if (ny < nz) {
                t = ny;
                y += sy;
                ny += stepY;
                axis = 1;
                if (y < 0 || y >= h) return glass;
            } else {
                t = nz;
                z += sz;
                nz += stepZ;
                axis = 2;
                if (z < 0 || z >= d) return glass;
            }
        }
    }

    private static int over(int glass, int c) {
        float a = (glass >>> 24) / 255f;
        int r = Math.round((glass >> 16 & 0xFF) * a + (c >> 16 & 0xFF) * (1 - a)), g = Math.round((glass >> 8 & 0xFF) * a + (c >> 8 & 0xFF) * (1 - a)), b = Math.round((glass & 0xFF) * a + (c & 0xFF) * (1 - a));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** The colour where a ray meets one block, or 0 when it goes past or through a hole in its picture. */
    private static int hit(Skins.Skin skin, double ox, double oy, double oz, double dx, double dy, double dz, double ix, double iy, double iz, double t, int axis) {
        if (skin.boxes() == null) return colour(skin, ox + dx * t, oy + dy * t, oz + dz * t, side(axis, dx, dy, dz));
        double best = Double.MAX_VALUE;
        int c = 0;
        float[] b = skin.boxes();
        for (int i = 0; i < b.length; i += 6) {
            double x0 = Math.min((b[i] - ox) * ix, (b[i + 3] - ox) * ix), x1 = Math.max((b[i] - ox) * ix, (b[i + 3] - ox) * ix);
            double y0 = Math.min((b[i + 1] - oy) * iy, (b[i + 4] - oy) * iy), y1 = Math.max((b[i + 1] - oy) * iy, (b[i + 4] - oy) * iy);
            double z0 = Math.min((b[i + 2] - oz) * iz, (b[i + 5] - oz) * iz), z1 = Math.max((b[i + 2] - oz) * iz, (b[i + 5] - oz) * iz);
            double in = Math.max(x0, Math.max(y0, z0));
            if (in > Math.min(x1, Math.min(y1, z1)) || in >= best) continue;
            int now = colour(skin, ox + dx * in, oy + dy * in, oz + dz * in, side(x0 >= y0 && x0 >= z0 ? 0 : y0 >= z0 ? 1 : 2, dx, dy, dz));
            if (now == 0) continue;
            best = in;
            c = now;
        }
        return c;
    }

    private static int side(int axis, double dx, double dy, double dz) {
        return axis == 0 ? dx > 0 ? 4 : 5 : axis == 1 ? dy > 0 ? 0 : 1 : dz > 0 ? 2 : 3;
    }

    private static int colour(Skins.Skin skin, double x, double y, double z, int side) {
        double u = switch (side) {
            case 2 -> 1 - x;
            case 5 -> 1 - z;
            case 4 -> z;
            default -> x;
        };
        double v = side < 2 ? side == 1 ? z : 1 - z : 1 - y;
        int[] picture = skin.sides()[side];
        int c = picture == null ? skin.plain() : picture[Math.clamp((int) (v * 16), 0, 15) * 16 + Math.clamp((int) (u * 16), 0, 15)];
        if (c >>> 24 < 60) return 0;
        float l = LIGHT[side];
        return 0xFF000000 | Math.round((c >> 16 & 0xFF) * l) << 16 | Math.round((c >> 8 & 0xFF) * l) << 8 | Math.round((c & 0xFF) * l);
    }
}

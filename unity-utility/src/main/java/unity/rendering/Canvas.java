package unity.rendering;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import unity.UnityClient;
import unity.modules.utility.NameHider;
import unity.rendering.fonts.Face;
import unity.rendering.fonts.FontAtlas;

/**
 * Unity's 2D drawing. Coordinates are in units chosen by whoever opens it (see {@link #begin}), mapped
 * straight to physical pixels, so edges are placed and smoothed per pixel at every GUI scale. Clipping
 * is done on the shapes themselves: exact, and it never splits the batch.
 *
 * <p>Angles don't exist here beyond {@link #line} and {@link #poly}; everything else is an upright box.
 */
public final class Canvas {
    private static final int FILL = 0, STROKE = 1, SOFT = 2, GLYPH = 3, MOON = 4, FLAT = 5, GLASS = 6, ARC = 7;
    /** Pictures are cut to a fraction of a texel this fine. */
    private static final int TEXEL = 64;
    private static final Canvas INSTANCE = new Canvas();

    private GuiGraphics g;
    private CanvasBatch batch;
    private float guiScale;
    /** Units to physical pixels: p = u * scale + offset. */
    private float scale, tx, ty;
    private float alpha = 1;
    private float clipX0, clipY0, clipX1, clipY1;
    private final Deque<float[]> clips = new ArrayDeque<>();
    private final Deque<float[]> transforms = new ArrayDeque<>();
    private final Deque<Float> alphas = new ArrayDeque<>();

    // The polygon being clipped: x, y, u, v and four colour channels per corner.
    private float[] poly = new float[8 * 16];
    private float[] next = new float[8 * 16];

    private Canvas() {}

    /** Opens the canvas for a frame's drawing, {@code unit} physical pixels to the unit. */
    public static Canvas begin(GuiGraphics g, float unit) {
        Canvas c = INSTANCE;
        c.g = g;
        c.guiScale = UnityClient.mc().getWindow().getGuiScale();
        c.scale = unit;
        c.tx = c.ty = 0;
        c.alpha = 1;
        c.clips.clear();
        c.transforms.clear();
        c.alphas.clear();
        c.clipX0 = c.clipY0 = -1e6f;
        c.clipX1 = c.clipY1 = 1e6f;
        c.batch = null;
        return c;
    }

    /** Hands what's been drawn to Minecraft. Later drawing goes on top. */
    public void flush() {
        if (batch != null && batch.quads > 0) {
            batch.finish();
            g.guiRenderState.submitGuiElement(batch);
        }
        batch = null;
    }

    public static void frameDone() {
        CanvasBatch.recycle();
    }

    // ------------------------------------------------------------ state

    public void push(float x, float y, float by) {
        transforms.push(new float[] {scale, tx, ty});
        tx += x * scale;
        ty += y * scale;
        scale *= by;
    }

    public void pop() {
        float[] t = transforms.pop();
        scale = t[0];
        tx = t[1];
        ty = t[2];
    }

    public void pushAlpha(float by) {
        alphas.push(alpha);
        alpha *= Math.max(0, Math.min(1, by));
    }

    public void popAlpha() {
        alpha = alphas.pop();
    }

    /** Limits drawing to a box, within any limit already set. */
    public void clip(float x, float y, float w, float h) {
        clips.push(new float[] {clipX0, clipY0, clipX1, clipY1});
        clipX0 = Math.max(clipX0, x * scale + tx);
        clipY0 = Math.max(clipY0, y * scale + ty);
        clipX1 = Math.min(clipX1, (x + w) * scale + tx);
        clipY1 = Math.min(clipY1, (y + h) * scale + ty);
    }

    public void unclip() {
        float[] c = clips.pop();
        clipX0 = c[0];
        clipY0 = c[1];
        clipX1 = c[2];
        clipY1 = c[3];
    }

    /** Whether any of a box would be drawn: skip laying out what's scrolled away. */
    public boolean visible(float x, float y, float w, float h) {
        return (x + w) * scale + tx > clipX0 && x * scale + tx < clipX1 && (y + h) * scale + ty > clipY0 && y * scale + ty < clipY1;
    }

    /** One physical pixel, in units. */
    public float pixel() {
        return 1 / scale;
    }

    public float scale() {
        return scale;
    }

    // ------------------------------------------------------------ shapes

    public void rect(float x, float y, float w, float h, float radius, int color) {
        box(x, y, w, h, radius, 0, FILL, color, color, color, color);
    }

    /** Corner colours clockwise from the top left. */
    public void gradient(float x, float y, float w, float h, float radius, int tl, int tr, int br, int bl) {
        box(x, y, w, h, radius, 0, FILL, tl, tr, br, bl);
    }

    public void gradientV(float x, float y, float w, float h, float radius, int top, int bottom) {
        box(x, y, w, h, radius, 0, FILL, top, top, bottom, bottom);
    }

    public void gradientH(float x, float y, float w, float h, float radius, int left, int right) {
        box(x, y, w, h, radius, 0, FILL, left, right, right, left);
    }

    /**
     * Frosted glass: the blurred world through a tint, whose opacity says how much it hides. With the blur off
     * it's a plain panel, solid enough to read on.
     */
    public void glass(float x, float y, float w, float h, float radius, int top, int bottom) {
        if (alpha <= 0) return;
        if (Backdrop.on()) box(x, y, w, h, radius, Math.min(1, alpha) * 128, GLASS, top, top, bottom, bottom);
        else gradientV(x, y, w, h, radius, solid(top), solid(bottom));
    }

    private static int solid(int tint) {
        return tint & 0xFFFFFF | Math.max(tint >>> 24, 0xEC) << 24;
    }

    /** Part of a ring with round ends. {@code from} and {@code turn} are in full turns, clockwise from the top. */
    public void arc(float cx, float cy, float radius, float width, float from, float turn, int color) {
        arc(cx, cy, radius, width, from, turn, color, false);
    }

    public interface Where {
        boolean at(float x, float y);
    }

    /** A ring of short dashes, for something that isn't certain. Dashes where {@code inside} says no are left out. */
    public void dashes(float cx, float cy, float radius, float width, int color, Where inside) {
        int n = Math.max(6, Math.min(120, Math.round(radius * 6.28f / 7)));
        double step = Math.PI * 2 / n;
        for (int i = 0; i < n; i++) {
            double a = i * step, b = a + step * 0.55;
            float x0 = cx + (float) Math.cos(a) * radius, y0 = cy + (float) Math.sin(a) * radius, x1 = cx + (float) Math.cos(b) * radius, y1 = cy + (float) Math.sin(b) * radius;
            if (inside.at(x0, y0) && inside.at(x1, y1)) line(x0, y0, x1, y1, width, color);
        }
    }

    /** An arc that fades in from nothing at its start, like the tail of a comet. */
    public void comet(float cx, float cy, float radius, float width, float from, float turn, int color) {
        arc(cx, cy, radius, width, from, turn, color, true);
    }

    private void arc(float cx, float cy, float radius, float width, float from, float turn, int color, boolean tail) {
        if (turn <= 0) return;
        if (turn >= 1 && !tail) {
            ring(cx, cy, radius, width, color);
            return;
        }
        float r = radius * scale, px = cx * scale + tx, py = cy * scale + ty, e = r + 1, full = (float) (Math.PI * 2);
        float thick = Math.max(1, width * scale);
        emit(px - e, py - e, px + e, py + e, -e, -e, e, e, color, color, color, color,
            (from - (float) Math.floor(from)) * full * 64, Math.min(1, turn) * full * 64, r, tail ? -thick : thick, ARC);
    }

    /** An outline just inside the box, never thinner than a pixel. */
    public void stroke(float x, float y, float w, float h, float radius, float width, int color) {
        box(x, y, w, h, radius, Math.max(1, width * scale), STROKE, color, color, color, color);
    }

    public void strokeV(float x, float y, float w, float h, float radius, float width, int top, int bottom) {
        box(x, y, w, h, radius, Math.max(1, width * scale), STROKE, top, top, bottom, bottom);
    }

    /** A soft shadow (or, in a bright colour, a glow) around a box. */
    public void shadow(float x, float y, float w, float h, float radius, float softness, int color) {
        box(x, y, w, h, radius, softness * scale, SOFT, color, color, color, color);
    }

    /** A soft round light, gone at {@code radius}. */
    public void glow(float cx, float cy, float radius, int color) {
        float r = radius * 0.5f;
        box(cx - r, cy - r, r * 2, r * 2, r, r * scale, SOFT, color, color, color, color);
    }

    public void circle(float cx, float cy, float radius, int color) {
        rect(cx - radius, cy - radius, radius * 2, radius * 2, radius, color);
    }

    public void ring(float cx, float cy, float radius, float width, int color) {
        stroke(cx - radius, cy - radius, radius * 2, radius * 2, radius, width, color);
    }

    /** A square standing on its corner. */
    public void diamond(float cx, float cy, float radius, int color) {
        if (color >>> 24 == 0 || alpha <= 0) return;
        final float d = 0.70710677f;
        float x = cx * scale + tx, y = cy * scale + ty, h = radius * scale * d, e = h + 1;
        rotated(0, x, y, d, d, -e, -e, color);
        rotated(1, x, y, d, d, -e, e, color);
        rotated(2, x, y, d, d, e, e, color);
        rotated(3, x, y, d, d, e, -e, color);
        emitPolygon(4, h, h, Math.min(h, 0.7f * scale), 0, FILL);
    }

    /** Unity's moon: {@code phase} 0 is a thin crescent, 1 is full. */
    public void moon(float cx, float cy, float radius, float phase, int color) {
        float r = radius * scale;
        float offset = r * (0.42f + phase * 1.75f);
        float px = cx * scale + tx, py = cy * scale + ty, e = r + 1;
        emit(px - e, py - e, px + e, py + e, -e, -e, e, e, color, color, color, color, r, r, r, offset, MOON);
    }

    private void box(float x, float y, float w, float h, float radius, float param, int mode, int tl, int tr, int br, int bl) {
        if (w <= 0 || h <= 0) return;
        float x0 = x * scale + tx, y0 = y * scale + ty, x1 = (x + w) * scale + tx, y1 = (y + h) * scale + ty;
        if (mode != SOFT) {
            // Whole pixels keep straight edges crisp; a hairline still shows as one pixel.
            x0 = Math.round(x0);
            y0 = Math.round(y0);
            x1 = Math.max(x0 + 1, Math.round(x1));
            y1 = Math.max(y0 + 1, Math.round(y1));
        }
        float hw = (x1 - x0) / 2, hh = (y1 - y0) / 2, r = Math.min(radius * scale, Math.min(hw, hh));
        float grow = mode == SOFT ? param + 1 : radius > 0 ? 1 : 0;
        emit(x0 - grow, y0 - grow, x1 + grow, y1 + grow, -hw - grow, -hh - grow, hw + grow, hh + grow, tl, tr, br, bl, hw, hh, r, param, mode);
    }

    /** An upright quad in physical pixels, clipped, with its shape's parameters. */
    private void emit(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1,
                      int tl, int tr, int br, int bl, float hw, float hh, float p0, float p1, int mode) {
        boolean glass = mode == GLASS;
        if (((tl | tr | br | bl) >>> 24) == 0 && !glass || alpha <= 0 || x1 <= clipX0 || x0 >= clipX1 || y1 <= clipY0 || y0 >= clipY1) return;
        if (glass) batch().glass = true;
        else {
            tl = faded(tl);
            tr = faded(tr);
            br = faded(br);
            bl = faded(bl);
        }
        if (x0 >= clipX0 && x1 <= clipX1 && y0 >= clipY0 && y1 <= clipY1) {
            CanvasBatch b = batch();
            b.quad(eighths(hw), eighths(hh), eighths(p0), eighths(p1), mode);
            float s = 1 / guiScale;
            b.vertex(0, x0 * s, y0 * s, u0, v0, tl);
            b.vertex(1, x0 * s, y1 * s, u0, v1, bl);
            b.vertex(2, x1 * s, y1 * s, u1, v1, br);
            b.vertex(3, x1 * s, y0 * s, u1, v0, tr);
            return;
        }
        corner(0, x0, y0, u0, v0, tl);
        corner(1, x0, y1, u0, v1, bl);
        corner(2, x1, y1, u1, v1, br);
        corner(3, x1, y0, u1, v0, tr);
        emitPolygon(4, hw, hh, p0, p1, mode);
    }

    private void corner(int i, float x, float y, float u, float v, int color) {
        int o = i * 8;
        poly[o] = x;
        poly[o + 1] = y;
        poly[o + 2] = u;
        poly[o + 3] = v;
        for (int k = 0; k < 4; k++) poly[o + 4 + k] = color >>> (k * 8) & 255;
    }

    /** Clips the polygon in {@link #poly} to the current box and adds what's left as quads. */
    private void emitPolygon(int n, float hw, float hh, float p0, float p1, int mode) {
        n = cut(n, 0, clipX0, 1);
        n = cut(n, 0, clipX1, -1);
        n = cut(n, 1, clipY0, 1);
        n = cut(n, 1, clipY1, -1);
        CanvasBatch b = batch();
        for (int i = 1; i + 1 < n; i += 2) {
            b.quad(eighths(hw), eighths(hh), eighths(p0), eighths(p1), mode);
            put(b, 0, 0);
            put(b, 1, i);
            put(b, 2, i + 1);
            put(b, 3, i + 2 < n ? i + 2 : 0);
        }
    }

    private void put(CanvasBatch b, int corner, int i) {
        int o = i * 8, color = 0;
        for (int k = 0; k < 4; k++) color |= Math.round(poly[o + 4 + k]) << (k * 8);
        b.vertex(corner, poly[o] / guiScale, poly[o + 1] / guiScale, poly[o + 2], poly[o + 3], color);
    }

    /** Sutherland–Hodgman against one edge: keeps the side where {@code (value - limit) * sign >= 0}. */
    private int cut(int n, int axis, float limit, int sign) {
        int out = 0;
        for (int i = 0; i < n; i++) {
            int a = i * 8, b = (i + 1) % n * 8;
            float da = (poly[a + axis] - limit) * sign, db = (poly[b + axis] - limit) * sign;
            if (da >= 0) System.arraycopy(poly, a, next, out++ * 8, 8);
            if (da >= 0 != db >= 0) {
                float t = da / (da - db);
                for (int k = 0; k < 8; k++) next[out * 8 + k] = poly[a + k] + (poly[b + k] - poly[a + k]) * t;
                out++;
            }
        }
        float[] swap = poly;
        poly = next;
        next = swap;
        return out;
    }

    private static int eighths(float pixels) {
        return Math.max(-32768, Math.min(32767, Math.round(pixels * 8)));
    }

    private int faded(int color) {
        return alpha >= 1 ? color : color & 0xFFFFFF | Math.round((color >>> 24) * alpha) << 24;
    }

    private CanvasBatch batch() {
        if (batch == null) batch = CanvasBatch.take();
        return batch;
    }

    /** A line with round ends. */
    public void line(float ax, float ay, float bx, float by, float width, int color) {
        line(ax, ay, bx, by, width, color, color);
    }

    public void line(float ax, float ay, float bx, float by, float width, int from, int to) {
        float x0 = ax * scale + tx, y0 = ay * scale + ty, x1 = bx * scale + tx, y1 = by * scale + ty;
        float dx = x1 - x0, dy = y1 - y0, length = (float) Math.sqrt(dx * dx + dy * dy);
        float half = Math.max(1, width * scale) / 2;
        if (length < 1e-3f) {
            dx = 1;
            dy = 0;
        } else {
            dx /= length;
            dy /= length;
        }
        float cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, hw = length / 2 + half, hh = half, ex = hw + 1, ey = hh + 1;
        if ((from | to) >>> 24 == 0 || alpha <= 0) return;
        rotated(0, cx, cy, dx, dy, -ex, -ey, from);
        rotated(1, cx, cy, dx, dy, -ex, ey, from);
        rotated(2, cx, cy, dx, dy, ex, ey, to);
        rotated(3, cx, cy, dx, dy, ex, -ey, to);
        emitPolygon(4, hw, hh, half, 0, FILL);
    }

    private void rotated(int i, float cx, float cy, float dx, float dy, float u, float v, int color) {
        corner(i, cx + dx * u - dy * v, cy + dy * u + dx * v, u, v, faded(color));
    }

    /** A filled convex shape of up to 8 corners (x, y pairs). Its edges aren't smoothed. */
    public void poly(int color, float... xy) {
        for (int i = 0; i < xy.length / 2; i++) corner(i, xy[i * 2] * scale + tx, xy[i * 2 + 1] * scale + ty, 0, 0, faded(color));
        emitPolygon(xy.length / 2, 0, 0, 0, 0, FLAT);
    }

    /**
     * A band along a curve, as wide as it's told at each point and fading out beside that. With a wide fade it's a glow.
     *
     * @param width all of it, without the fade
     * @param fade  how far it takes to vanish on either side; a pixel smooths the edge
     */
    public void ribbon(float[] x, float[] y, float[] width, int[] colors, float fade) {
        int n = x.length;
        float[] nx = new float[n], ny = new float[n];
        for (int i = 0; i < n; i++) {
            float dx = x[Math.min(n - 1, i + 1)] - x[Math.max(0, i - 1)], dy = y[Math.min(n - 1, i + 1)] - y[Math.max(0, i - 1)], l = Math.max(1e-4f, (float) Math.sqrt(dx * dx + dy * dy));
            nx[i] = -dy / l;
            ny[i] = dx / l;
        }
        for (int i = 0; i + 1 < n; i++) {
            float a = width[i] / 2, b = width[i + 1] / 2;
            band(x, y, nx, ny, i, -a, a, -b, b, colors[i], colors[i], colors[i + 1], colors[i + 1]);
            int from = colors[i] & 0xFFFFFF, to = colors[i + 1] & 0xFFFFFF;
            band(x, y, nx, ny, i, -a - fade, -a, -b - fade, -b, from, colors[i], colors[i + 1], to);
            band(x, y, nx, ny, i, a, a + fade, b, b + fade, colors[i], from, to, colors[i + 1]);
        }
    }

    /** Between two points of a ribbon, from {@code a0} to {@code a1} beside the first and {@code b0} to {@code b1} beside the second. */
    private void band(float[] x, float[] y, float[] nx, float[] ny, int i, float a0, float a1, float b0, float b1, int ca0, int ca1, int cb1, int cb0) {
        if (((ca0 | ca1 | cb0 | cb1) >>> 24) == 0) return;
        spot(0, x[i] + nx[i] * a0, y[i] + ny[i] * a0, ca0);
        spot(1, x[i] + nx[i] * a1, y[i] + ny[i] * a1, ca1);
        spot(2, x[i + 1] + nx[i + 1] * b1, y[i + 1] + ny[i + 1] * b1, cb1);
        spot(3, x[i + 1] + nx[i + 1] * b0, y[i + 1] + ny[i + 1] * b0, cb0);
        emitPolygon(4, 0, 0, 0, 0, FLAT);
    }

    /** A filled triangle whose sides fade out over a little way, all but the one from its last corner to its first. */
    public void wedge(float ax, float ay, float bx, float by, float cx, float cy, float fade, int color) {
        spot(0, ax, ay, color);
        spot(1, bx, by, color);
        spot(2, cx, cy, color);
        emitPolygon(3, 0, 0, 0, 0, FLAT);
        float side = Math.signum((bx - ax) * (cy - ay) - (by - ay) * (cx - ax));
        edge(ax, ay, bx, by, side * fade, color);
        edge(bx, by, cx, cy, side * fade, color);
    }

    private void edge(float ax, float ay, float bx, float by, float fade, int color) {
        float dx = bx - ax, dy = by - ay, l = Math.max(1e-4f, (float) Math.sqrt(dx * dx + dy * dy)), ox = dy / l * fade, oy = -dx / l * fade;
        spot(0, ax, ay, color);
        spot(1, bx, by, color);
        spot(2, bx + ox, by + oy, color & 0xFFFFFF);
        spot(3, ax + ox, ay + oy, color & 0xFFFFFF);
        emitPolygon(4, 0, 0, 0, 0, FLAT);
    }

    private void spot(int i, float x, float y, int color) {
        corner(i, x * scale + tx, y * scale + ty, 0, 0, faded(color));
    }

    // ------------------------------------------------------------ text

    /** Text standing on a baseline. Returns its width. */
    public float text(Face face, float size, String text, float x, float baseline, int color) {
        text = NameHider.shown(text);
        if (!FontAtlas.get().covers(face, text)) return fallback(size, text, x, baseline, color);
        float px = size * scale, pen = x * scale + tx, base = Math.round(baseline * scale + ty), start = pen;
        FontAtlas atlas = FontAtlas.get();
        float range = atlas.range * px;
        for (int i = 0; i < text.length(); i++) {
            FontAtlas.Glyph glyph = atlas.glyph(face, text.charAt(i));
            glyph(glyph, pen, base, px, range, color);
            pen += glyph.advance() * px;
        }
        return (pen - start) / scale;
    }

    private void glyph(FontAtlas.Glyph glyph, float pen, float base, float px, float range, int color) {
        if (glyph.x1() <= glyph.x0()) return;
        // Small text loses weight to smoothing; a touch of extra weight puts it back.
        float weight = px < 22 ? 0.1f : 0;
        emit(pen + glyph.x0() * px, base + glyph.y0() * px, pen + glyph.x1() * px, base + glyph.y1() * px,
            glyph.u0(), glyph.v0(), glyph.u1(), glyph.v1(), color, color, color, color, 0, 0, range, weight, GLYPH);
    }

    /** Characters outside the atlas (other scripts) go through Minecraft's font at the same height. */
    private float fallback(float size, String text, float x, float baseline, int color) {
        flush();
        float by = size / 9f * 1.05f, k = by * scale / guiScale;
        g.pose().pushMatrix();
        g.pose().translate((x * scale + tx) / guiScale, (baseline * scale + ty) / guiScale - 7 * k);
        g.pose().scale(k, k);
        boolean clipped = clipX0 > -1e6f;
        if (clipped) scissor();
        g.drawString(UnityClient.mc().font, text, 0, 0, faded(color), false);
        if (clipped) g.disableScissor();
        g.pose().popMatrix();
        return UnityClient.mc().font.width(text) * by;
    }

    private void scissor() {
        g.pose().pushMatrix();
        g.pose().identity();
        g.enableScissor((int) Math.floor(clipX0 / guiScale), (int) Math.floor(clipY0 / guiScale), (int) Math.ceil(clipX1 / guiScale), (int) Math.ceil(clipY1 / guiScale));
        g.pose().popMatrix();
    }

    public float width(Face face, float size, String text) {
        text = NameHider.shown(text);
        FontAtlas atlas = FontAtlas.get();
        float em = 0;
        for (int i = 0; i < text.length(); i++) {
            FontAtlas.Glyph glyph = atlas.glyph(face, text.charAt(i));
            if (glyph == null) return UnityClient.mc().font.width(text) * size / 9f * 1.05f;
            em += glyph.advance();
        }
        return em * size;
    }

    /** Text with its capitals centred on {@code cy}. */
    public float textMid(Face face, float size, String text, float x, float cy, int color) {
        return text(face, size, text, x, cy + FontAtlas.get().cap(face) * size / 2, color);
    }

    public void textCentered(Face face, float size, String text, float cx, float cy, int color) {
        textMid(face, size, text, cx - width(face, size, text) / 2, cy, color);
    }

    public void textRight(Face face, float size, String text, float right, float cy, int color) {
        textMid(face, size, text, right - width(face, size, text), cy, color);
    }

    /** Text with extra space between its letters, in ems, for small capitals. Returns its width. */
    public float spaced(Face face, float size, String text, float x, float cy, float tracking, int color) {
        text = NameHider.shown(text);
        FontAtlas atlas = FontAtlas.get();
        if (!atlas.covers(face, text)) return textMid(face, size, text, x, cy, color);
        float px = size * scale, pen = x * scale + tx, base = Math.round((cy + atlas.cap(face) * size / 2) * scale + ty), start = pen;
        for (int i = 0; i < text.length(); i++) {
            FontAtlas.Glyph glyph = atlas.glyph(face, text.charAt(i));
            glyph(glyph, pen, base, px, atlas.range * px, color);
            pen += (glyph.advance() + tracking) * px;
        }
        return (pen - start) / scale - tracking * size;
    }

    public float spacedWidth(Face face, float size, String text, float tracking) {
        text = NameHider.shown(text);
        return width(face, size, text) + Math.max(0, text.length() - 1) * tracking * size;
    }

    /** Text shortened with an ellipsis to fit a width. */
    public String fit(Face face, float size, String text, float max) {
        return fit(face, size, text, max, 0);
    }

    public String fit(Face face, float size, String text, float max, float tracking) {
        // Before it's cut off: half a name isn't recognised any more.
        text = NameHider.shown(text);
        if (spacedWidth(face, size, text, tracking) <= max) return text;
        int end = text.length();
        while (end > 0 && spacedWidth(face, size, text.substring(0, end) + "…", tracking) > max) end--;
        return text.substring(0, end).stripTrailing() + "…";
    }

    /** Draws text broken over lines; returns the height used. */
    public float wrapped(Face face, float size, String text, float x, float top, float width, float lineHeight, int color) {
        float y = top;
        for (String line : wrap(face, size, text, width)) {
            textMid(face, size, line, x, y + lineHeight / 2, color);
            y += lineHeight;
        }
        return y - top;
    }

    public java.util.List<String> wrap(Face face, float size, String text, float width) {
        return wrap(face, size, text, width, 0);
    }

    public java.util.List<String> wrap(Face face, float size, String text, float width, float tracking) {
        text = NameHider.shown(text);
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (text.indexOf('\n') >= 0) {
            for (String part : text.split("\n")) lines.addAll(wrap(face, size, part, width, tracking));
            return lines;
        }
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && spacedWidth(face, size, candidate, tracking) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        lines.add(line.toString());
        return lines;
    }

    /** An icon from the atlas, centred. */
    public void icon(String name, float cx, float cy, float size, int color) {
        FontAtlas atlas = FontAtlas.get();
        FontAtlas.Glyph glyph = atlas.icon(name);
        float px = size * scale;
        // Centred on what's drawn, not on the em box.
        float midX = (glyph.x0() + glyph.x1()) / 2 * px, midY = (glyph.y0() + glyph.y1()) / 2 * px;
        glyph(glyph, cx * scale + tx - midX, cy * scale + ty - midY, px, atlas.range * px, color);
    }

    // ------------------------------------------------------------ Minecraft's own drawing, in order with ours

    /** An item, {@code size} units square, with its count and durability bar if wanted. */
    public void item(ItemStack stack, float x, float y, float size, boolean decorations) {
        flush();
        float k = size * scale / 16 / guiScale;
        g.pose().pushMatrix();
        g.pose().translate((x * scale + tx) / guiScale, (y * scale + ty) / guiScale);
        g.pose().scale(k, k);
        g.renderItem(stack, 0, 0);
        if (decorations) g.renderItemDecorations(UnityClient.mc().font, stack, 0, 0);
        g.pose().popMatrix();
        flush();
    }

    /** One of Minecraft's interface sprites, such as an effect's icon. */
    public void sprite(Identifier sprite, float x, float y, float size) {
        flush();
        float k = size * scale / 16 / guiScale;
        g.pose().pushMatrix();
        g.pose().translate((x * scale + tx) / guiScale, (y * scale + ty) / guiScale);
        g.pose().scale(k, k);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, 0, 0, 16, 16, faded(-1));
        g.pose().popMatrix();
    }

    /** A player's face, hat included. */
    public void face(Identifier skin, float x, float y, float size) {
        image(skin, x, y, size, size, 8, 8, 8, 8, 64, 64, -1);
        image(skin, x, y, size, size, 40, 8, 8, 8, 64, 64, -1);
    }

    /** A texture, or part of one (u, v and their sizes in texels), clipped to whole GUI units. */
    public void image(Identifier texture, float x, float y, float w, float h, float u, float v, int uw, int vh, int textureW, int textureH, int color) {
        // Cut to the limits by hand: the game's own scissor only knows whole GUI units.
        float left = x * scale + tx, top = y * scale + ty, perX = uw / (w * scale), perY = vh / (h * scale);
        float x0 = Math.max(left, clipX0), y0 = Math.max(top, clipY0), x1 = Math.min(left + w * scale, clipX1), y1 = Math.min(top + h * scale, clipY1);
        if (x1 <= x0 || y1 <= y0) return;
        flush();
        g.pose().pushMatrix();
        g.pose().translate(x0 / guiScale, y0 / guiScale);
        g.pose().scale((x1 - x0) / guiScale, (y1 - y0) / guiScale);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, (u + (x0 - left) * perX) * TEXEL, (v + (y0 - top) * perY) * TEXEL, 1, 1,
            Math.max(1, Math.round((x1 - x0) * perX * TEXEL)), Math.max(1, Math.round((y1 - y0) * perY * TEXEL)), textureW * TEXEL, textureH * TEXEL, faded(color));
        g.pose().popMatrix();
    }

    public GuiGraphics graphics() {
        return g;
    }
}

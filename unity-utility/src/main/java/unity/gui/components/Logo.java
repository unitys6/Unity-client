package unity.gui.components;

import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** A faceted four-point star behind the wordmark, also used alone at HUD scale. */
public final class Logo {
    public static final float WIDTH = 78, HEIGHT = 52;

    private Logo() {}

    public static void draw(Canvas c, float cx, float cy, float size) {
        c.push(cx, cy, size);
        int ice = Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.48f);
        star(c, 0, 0, 22, 24, ice, Theme.accent());
        float font = 19, spacing = 0.075f;
        float x = -c.spacedWidth(Face.SEMIBOLD, font, "UNITY", spacing) / 2;
        c.spaced(Face.SEMIBOLD, font, "UNITY", x, 0.9f, spacing, 0xBF06112A);
        c.spaced(Face.SEMIBOLD, font, "UNITY", x, 0, spacing, 0xFFFFFFFF);
        c.pop();
    }

    public static void star(Canvas c, float x, float y, float w, float h, int ice, int blue) {
        int deep = Theme.mix(blue, 0xFF061044, 0.58f);
        float dx = w * 0.26f, dy = h * 0.26f;
        for (int side = -1; side <= 1; side += 2) {
            float edge = x + side * dx;
            int face = side < 0 ? blue : ice;
            c.poly(face, x, y-h, edge, y-dy, x, y);
            c.poly(face, x, y+h, edge, y+dy, x, y);
            c.poly(ice, x+side*w, y, edge, y-dy, x, y);
            c.poly(blue, x+side*w, y, edge, y+dy, x, y);
        }
        c.poly(deep, x, y-h, x+dx*0.65f, y, x, y+h, x-dx*0.65f, y);
        c.poly(deep, x-w*0.8f, y, x, y-dy, x+w*0.8f, y, x, y+dy);
    }
}

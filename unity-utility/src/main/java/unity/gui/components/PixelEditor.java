package unity.gui.components;

import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.setting.PixelsSetting;

/** A grid to draw a small picture in. */
final class PixelEditor {
    /** Where the mouse was in the grid the last time, so that a quick stroke has no holes. */
    private static int lastX = -1, lastY = -1;

    private PixelEditor() {}

    /** @return the height used */
    static float draw(Ui ui, String id, PixelsSetting p, float x, float y, float w, Runnable changed) {
        Canvas c = ui.c;
        float px = c.pixel(), cell = Math.max(px, (float) Math.floor(Math.min(w, 136) / p.size / px) * px), side = cell * p.size;
        float gx = Math.round((x + (w - side) / 2) / px) * px, gy = Math.round(y / px) * px;
        c.rect(gx - 3, gy - 3, side + 6, side + 6, 5, Theme.veil(0.05f));
        c.stroke(gx - 3, gy - 3, side + 6, side + 6, 5, 0.5f, Theme.veil(0.14f));
        int middle = p.size / 2, over = -1, line = -1;
        if (ui.over(gx, gy, side, side)) {
            over = (int) ((ui.mouseX - gx) / cell);
            line = (int) ((ui.mouseY - gy) / cell);
        }
        for (int row = 0; row < p.size; row++) for (int col = 0; col < p.size; col++) {
            boolean on = p.at(col, row), centre = col == middle && row == middle;
            int paint = on ? Theme.accent2() : (col + row & 1) == 0 ? Theme.veil(0.05f) : 0;
            if (centre && !on) paint = Theme.fade(Theme.accent(), 0.45f);
            if (paint != 0) c.rect(gx + col * cell, gy + row * cell, cell, cell, 0, paint);
            if (col == over && row == line) c.rect(gx + col * cell, gy + row * cell, cell, cell, 0, Theme.veil(0.25f));
        }
        boolean drawing = ui.drag(id + "/draw", gx, gy, side, side, 0), wiping = !drawing && ui.drag(id + "/wipe", gx, gy, side, side, 1);
        if (drawing || wiping) {
            int tx = (int) Math.floor((ui.mouseX - gx) / cell), ty = (int) Math.floor((ui.mouseY - gy) / cell);
            if (ui.pressedNow(0) || ui.pressedNow(1) || lastX < 0) {
                lastX = tx;
                lastY = ty;
            }
            int steps = Math.max(1, Math.max(Math.abs(tx - lastX), Math.abs(ty - lastY)));
            boolean any = false;
            for (int i = 0; i <= steps; i++) {
                int cx = Math.round(lastX + (tx - lastX) * i / (float) steps), cy = Math.round(lastY + (ty - lastY) * i / (float) steps);
                if (cx < 0 || cy < 0 || cx >= p.size || cy >= p.size || p.at(cx, cy) == drawing) continue;
                p.draw(cx, cy, drawing);
                any = true;
            }
            lastX = tx;
            lastY = ty;
            if (any) changed.run();
        }
        float by = gy + side + 7;
        if (ui.button(id + "/clear", "Clear", gx - 3, by, (side + 2) / 2, 15)) {
            p.set(new java.util.BitSet());
            changed.run();
        }
        // The left half onto the right one, since most crosshairs are the same on both sides.
        if (ui.button(id + "/mirror", "Mirror", gx + side / 2 + 2, by, (side + 2) / 2, 15)) {
            for (int row = 0; row < p.size; row++) for (int col = 0; col < p.size / 2; col++) p.draw(p.size - 1 - col, row, p.at(col, row));
            changed.run();
        }
        return by + 17 - y;
    }
}

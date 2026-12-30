package unity.gui.panels;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.exploration.DeepScan;
import unity.players.Source;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.underground.Availability;
import unity.world.underground.Clue;
import unity.world.underground.Inference;
import unity.world.underground.Section;
import unity.world.underground.ServerView;
import unity.world.underground.UndergroundIntel;
import unity.world.underground.UndergroundReport;
import unity.world.underground.Verdict;

/**
 * DeepScan's Underground tab: a cut through the world, one box per chunk section, with the depth range to
 * judge on its left and what's known about the chosen chunk on its right. "From above" shows the same
 * range over a square of chunks.
 */
final class UndergroundView {
    private static final List<String> SIDES = List.of("Facing north", "Facing west", "From above"), OVERLAYS = List.of("Terrain", "Light", "Confidence");
    private static final int MORE = 0xFFF2555A;
    private int side, overlay;
    /** The chosen chunk, or null to follow the player. */
    private int[] chosen;
    /** Chunks the picture is moved away from the chosen one. */
    private int pan;
    /** Verdicts per section or chunk, worked out twice a second. */
    private final Map<Long, Verdict> judged = new HashMap<>();
    private long judgedAt;
    private String judgedFor = "";
    private float grabbed;
    /** Highest y drawn. The sky above the ground is cut off, so the ground gets the room. */
    private int viewTop;

    private static UndergroundIntel intel() {
        return UnityClient.get().underground;
    }

    void draw(Ui ui, DeepScan module, float x, float y, float w, float h) {
        var mc = UnityClient.mc();
        if (mc.level == null || mc.player == null) {
            Page.empty(ui, "No world to look at", "Join a world first.", x, y, w, h);
            return;
        }
        if (!intel().active()) {
            Page.empty(ui, "Underground analysis is off", "It shows which chunk sections the server sent, what's in them, and what hints at players there.", x, y, w, h - 30);
            if (ui.button("under/on", "Turn on", x + w / 2 - 50, y + h / 2 + 30, 100, 19, Theme.accent())) {
                module.underground.set(true);
                module.setEnabled(true);
            }
            return;
        }
        int minY = mc.level.getMinY(), maxY = mc.level.getMaxY();
        int[] range = module.range(minY, maxY);
        int[] at = chosen != null ? chosen : new int[] {mc.player.chunkPosition().x, mc.player.chunkPosition().z};
        float panel = Math.min(236, w * 0.4f), mw = w - panel - 10;
        int next = ui.segmented("under/side", SIDES, side, x, y, mw * 0.56f, 17);
        if (next != side) {
            side = next;
            pan = 0;
        }
        overlay = ui.segmented("under/overlay", OVERLAYS, overlay, x + mw * 0.56f + 6, y, mw * 0.44f - 6, 17);
        judge(at, range);
        // Held still while a handle is dragged, so the scale doesn't slip away under the mouse.
        if (!ui.dragging("under/top") && !ui.dragging("under/bottom") && !ui.dragging("under/range") || viewTop == 0) {
            int content = minY + 63;
            for (int i = -8; i <= 8; i++) {
                UndergroundReport r = intel().report(at[0] + (side == 1 ? 0 : i), at[1] + (side == 1 ? i : 0));
                if (r != null) for (Section s : r.sections()) if (s.availability() == Availability.BLOCKS || s.availability() == Availability.SWAPPED || s.availability() == Availability.COVERED) content = Math.max(content, s.minY() + 15);
            }
            viewTop = Math.min(maxY, Math.max(content + 16, range[1] + 32));
        }
        maxY = Math.max(minY + 15, Math.min(maxY, viewTop));
        range[1] = Math.min(range[1], maxY);
        range[0] = Math.min(range[0], range[1] - 15);
        float gy = y + 23, gh = h - 23 - 26;
        depth(ui, module, x, gy, 46, gh, minY, maxY, range);
        if (side == 2) above(ui, at, range, x + 50, gy, mw - 50, gh);
        else slice(ui, at, range, minY, maxY, x + 50, gy, mw - 50, gh);
        legend(ui, x, y + h - 21, mw);
        Page.card(ui, x + mw + 10, y, panel, h);
        detail(ui, at, range, x + mw + 10, y, panel, h);
    }

    private void judge(int[] at, int[] range) {
        String now = side + "/" + at[0] + "/" + at[1] + "/" + pan + "/" + range[0] + "/" + range[1];
        if (now.equals(judgedFor) && System.currentTimeMillis() - judgedAt < 500) return;
        judgedFor = now;
        judgedAt = System.currentTimeMillis();
        judged.clear();
    }

    private Verdict verdict(int cx, int cz, int bottom, int top) {
        return judged.computeIfAbsent((cx & 0xFFFFFL) << 44 | (cz & 0xFFFFFL) << 24 | (bottom + 2048 & 0xFFFL) << 12 | top + 2048 & 0xFFFL, k -> intel().judge(cx, cz, bottom, top));
    }

    // ------------------------------------------------------------ depth

    /** The whole height of the world with a handle at each end of the chosen range. */
    private void depth(Ui ui, DeepScan module, float x, float y, float w, float h, int minY, int maxY, int[] range) {
        Canvas c = ui.c;
        float k = h / (maxY + 1 - minY), bx = x + 28, bw = 14;
        c.rect(bx, y, bw, h, 4, Theme.alpha(Theme.background(), 0xC0));
        layers(c, bx, y, bw, h, minY, maxY, 1);
        float top = y + (maxY - range[1]) * k, bottom = y + (maxY + 1 - range[0]) * k;
        c.rect(bx, top, bw, bottom - top, 3, Theme.alpha(Theme.accent(), 0x38));
        c.stroke(bx, top, bw, bottom - top, 3, 1, Theme.accent());
        // The middle moves the range as a whole.
        String middle = "under/range";
        if (bottom - top > 14) {
            if (ui.drag(middle, bx, top + 5, bw, bottom - top - 10)) {
                if (ui.pressedNow(0)) grabbed = ui.mouseY - top;
                int size = range[1] - range[0] + 1, high = snap(maxY + 1 - (ui.mouseY - grabbed - y) / k, minY);
                high = Math.max(minY + size, Math.min(maxY + 1, high));
                set(module, high - size, high - 1);
            }
            if (ui.hover(middle, bx, top + 5, bw, bottom - top - 10)) ui.tooltip("Drag to move the range");
        }
        if (handle(ui, "under/top", bx, top, bw)) set(module, range[0], Math.max(range[0] + 16, Math.min(maxY + 1, snap(maxY + 1 - (ui.mouseY - y) / k, minY))) - 1);
        if (handle(ui, "under/bottom", bx, bottom, bw)) set(module, Math.min(range[1] - 15, Math.max(minY, snap(maxY + 1 - (ui.mouseY - y) / k, minY))), range[1]);
        float ty = Math.max(y + 5, top), by = Math.min(y + h - 5, Math.max(bottom, ty + 10));
        c.textRight(Face.MONO, 7.5f, String.valueOf(range[1]), bx - 5, ty, Theme.accent2());
        c.textRight(Face.MONO, 7.5f, String.valueOf(range[0]), bx - 5, by, Theme.accent2());
        float me = y + (maxY + 1 - (float) UnityClient.mc().player.getY()) * k;
        if (me > y && me < y + h) c.poly(Theme.text(), bx + bw + 4, me - 3, bx + bw + 4, me + 3, bx + bw, me);
    }

    private static int snap(double height, int minY) {
        return minY + (int) Math.round((height - minY) / 16) * 16;
    }

    private static void set(DeepScan module, int bottom, int top) {
        module.bottom.set((double) bottom);
        module.top.set((double) top);
    }

    private static boolean handle(Ui ui, String id, float x, float y, float w) {
        boolean held = ui.drag(id, x - 3, y - 4, w + 6, 8);
        float hot = ui.ease(id, held || ui.over(x - 3, y - 4, w + 6, 8) ? 1 : 0, 18);
        ui.c.rect(x - 2, y - 2, w + 4, 4, 2, Theme.mix(Theme.accent(), Theme.text(), hot));
        return held;
    }

    /** Tints the heights where deepslate and bedrock are generated. {@code names}: written beside them too. */
    private static void layers(Canvas c, float x, float y, float w, float h, int minY, int maxY, float strength) {
        float k = h / (maxY + 1 - minY);
        String dimension = UnityClient.get().session.dimension();
        if (dimension.equals("minecraft:overworld") && minY < 0) {
            // Stone gives way to deepslate from y 8 down to 0.
            float at = y + (maxY + 1 - 8) * k;
            c.gradientV(x, at, w, 8 * k, 0, Theme.alpha(0xFF5B6BA8, 0), Theme.alpha(0xFF5B6BA8, (int) (0x70 * strength)));
            c.rect(x, at + 8 * k, w, -minY * k, 0, Theme.alpha(0xFF5B6BA8, (int) (0x70 * strength)));
        }
        if (dimension.equals("minecraft:overworld") || dimension.equals("minecraft:the_nether")) {
            c.rect(x, y + (maxY + 1 - minY - 5) * k, w, 5 * k, 0, Theme.alpha(0xFFD5DEEE, (int) (0x90 * strength)));
            if (dimension.equals("minecraft:the_nether") && maxY >= 127) c.rect(x, y + (maxY + 1 - 128) * k, w, 5 * k, 0, Theme.alpha(0xFFD5DEEE, (int) (0x90 * strength)));
        }
    }

    // ------------------------------------------------------------ the cut

    private void slice(Ui ui, int[] at, int[] range, int minY, int maxY, float x, float y, float w, float h) {
        Canvas c = ui.c;
        int rows = (maxY + 1 - minY) / 16;
        float ch = h / rows, cw = Math.max(ch * 1.25f, 15);
        int columns = Math.max(3, (int) (w / cw)) | 1;
        if (columns * cw > w + cw * 0.5f) columns -= 2;
        cw = w / columns;
        boolean north = side == 0;
        float wheel = ui.wheel(x, y, w, h);
        if (wheel != 0) pan += wheel > 0 ? -1 : 1;
        int first = (north ? at[0] : at[1]) + pan - columns / 2;
        ui.well(x, y, w, h);
        ui.clip(x, y, w, h);
        long now = System.currentTimeMillis();
        for (int i = 0; i < columns; i++) {
            int cx = north ? first + i : at[0], cz = north ? at[1] : first + i;
            intel().recall(cx, cz);
            UndergroundReport r = intel().report(cx, cz);
            boolean loaded = intel().loaded(cx, cz), pending = intel().pending(cx, cz);
            for (int s = 0; s < rows; s++) {
                int bottom = minY + s * 16;
                Section section = r == null || s >= r.sections().size() ? null : r.sections().get(s);
                Availability a = pending ? Availability.PENDING : section == null ? Availability.MISSING : loaded ? section.availability() : Availability.REMEMBERED;
                box(ui, cx, cz, bottom, section, a, pending, north, x + i * cw + 0.5f, y + (rows - 1 - s) * ch + 0.5f, cw - 1, ch - 1);
            }
            if (pending) sweep(c, x + i * cw, y, cw, h, cx + cz);
            else if (r != null && !r.remembered()) {
                // Just read: it lights up from the bottom.
                float age = (now - r.time()) / 800f;
                if (age >= 0 && age < 1) c.gradientV(x + i * cw, y, cw, h, 0, 0, Theme.fade(Theme.accent2(), 0.45f * (1 - age)));
            }
        }
        layers(c, x, y, w, h, minY, maxY, 0.32f);
        float k = h / (maxY + 1 - minY);
        // Outside the range it's dimmed: it isn't judged.
        float top = y + (maxY - range[1]) * k, low = y + (maxY + 1 - range[0]) * k;
        c.rect(x, y, w, top - y, 0, Theme.alpha(Theme.background(), 0x90));
        c.rect(x, low, w, y + h - low, 0, Theme.alpha(Theme.background(), 0x90));
        c.rect(x, top - 0.5f, w, 1, 0, Theme.alpha(Theme.accent(), 0xB0));
        c.rect(x, low - 0.5f, w, 1, 0, Theme.alpha(Theme.accent(), 0xB0));
        for (int i = 0; i < columns; i++) {
            int cx = north ? first + i : at[0], cz = north ? at[1] : first + i;
            for (Evidence e : intel().terrain(cx, cz, minY, maxY)) {
                int[] b = e.box();
                float x0 = x + (float) ((north ? b[0] : b[2]) - first * 16) / 16 * cw, x1 = x + (float) ((north ? b[3] : b[5]) + 1 - first * 16) / 16 * cw, y0 = y + (maxY - b[4]) * k, y1 = y + (maxY + 1 - b[1]) * k;
                c.stroke(x0 - 0.5f, y0 - 0.5f, Math.max(2.5f, x1 - x0) + 1, Math.max(2.5f, y1 - y0) + 1, 1, 0.75f, Theme.accent2());
            }
            for (Clue clue : intel().clues(cx, cz)) {
                mark(ui, clue, x + (float) ((north ? clue.x() : clue.z()) + 0.5 - first * 16) / 16 * cw, y + (maxY + 1 - clue.y() - 0.5f) * k);
            }
            for (Inference.Seen s : intel().players(cx, cz)) seen(ui, s, x + (float) ((north ? s.x() : s.z()) - first * 16) / 16 * cw, y + (float) (maxY + 1 - s.y() - 0.9) * k);
        }
        int column = (north ? at[0] : at[1]) - first;
        if (column >= 0 && column < columns) c.stroke(x + column * cw, y, cw, h, 2, 1.25f, Theme.accent2());
        var me = UnityClient.mc().player;
        if ((north ? me.chunkPosition().z : me.chunkPosition().x) == (north ? at[1] : at[0])) {
            float px = x + (float) ((north ? me.getX() : me.getZ()) - first * 16) / 16 * cw, py = y + (float) (maxY + 1 - me.getY() - 0.9) * k;
            c.circle(px, py, 3.4f, Theme.background());
            c.circle(px, py, 2.4f, Theme.text());
        }
        names(c, x, y, w, k, minY, maxY);
        ui.unclip();
        c.stroke(x, y, w, h, 5, 0.5f, Theme.border());
        for (int i = 0; i < columns; i++) {
            if (ui.click("under/column/" + i, x + i * cw, y, cw, h)) {
                chosen = north ? new int[] {first + i, at[1]} : new int[] {at[0], first + i};
                pan = 0;
            }
        }
        if (ui.over(x, y, w, h) && !ui.popupOpen()) {
            int i = Math.min(columns - 1, (int) ((ui.mouseX - x) / cw)), s = rows - 1 - Math.min(rows - 1, (int) ((ui.mouseY - y) / ch));
            int cx = north ? first + i : at[0], cz = north ? at[1] : first + i, bottom = minY + s * 16;
            ui.tooltip(describe(cx, cz, bottom));
        }
    }

    /** A line of light running down a column that's being read. */
    private static void sweep(Canvas c, float x, float y, float w, float h, int column) {
        float t = ((System.nanoTime() / 1_000_000 + column * 130L) % 1300) / 1300f, at = y + h * t, tail = Math.min(26, at - y);
        c.gradientV(x, at - tail, w, tail, 0, Theme.alpha(Theme.accent(), 0), Theme.alpha(Theme.accent(), 0x70));
        c.rect(x, at - 0.5f, w, 1, 0, Theme.accent2());
    }

    private static void names(Canvas c, float x, float y, float w, float k, int minY, int maxY) {
        String dimension = UnityClient.get().session.dimension();
        if (dimension.equals("minecraft:overworld") && minY < 0) name(c, "Deepslate", x + w - 5, y + (maxY + 1) * k + 6);
        if (dimension.equals("minecraft:overworld") || dimension.equals("minecraft:the_nether")) name(c, "Bedrock", x + w - 5, y + (maxY + 1 - minY) * k - 5.5f);
    }

    private static void name(Canvas c, String text, float right, float cy) {
        float w = c.width(Face.SEMIBOLD, 7, text) + 7;
        c.rect(right - w, cy - 4.5f, w, 9, 3, Theme.alpha(Theme.background(), 0xC0));
        c.textRight(Face.SEMIBOLD, 7, text, right - 3.5f, cy, Theme.text2());
    }

    private String describe(int cx, int cz, int bottom) {
        Availability a = intel().availability(cx, cz, bottom);
        UndergroundReport r = intel().report(cx, cz);
        Section s = r == null ? null : r.at(bottom);
        String text = "Chunk " + cx + ", " + cz + ", y " + bottom + " to " + (bottom + 15) + "\n";
        if (intel().pending(cx, cz)) return text + "Received, being analysed";
        text += a.label;
        if (s == null || a == Availability.MISSING) return text;
        if (a != Availability.BLANK) text += ", " + Math.round(s.open() * 100) + "% open" + (s.fluid() > 0.005f ? ", " + Math.round(s.fluid() * 100) + "% liquid" : "");
        if (!r.remembered()) text += s.blockLight() < 0 ? ". No light data" : ". Block light up to " + s.blockLight();
        Verdict v = verdict(cx, cz, bottom, bottom + 15);
        return v.level() == Verdict.Level.INSUFFICIENT ? text : text + "\n" + v.level().label + ", " + Math.round(v.confidence() * 100) + "%";
    }

    private void box(Ui ui, int cx, int cz, int bottom, Section s, Availability a, boolean pending, boolean north, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (a == Availability.MISSING || a == Availability.PENDING) {
            c.rect(x, y, w, h, 1, Theme.alpha(pending ? Theme.accent() : a.color, pending ? 0x20 : 0x55));
            // A cross for "nothing here to look at", so it can't pass for an empty cave.
            if (!pending) c.line(x + w * 0.35f, y + h * 0.7f, x + w * 0.65f, y + h * 0.3f, 0.75f, Theme.alpha(Theme.disabled(), 0x90));
            return;
        }
        if (overlay == 2) {
            Verdict v = verdict(cx, cz, bottom, bottom + 15);
            c.rect(x, y, w, h, 1, Theme.alpha(Theme.raised(), a == Availability.AIR ? 0x50 : 0xB0));
            if (v.level() != Verdict.Level.INSUFFICIENT) c.rect(x, y, w, h, 1, Theme.fade(v.level().color, 0.2f + 0.8f * v.confidence()));
            else if (!a.certain()) hatch(c, x, y, w, h, Theme.alpha(a.color, 0x60));
            return;
        }
        if (overlay == 1) {
            if (s.blockLight() < 0) hatch(c, x, y, w, h, Theme.alpha(Theme.disabled(), 0x90));
            else c.rect(x, y, w, h, 1, Theme.mix(Theme.panel(), 0xFFFFD27A, s.blockLight() / 15f * 0.85f));
            return;
        }
        switch (a) {
            case AIR -> c.rect(x, y, w, h, 1, Theme.alpha(Theme.raised(), 0x50));
            case BLANK -> {
                c.rect(x, y, w, h, 1, Theme.alpha(a.color, 0x26));
                hatch(c, x, y, w, h, Theme.alpha(a.color, 0xB0));
            }
            default -> {
                boolean old = a == Availability.REMEMBERED;
                int rock = old ? Theme.mix(Theme.panel(), Theme.text2(), 0.35f) : Theme.mix(Theme.panel(), a == Availability.SWAPPED || a == Availability.COVERED ? a.color : Theme.accent(), 0.55f - 0.2f * s.deepslate());
                c.rect(x, y, w, h, 1, Theme.fade(rock, 0.25f + 0.75f * (s.solid() + s.fluid())));
                byte[] tiles = north ? s.alongX() : s.alongZ();
                for (int i = 0; i < 16; i++) {
                    if (tiles[i] < 10) continue;
                    c.rect(x + (i & 3) * w / 4, y + (3 - (i >> 2)) * h / 4, w / 4, h / 4, 0, Theme.fade(Theme.background(), Math.min(1, tiles[i] / 60f)));
                }
                if (s.changed() > 0) c.stroke(x, y, w, h, 1, 0.75f, Clue.Kind.AWAY.color);
            }
        }
    }

    private static void hatch(Canvas c, float x, float y, float w, float h, int color) {
        for (float d = 3; d < w + h; d += 4.5f) {
            float x0 = Math.max(0, d - h), x1 = Math.min(w, d);
            c.line(x + x0, y + d - x0, x + x1, y + d - x1, 0.6f, color);
        }
    }

    private void mark(Ui ui, Clue clue, float x, float y) {
        float fresh = (float) Math.min(1, clue.strength(System.currentTimeMillis()) / clue.kind().weight);
        ui.c.rect(x - 2.5f, y - 2.5f, 5, 5, 1.2f, Theme.alpha(Theme.background(), 0xC0));
        ui.c.rect(x - 1.8f, y - 1.8f, 3.6f, 3.6f, 0.8f, clue.kind().faded(0.35f + 0.65f * fresh));
    }

    private void seen(Ui ui, Inference.Seen s, float x, float y) {
        if (s.source() == Source.HISTORICAL) ui.c.circle(x, y, 1.6f, Theme.alpha(Verdict.Level.HISTORICAL.color, 0xA0));
        else {
            ui.c.circle(x, y, 4, Theme.background());
            ui.c.ring(x, y, 3.4f, 1.2f, s.source().color);
            ui.c.circle(x, y, 1.6f, s.source().color);
        }
    }

    // ------------------------------------------------------------ from above

    private void above(Ui ui, int[] at, int[] range, float x, float y, float w, float h) {
        Canvas c = ui.c;
        int n = 17;
        float cell = Math.min(w, h) / n, gx = x + (w - cell * n) / 2, gy = y + (h - cell * n) / 2;
        ui.well(x, y, w, h);
        c.stroke(x, y, w, h, 5, 0.5f, Theme.border());
        for (int i = 0; i < n * n; i++) {
            int cx = at[0] + i % n - n / 2, cz = at[1] + i / n - n / 2;
            intel().recall(cx, cz);
            float bx = gx + i % n * cell + 0.5f, by = gy + i / n * cell + 0.5f, s = cell - 1;
            UndergroundReport r = intel().report(cx, cz);
            Inference.Coverage cover = intel().coverage(cx, cz, range[0], range[1]);
            Verdict v = verdict(cx, cz, range[0], range[1]);
            if (r == null || cover.missing() == cover.total() || cover.pending() > 0) c.rect(bx, by, s, s, 1.5f, Theme.alpha(intel().pending(cx, cz) ? Theme.accent() : Availability.MISSING.color, 0x40));
            else if (overlay == 1) {
                int light = -1;
                for (Section q : r.sections()) if (q.minY() <= range[1] && q.minY() + 15 >= range[0]) light = Math.max(light, q.blockLight());
                if (light < 0) hatch(c, bx, by, s, s, Theme.alpha(Theme.disabled(), 0x90));
                else c.rect(bx, by, s, s, 1.5f, Theme.mix(Theme.panel(), 0xFFFFD27A, light / 15f * 0.85f));
            } else if (overlay == 2) c.rect(bx, by, s, s, 1.5f, v.level() == Verdict.Level.INSUFFICIENT ? Theme.raised() : Theme.fade(v.level().color, 0.2f + 0.8f * v.confidence()));
            else {
                double open = r.sections().stream().filter(q -> q.minY() <= range[1] && q.minY() + 15 >= range[0]).mapToDouble(Section::open).average().orElse(0);
                Availability unlike = r.sections().stream().filter(q -> q.minY() <= range[1] && q.minY() + 15 >= range[0]).map(Section::availability).filter(q -> q == Availability.SWAPPED || q == Availability.COVERED).findFirst().orElse(null);
                int rock = cover.remembered() > 0 ? Theme.mix(Theme.panel(), Theme.text2(), 0.35f) : Theme.mix(Theme.panel(), unlike != null ? unlike.color : Theme.accent(), 0.55f);
                c.rect(bx, by, s, s, 1.5f, Theme.mix(rock, Theme.background(), (float) Math.min(0.9, open * 2.2)));
                if (cover.blank() > 0) hatch(c, bx, by, s, s, Theme.alpha(Availability.BLANK.color, 0xB0));
            }
            for (Clue clue : intel().clues(cx, cz)) if (clue.y() >= range[0] && clue.y() <= range[1]) mark(ui, clue, bx + ((clue.x() & 15) + 0.5f) / 16 * s, by + ((clue.z() & 15) + 0.5f) / 16 * s);
            for (Inference.Seen p : intel().players(cx, cz)) if (p.y() >= range[0] && p.y() <= range[1]) seen(ui, p, bx + (float) (p.x() - cx * 16) / 16 * s, by + (float) (p.z() - cz * 16) / 16 * s);
            if (ui.click("under/cell/" + i, bx, by, s, s)) chosen = new int[] {cx, cz};
            if (ui.over(bx, by, s, s)) {
                ui.tooltip("Chunk " + cx + ", " + cz + "\n" + cover.known() + " of " + cover.total() + " sections received\n" + v.level().label + (v.confidence() > 0 ? ", " + Math.round(v.confidence() * 100) + "%" : ""));
            }
        }
        float mid = n / 2 * cell;
        c.stroke(gx + mid, gy + mid, cell, cell, 2, 1.25f, Theme.accent2());
    }

    // ------------------------------------------------------------ legend

    private void legend(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        float lx = x, ly = y + 5;
        if (overlay == 2) {
            for (Verdict.Level l : Verdict.Level.values()) lx = entry(ui, l.label, l.meaning, l.color, false, lx, ly);
        } else if (overlay == 1) {
            c.gradientH(x, ly - 3, 60, 6, 2, Theme.panel(), Theme.mix(Theme.panel(), 0xFFFFD27A, 0.85f));
            c.textMid(Face.REGULAR, 7.5f, "Brightest light from blocks, 0 to 15. Hatched: no light data sent", x + 66, ly, Theme.text2());
        } else for (Availability a : Availability.values()) if (a != Availability.PENDING) lx = entry(ui, a == Availability.SWAPPED ? "Swapped" : a == Availability.COVERED ? "Shapes only" : a.label, a.meaning, a.color, a == Availability.BLANK, lx, ly);
        lx = x;
        ly += 12;
        for (String[] m : new String[][] {{"Clue", "Something the server let through that players cause"}, {"Shape", "A tunnel, room or other finding in the terrain"}, {"Seen earlier", "Where a player was once in view"}, {"Player now", "In view, or in your own server's feed"}}) {
            if (m[0].equals("Clue")) c.rect(lx + 1, ly - 2, 4, 4, 1, MORE);
            else if (m[0].equals("Shape")) c.stroke(lx, ly - 3, 6, 6, 1, 0.75f, Theme.accent2());
            else if (m[0].equals("Seen earlier")) c.circle(lx + 3, ly, 1.6f, Verdict.Level.HISTORICAL.color);
            else c.ring(lx + 3, ly, 2.8f, 1.1f, Verdict.Level.CONFIRMED.color);
            float tw = c.textMid(Face.REGULAR, 7.5f, m[0], lx + 9, ly, Theme.text2());
            if (ui.over(lx, ly - 6, tw + 10, 12)) ui.tooltip(m[1]);
            lx += tw + 18;
        }
        if (pan != 0 && ui.button("under/centre", "Centre", x + w - 48, y + 9, 48, 13)) pan = 0;
    }

    private static float entry(Ui ui, String label, String meaning, int color, boolean hatched, float x, float y) {
        if (hatched) hatch(ui.c, x, y - 3.5f, 7, 7, color);
        else ui.c.rect(x, y - 3.5f, 7, 7, 2, color);
        float tw = ui.c.textMid(Face.REGULAR, 7.5f, label, x + 10, y, Theme.text2());
        if (ui.over(x, y - 6, tw + 10, 12)) ui.tooltip(meaning);
        return x + tw + 18;
    }

    // ------------------------------------------------------------ the chosen chunk

    private void detail(Ui ui, int[] at, int[] range, float x, float y, float w, float h) {
        Canvas c = ui.c;
        UndergroundReport r = intel().report(at[0], at[1]);
        Verdict v = verdict(at[0], at[1], range[0], range[1]);
        float ix = x + 12, iw = w - 26, ty = ui.beginScroll("under/detail", x, y + 1, w, h - 30), start = ty;
        c.textMid(Face.SEMIBOLD, 10.5f, "Chunk " + at[0] + ", " + at[1], ix, ty + 15, Theme.text());
        c.textMid(Face.REGULAR, 7.5f, "y " + range[0] + " to " + range[1], ix + c.width(Face.SEMIBOLD, 10.5f, "Chunk " + at[0] + ", " + at[1]) + 7, ty + 15.5f, Theme.text2());
        if (chosen != null && ui.icon("under/me", "navigation", ix + iw - 6, ty + 15, 9, "Follow the chunk you're in")) {
            chosen = null;
            pan = 0;
        }
        ty += 28;
        // The verdict, with its confidence as a bar.
        c.rect(ix, ty, iw, 30, 8, Theme.alpha(v.level().color, 0x24));
        c.stroke(ix, ty, iw, 30, 8, 0.5f, Theme.alpha(v.level().color, 0x66));
        ui.label(Face.SEMIBOLD, 8.8f, v.level().label, ix + 8, ty + 11, Theme.mix(v.level().color, Theme.text(), 0.35f));
        if (v.confidence() > 0) c.textRight(Face.MONO, 9, Math.round(v.confidence() * 100) + "%", ix + iw - 8, ty + 11, Theme.text());
        c.rect(ix + 8, ty + 21, iw - 16, 3, 1.5f, Theme.alpha(Theme.background(), 0xC0));
        float filled = ui.ease("under/confidence", v.confidence(), 12);
        if (filled > 0.01f) c.rect(ix + 8, ty + 21, Math.max(3, (iw - 16) * filled), 3, 1.5f, v.level().color);
        if (ui.over(ix, ty, iw, 30)) ui.tooltip(v.level().meaning);
        ty += 35;
        ty += c.wrapped(Face.REGULAR, 8, v.summary(), ix, ty, iw, 10.5f, Theme.text2()) + 7;
        if (!v.reasons().isEmpty()) {
            ty += Page.caption(ui, "Why", ix, ty);
            for (Verdict.Reason q : v.reasons()) {
                c.circle(ix + 2.5f, ty + 6, 2, q.color());
                String right = q.strength() > 0 ? Math.round(q.strength() * 100) + "%" : "";
                c.textMid(Face.SEMIBOLD, 8, c.fit(Face.SEMIBOLD, 8, q.title(), iw - 38), ix + 9, ty + 6, Theme.text());
                c.textRight(Face.MONO, 7.5f, right, ix + iw, ty + 6, Theme.text2());
                ty += 12;
                ty += c.wrapped(Face.REGULAR, 7.5f, q.detail() + (q.time() > 0 ? " " + capital(Format.ago(q.time())) + "." : ""), ix + 9, ty, iw - 9, 9.5f, Theme.text2()) + 5;
            }
            ty += 3;
        }
        ServerView view = intel().view();
        if (view != null) {
            ty += Page.caption(ui, "What this server sends", ix, ty);
            for (ServerView.Line line : UnityClient.get().world.remade() ? List.of(view.ground(), ServerView.REMADE, view.reach(), view.players()) : List.of(view.ground(), view.reach(), view.players())) {
                c.circle(ix + 2.5f, ty + 6, 2, line.color());
                c.textMid(Face.SEMIBOLD, 8, c.fit(Face.SEMIBOLD, 8, line.title(), iw - 9), ix + 9, ty + 6, Theme.text());
                ty += 12;
                ty += c.wrapped(Face.REGULAR, 7.5f, line.detail(), ix + 9, ty, iw - 9, 9.5f, Theme.text2()) + 5;
            }
            ty += 3;
        }
        ty += Page.caption(ui, "What was received", ix, ty);
        Inference.Coverage cover = intel().coverage(at[0], at[1], range[0], range[1]);
        ty += Page.row(ui, "Sections in range", cover.known() + " of " + cover.total(), ix, ty, iw, cover.known() == cover.total() ? Theme.text() : Availability.BLANK.color);
        if (cover.blank() > 0) ty += Page.row(ui, "Sent blank", String.valueOf(cover.blank()), ix, ty, iw, Availability.BLANK.color);
        if (cover.missing() > 0) ty += Page.row(ui, "Not received", String.valueOf(cover.missing()), ix, ty, iw);
        if (cover.remembered() > 0) ty += Page.row(ui, "From memory", String.valueOf(cover.remembered()), ix, ty, iw);
        UndergroundIntel.Presence p = intel().presence(at[0], at[1]);
        ty += Page.row(ui, "Chunk", intel().pending(at[0], at[1]) ? "being analysed" : intel().loaded(at[0], at[1]) ? "loaded" : r != null ? "not loaded now" : "never received", ix, ty, iw);
        if (p != null && p.loadedAt() > 0) ty += Page.row(ui, "Arrived", Format.ago(p.loadedAt()) + (p.loads() > 1 ? ", " + p.loads() + " times" : ""), ix, ty, iw);
        if (p != null && p.unloadedAt() > 0) ty += Page.row(ui, "Last unloaded", Format.ago(p.unloadedAt()), ix, ty, iw);
        if (r != null) ty = terrain(ui, r, at, range, ix, ty, iw);
        ty = passages(ui, ix, ty, iw);
        ui.endScroll(x, y + 1, w, h - 30, ty - start + 8);
        float half = (w - 30) / 2;
        if (ui.button("under/waypoint", "Waypoint", x + 12, y + h - 24, half, 17)) {
            Clue best = intel().clues(at[0], at[1]).stream().filter(q -> q.y() >= range[0] && q.y() <= range[1]).max(java.util.Comparator.comparingDouble(q -> q.strength(System.currentTimeMillis()))).orElse(null);
            BlockPos pos = best == null ? new BlockPos(at[0] * 16 + 8, (range[0] + range[1]) / 2, at[1] * 16 + 8) : new BlockPos(best.x(), best.y(), best.z());
            UnityClient.get().waypoints.add(best == null ? "Chunk " + at[0] + ", " + at[1] : best.kind().label, "DeepScan", pos, UnityClient.get().session.dimension(), Theme.accent2());
        }
        if (ui.button("under/clear", "Clear clues", x + 18 + half, y + h - 24, half, 17)) ui.confirm("Clear every clue?", "What was noticed underground on this server is deleted. Snapshots and players stay.", "Clear", true, intel()::clear);
    }

    private static float terrain(Ui ui, UndergroundReport r, int[] at, int[] range, float ix, float ty, float iw) {
        if (!r.remembered()) {
            // Above the ground servers leave light out as a matter of course.
            List<Section> below = r.sections().stream().filter(s -> s.minY() < r.surface()).toList();
            long lit = below.stream().filter(s -> s.blockLight() >= 0).count(), sky = below.stream().filter(Section::skyLight).count();
            ty += Page.row(ui, "Block light, below ground", lit + " of " + below.size(), ix, ty, iw);
            ty += Page.row(ui, "Sky light, below ground", sky + " of " + below.size(), ix, ty, iw);
            ty += Page.row(ui, "Height map", !r.heights() ? "not received" : r.mismatches() == 0 ? "matches the blocks" : r.mismatches() + " columns differ", ix, ty, iw);
        }
        ty += 6;
        ty += Page.caption(ui, "Terrain in range", ix, ty);
        List<Section> in = r.sections().stream().filter(s -> s.minY() <= range[1] && s.minY() + 15 >= range[0] && s.availability() != Availability.BLANK).toList();
        if (in.isEmpty()) ty += Page.row(ui, "Blocks", "none received", ix, ty, iw);
        else {
            ty += Page.row(ui, "Open space", Format.number(in.stream().mapToDouble(Section::open).average().orElse(0) * 100, 1) + "%", ix, ty, iw);
            ty += Page.row(ui, "Water and lava", Format.number(in.stream().mapToDouble(Section::fluid).average().orElse(0) * 100, 1) + "%", ix, ty, iw);
            if (in.stream().noneMatch(s -> s.availability() == Availability.SWAPPED || s.availability() == Availability.COVERED)) ty += Page.row(ui, "Deepslate", Format.number(in.stream().mapToDouble(Section::deepslate).average().orElse(0) * 100, 1) + "%", ix, ty, iw);
            Section widest = in.stream().filter(s -> s.minY() + 15 < r.surface()).max(java.util.Comparator.comparingDouble(Section::open)).orElse(null);
            if (widest != null && widest.open() > 0.05f) ty += Page.row(ui, "Largest caves", "y " + widest.minY() + " to " + (widest.minY() + 15), ix, ty, iw);
            int changed = in.stream().mapToInt(Section::changed).sum();
            ty += Page.row(ui, "Changed since last visit", changed == 0 ? "nothing" : changed + (changed == 1 ? " block" : " blocks"), ix, ty, iw);
        }
        if (range[0] <= r.minY() + 4) ty += Page.row(ui, "Bedrock floor", r.floorHoles() < 0 ? "can't be checked" : r.floorHoles() == 0 ? "whole" : r.floorHoles() + " missing", ix, ty, iw, r.floorHoles() > 0 ? MORE : Theme.text());
        ChunkReport full = UnityClient.get().world.report(at[0], at[1]);
        if (full != null) {
            List<String> structures = new ArrayList<>();
            full.evidence.stream().filter(e -> e.kind() == Evidence.Kind.STRUCTURE).forEach(e -> structures.add(e.title()));
            if (!structures.isEmpty()) ty += Page.row(ui, "Structures", String.join(", ", structures), ix, ty, iw);
            if (full.masked.cover() > 0) ty += Page.row(ui, "Blocks", "only shapes sent", ix, ty, iw, Availability.COVERED.color);
            if (full.obfuscated) ty += Page.row(ui, "Buried blocks", "swapped by the server", ix, ty, iw, Availability.SWAPPED.color);
        }
        return ty + 6;
    }

    private static float passages(Ui ui, float ix, float ty, float iw) {
        List<UndergroundIntel.Passage> all = intel().passages();
        if (all.isEmpty()) return ty;
        ty += Page.caption(ui, "Latest chunks", ix, ty);
        for (int i = all.size() - 1; i >= Math.max(0, all.size() - 6); i--) {
            UndergroundIntel.Passage p = all.get(i);
            ty += Page.row(ui, (p.loaded() ? "Loaded " : "Unloaded ") + p.x() + ", " + p.z(), Format.ago(p.time()), ix, ty, iw);
        }
        return ty;
    }

    private static String capital(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    void closed() {
        judged.clear();
        judgedFor = "";
    }
}

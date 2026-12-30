package unity.gui.components;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.modules.world.CaveMapper;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Classification;
import unity.world.mapping.ChunkMap;
import unity.world.mapping.MapPainter;
import unity.world.mapping.MapTiles;
import unity.world.predictions.Prediction;
import unity.world.waypoints.Portals;
import unity.world.waypoints.Waypoint;

/** The interactive map: drag to move, scroll to zoom, click to choose a chunk. */
public final class MapView {
    /** Units per block. */
    private static final double[] ZOOMS = {0.25, 0.5, 0.75, 1, 1.5, 2, 3, 4, 6};
    private MapTiles tiles;
    private double centreX, centreZ, zoom = 1;
    private int step = 3;
    private boolean follow = true;
    private boolean moved;
    private double fromX, fromZ, pressX, pressY;
    /** Where the view is gliding from, and where to when it isn't following the player. */
    private double leftX, leftZ, goalX, goalZ;
    private boolean glide;
    /** What stays under the pointer while the zoom settles: a place in the world and its offset from the middle. */
    private double heldX, heldZ, heldAtX, heldAtZ;
    private boolean held;
    private MapPainter.Mode mode;

    /** What to paint over the terrain. */
    public interface Shade {
        /** ARGB for a chunk, or 0 for nothing. {@code report} is null for one that hasn't been analysed. */
        int color(int x, int z, ChunkReport report);
    }

    /** Draws on the map, under the names. */
    public interface Overlay {
        void draw(Canvas c, Place place);
    }

    /** Where a spot in the world is on the canvas, and how large a block is there. */
    public record Place(float x, float y, double left, double top, double zoom) {
        public float x(double worldX) {
            return (float) (x + (worldX - left) * zoom);
        }

        public float y(double worldZ) {
            return (float) (y + (worldZ - top) * zoom);
        }

        public float size(double blocks) {
            return (float) (blocks * zoom);
        }
    }

    public static final Shade SUSPICION = (x, z, r) -> r == null || r.classification == Classification.NORMAL || r.classification == Classification.UNUSUAL ? 0 : Theme.alpha(r.classification.color, 60 + r.score);

    /** A shade of one colour, from faint to strong, for a value from 0 to 1. Nothing at all for less. */
    public static int ramp(int color, double t) {
        return t <= 0 ? 0 : Theme.fade(color, (float) (0.18 + 0.62 * Math.min(1, t)));
    }

    /** The key to {@link #ramp}: what the faint and the strong end mean. */
    public static void key(Ui ui, int color, String low, String high, String text, float x, float cy, float w) {
        Canvas c = ui.c;
        float at = x + c.textMid(Face.REGULAR, 7.5f, low, x, cy, Theme.text2()) + 5;
        for (int i = 0; i < 6; i++) c.rect(at + i * 9, cy - 3, 8, 6, 1, ramp(color, Math.max(0.01, i / 5.0)));
        at += 58;
        at += c.textMid(Face.REGULAR, 7.5f, high, at, cy, Theme.text2()) + 12;
        c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, text, x + w - at), at, cy, Theme.faint());
    }

    private Overlay overlay;
    private float dim;

    /** Darkens the terrain next time, so that shades of one colour read the same everywhere. 0 to 1. */
    public void dim(float amount) {
        dim = amount;
    }

    /** What else to draw next time, just once. */
    public void overlay(Overlay overlay) {
        this.overlay = overlay;
    }

    /** Goes to a place and stops following the player. */
    public void look(double x, double z) {
        goalX = x;
        goalZ = z;
        follow = false;
        depart();
    }

    public void follow() {
        if (!follow) depart();
        follow = true;
    }

    private void depart() {
        leftX = centreX;
        leftZ = centreZ;
        glide = true;
        held = false;
    }

    /** Moves the middle of the view: with the player, to a place it was sent to, or around the pointer while zooming. */
    private void steer(Ui ui, String id, Vec3 me) {
        double x = follow ? me.x : goalX, z = follow ? me.z : goalZ;
        if (glide) {
            glide = false;
            ui.restart(id + "/glide", Math.hypot(x - leftX, z - leftZ) * zoom > 1200 ? 1 : 0);
        }
        float t = ui.ease(id + "/glide", 1, 9);
        centreX = leftX + (x - leftX) * t;
        centreZ = leftZ + (z - leftZ) * t;
        if (!held) return;
        centreX = heldX - heldAtX / zoom;
        centreZ = heldZ - heldAtZ / zoom;
        if (zoom == ZOOMS[step]) held = false;
        rest();
    }

    /** Stays where it is now. */
    private void rest() {
        leftX = goalX = centreX;
        leftZ = goalZ = centreZ;
    }

    /** Draws the map. Returns the chunk clicked this frame as {x, z, button}, or null. */
    public int[] draw(Ui ui, String id, float x, float y, float w, float h, MapPainter.Mode mode, Shade shade, int[] chosen, boolean grid) {
        Canvas c = ui.c;
        var mc = UnityClient.mc();
        if (mc.player == null) return null;
        if (tiles == null) tiles = new MapTiles();
        CaveMapper caves = UnityClient.get().modules.get(CaveMapper.class);
        tiles.show(mode, caves.floor(), caves.depth.i(), caves.lights());
        zoom = ui.ease(id + "/zoom", (float) ZOOMS[step], 18);
        Vec3 me = mc.player.position();
        steer(ui, id, me);
        // Whole pixels, or the texture shimmers as it moves.
        ui.well(x, y, w, h);
        tiles.draw(c, x, y, w, h, centreX, centreZ, zoom);
        ui.clip(x, y, w, h);
        // Another kind of map comes up out of the dark, which hides that it's painted chunk by chunk.
        if (mode != this.mode) {
            if (this.mode != null) ui.restart(id + "/mode", 0);
            this.mode = mode;
        }
        float arrived = ui.ease(id + "/mode", 1, 7);
        if (arrived < 1) c.rect(x, y, w, h, 0, Theme.fade(Theme.background(), (1 - arrived) * 0.9f));
        if (dim > 0) c.rect(x, y, w, h, 0, Theme.fade(Theme.background(), dim));
        dim = 0;
        double left = centreX - w / 2 / zoom, top = centreZ - h / 2 / zoom;
        int cx0 = (int) Math.floor(left / 16), cz0 = (int) Math.floor(top / 16), cx1 = (int) Math.floor((left + w / zoom) / 16), cz1 = (int) Math.floor((top + h / zoom) / 16);
        float size = (float) (16 * zoom);
        WorldIntel world = UnityClient.get().world;
        int recalls = 8;
        long now = System.currentTimeMillis();
        for (int cz = cz0; cz <= cz1; cz++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                float px = (float) (x + (cx * 16 - left) * zoom), py = (float) (y + (cz * 16 - top) * zoom);
                ChunkReport r = world.report(cx, cz);
                int color = shade == null ? 0 : shade.color(cx, cz, r);
                float age = r == null ? 1 : Math.min(1, (now - r.time) / 900f);
                if (color != 0) c.rect(px, py, size, size, 0, age < 1 ? Theme.fade(color, age) : color);
                // One that has just been looked at lights up for a moment.
                if (age < 1) c.rect(px, py, size, size, 0, Theme.fade(Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.4f), 0.5f * (1 - age) * (1 - age)));
                if (shade == SUSPICION && color != 0 && size > 5) outline(c, world, cx, cz, px, py, size, r.classification.color);
                if (recalls > 0 && caves.remembered.get() && world.map(cx, cz) == null && world.stored(cx, cz)) {
                    world.recall(cx, cz);
                    recalls--;
                }
            }
        }
        if (grid && size >= 7) {
            int line = Theme.alpha(0xFFFFFF, size > 20 ? 0x16 : 0x0C);
            for (int cx = cx0; cx <= cx1; cx++) c.rect((float) (x + (cx * 16 - left) * zoom), y, c.pixel(), h, 0, line);
            for (int cz = cz0; cz <= cz1; cz++) c.rect(x, (float) (y + (cz * 16 - top) * zoom), w, c.pixel(), 0, line);
        }
        if (overlay != null) overlay.draw(c, new Place(x, y, left, top, zoom));
        overlay = null;
        if (ui.over(x, y, w, h) && size > 5 && !ui.popupOpen()) {
            int hx = (int) Math.floor((left + (ui.mouseX - x) / zoom) / 16), hz = (int) Math.floor((top + (ui.mouseY - y) / zoom) / 16);
            c.stroke((float) (x + (hx * 16 - left) * zoom), (float) (y + (hz * 16 - top) * zoom), size, size, 0, 0.75f, 0x70FFFFFF);
        }
        if (chosen != null) c.stroke((float) (x + (chosen[0] * 16 - left) * zoom), (float) (y + (chosen[1] * 16 - top) * zoom), size, size, 0, 1.25f, 0xFFFFFFFF);
        marks(ui, x, y, left, top);
        boolean over = ui.over(x, y, w, h);
        int bx = (int) Math.floor(left + (ui.mouseX - x) / zoom), bz = (int) Math.floor(top + (ui.mouseY - y) / zoom);
        overlayText(c, x, y, w, h, over, bx, bz);
        scale(c, x + w - 6, y + h - 8, w);
        int[] hit = buttons(ui, id, x, y, w, h) ? null : input(ui, id, x, y, w, h, bx, bz, over);
        ui.unclip();
        c.stroke(x, y, w, h, 5, 0.75f, Theme.border());
        return hit;
    }

    /** The edge of a field of marked chunks, without lines between them. */
    private static void outline(Canvas c, WorldIntel world, int cx, int cz, float x, float y, float size, int color) {
        float t = 1;
        int line = Theme.mix(color, 0xFFFFFFFF, 0.25f);
        if (!marked(world, cx, cz - 1)) c.rect(x, y, size, t, 0, line);
        if (!marked(world, cx, cz + 1)) c.rect(x, y + size - t, size, t, 0, line);
        if (!marked(world, cx - 1, cz)) c.rect(x, y, t, size, 0, line);
        if (!marked(world, cx + 1, cz)) c.rect(x + size - t, y, t, size, 0, line);
    }

    private static boolean marked(WorldIntel world, int cx, int cz) {
        ChunkReport r = world.report(cx, cz);
        return r != null && r.classification != Classification.NORMAL;
    }

    /** How long a round number of blocks is, and which way is north. */
    private void scale(Canvas c, float right, float cy, float room) {
        if (room < 200) return;
        int blocks = 16;
        while (blocks * zoom < 34) blocks *= 2;
        float wide = (float) (blocks * zoom), x = right - wide;
        String text = blocks + " m";
        float tw = c.width(Face.MONO, 6.6f, text);
        c.rect(x - tw - 22, cy - 6, wide + tw + 27, 12, 4, Theme.alpha(Theme.panel(), 0xD8));
        c.poly(Theme.accent2(), x - tw - 14, cy - 4, x - tw - 11.5f, cy + 3.5f, x - tw - 14, cy + 1.8f, x - tw - 16.5f, cy + 3.5f);
        c.textMid(Face.MONO, 6.6f, text, x - tw - 6, cy, Theme.text2());
        c.rect(x, cy - 0.5f, wide, 1, 0, Theme.text());
        c.rect(x, cy - 2.5f, 1, 5, 0, Theme.text());
        c.rect(right - 1, cy - 2.5f, 1, 5, 0, Theme.text());
    }

    private int[] input(Ui ui, String id, float x, float y, float w, float h, int bx, int bz, boolean over) {
        float wheel = ui.wheel(x, y, w, h);
        if (wheel != 0) {
            step = Math.max(0, Math.min(ZOOMS.length - 1, step + (wheel > 0 ? 1 : -1)));
            if (!follow) {
                // The place under the pointer stays under it.
                heldAtX = ui.mouseX - x - w / 2;
                heldAtZ = ui.mouseY - y - h / 2;
                heldX = centreX + heldAtX / zoom;
                heldZ = centreZ + heldAtZ / zoom;
                held = true;
            }
        }
        if (over && ui.pressedNow(0)) {
            pressX = ui.mouseX;
            pressY = ui.mouseY;
            fromX = centreX;
            fromZ = centreZ;
            moved = false;
        }
        boolean clicked = ui.click(id, x, y, w, h);
        if (ui.drag(id, x, y, w, h) && !clicked) {
            if (Math.hypot(ui.mouseX - pressX, ui.mouseY - pressY) > 3) moved = true;
            if (moved) {
                follow = false;
                centreX = fromX - (ui.mouseX - pressX) / zoom;
                centreZ = fromZ - (ui.mouseY - pressY) / zoom;
                held = false;
                rest();
            }
        }
        if (clicked && !moved) return new int[] {bx >> 4, bz >> 4, 0, bx, bz};
        if (ui.click(id + "/right", x, y, w, h, 1)) return new int[] {bx >> 4, bz >> 4, 1, bx, bz};
        return null;
    }

    private boolean buttons(Ui ui, String id, float x, float y, float w, float h) {
        float bx = x + w - 13;
        ui.c.rect(bx - 9, y + 4, 18, 52, 4, Theme.alpha(Theme.panel(), 0xD8));
        if (ui.icon(id + "/in", "plus", bx, y + 13, 9, "Zoom in")) step = Math.min(ZOOMS.length - 1, step + 1);
        if (ui.icon(id + "/out", "minus", bx, y + 30, 9, "Zoom out")) step = Math.max(0, step - 1);
        if (ui.icon(id + "/me", "navigation", bx, y + 47, 9, follow ? Theme.accent2() : Theme.text2(), Theme.text(), "Back to where you are")) follow();
        return ui.over(bx - 9, y + 4, 18, 52);
    }

    private void marks(Ui ui, float x, float y, double left, double top) {
        Canvas c = ui.c;
        String here = UnityClient.get().session.dimension();
        for (Waypoint w : UnityClient.get().waypoints.all()) {
            if (!w.visible || !Portals.linked(w.dimension, here)) continue;
            float px = (float) (x + (Portals.convert(w.x, w.dimension, here) + 0.5 - left) * zoom), py = (float) (y + (Portals.convert(w.z, w.dimension, here) + 0.5 - top) * zoom);
            if (!c.visible(px - 40, py - 12, 80, 24)) continue;
            c.poly(Theme.background(), px, py - 5, px + 5, py, px, py + 5, px - 5, py);
            c.poly(w.color, px, py - 3.8f, px + 3.8f, py, px, py + 3.8f, px - 3.8f, py);
            outlined(c, w.name, px, py - 10, Theme.text());
        }
        for (Prediction p : UnityClient.get().predictions.all()) {
            float px = (float) (x + (p.x() - left) * zoom), py = (float) (y + (p.z() - top) * zoom), wide = (float) (p.radius() * zoom);
            if (!c.visible(px - wide, py - wide, wide * 2, wide * 2)) continue;
            int color = Theme.fade(p.kind().color, 0.4f + 0.6f * (float) p.confidence());
            c.circle(px, py, wide, Theme.fade(p.kind().color, 0.08f));
            c.dashes(px, py, wide, 1, color, (ax, ay) -> true);
            c.line(px - 2.5f, py, px + 2.5f, py, 1, color);
            c.line(px, py - 2.5f, px, py + 2.5f, 1, color);
            if (wide > 12) outlined(c, p.title() + " " + Math.round(p.confidence() * 100) + "%", px, py - wide - 7, p.kind().color);
        }
        long now = System.currentTimeMillis();
        for (PlayerRecord r : UnityClient.get().players.all()) {
            Source source = UnityClient.get().players.source(r);
            PlayerRecord.Point p = r.position(source, now);
            if (p == null || !p.dimension().equals(here) || source == Source.HISTORICAL && now - p.time() > 3_600_000) continue;
            float px = (float) (x + (p.x() - left) * zoom), py = (float) (y + (p.z() - top) * zoom);
            int color = r.color != 0 ? r.color : source.color;
            if (source == Source.INFERRED || source == Source.LOCATED) c.ring(px, py, (float) (r.uncertainty(now) * zoom), 0.75f, Theme.fade(source.color, 0.6f));
            if (source == Source.DIRECT) c.circle(px, py, 3, color);
            else c.ring(px, py, 3, 1, color);
            outlined(c, r.name, px, py - 8, color);
        }
        Vec3 me = UnityClient.mc().player.position();
        float px = (float) (x + (me.x - left) * zoom), py = (float) (y + (me.z - top) * zoom);
        double a = Math.toRadians(UnityClient.mc().player.getYRot()) + Math.PI;
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
        c.glow(px, py, 12, Theme.alpha(Theme.glow(), 0x80));
        c.poly(0xFFFFFFFF, px + dx * 6, py + dy * 6, px - dx * 4.5f + dy * 4, py - dy * 4.5f - dx * 4, px - dx * 2, py - dy * 2, px - dx * 4.5f - dy * 4, py - dy * 4.5f + dx * 4);
    }

    private static void outlined(Canvas c, String text, float cx, float cy, int color) {
        float w = c.width(Face.SEMIBOLD, 7, text) + 6;
        c.rect(cx - w / 2, cy - 5, w, 10, 3, Theme.alpha(Theme.background(), 0xB0));
        c.textCentered(Face.SEMIBOLD, 7, text, cx, cy, color);
    }

    private static void overlayText(Canvas c, float x, float y, float w, float h, boolean over, int bx, int bz) {
        ChunkMap map = over ? UnityClient.get().world.map(bx >> 4, bz >> 4) : null;
        BlockPos me = UnityClient.mc().player.blockPosition();
        String text = over ? bx + ", " + (map == null ? "?" : map.top(bx & 15, bz & 15)) + ", " + bz + "   chunk " + (bx >> 4) + ", " + (bz >> 4) + (map != null && map.historical ? "   earlier visit" : "")
            : "You: " + me.getX() + ", " + me.getY() + ", " + me.getZ();
        float tw = c.width(Face.MONO, 7.5f, text) + 12;
        c.rect(x + 5, y + h - 19, tw, 14, 4, Theme.alpha(Theme.panel(), 0xD8));
        c.textMid(Face.MONO, 7.5f, text, x + 11, y + h - 12, Theme.text());
    }

    public void close() {
        if (tiles != null) tiles.close();
        tiles = null;
    }
}

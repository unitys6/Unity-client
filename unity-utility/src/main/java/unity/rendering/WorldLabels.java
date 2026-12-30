package unity.rendering;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.modules.render.LinesOff;
import unity.rendering.fonts.Face;
import unity.utils.Format;

/**
 * Name pills for places in the world. Every module adds its own, and they're laid out together, what matters
 * most and the nearest first, so they all look alike, never cover each other and never fill the screen.
 */
public final class WorldLabels {
    /** What stands before the name: a dot for something seen, a ring for something worked out, a diamond for a place somebody marked. */
    public enum Mark { DOT, RING, DIAMOND }

    private static final float HEIGHT = 14, GAP = 2;
    /** A pill that would have to go further up than this many rows is left out. */
    private static final int ROWS = 2;
    /** More names than this at once and nobody reads any of them. Those of rank 0 always show. */
    private static final int MOST = 12;
    /** In Minecraft's own units. */
    private static final int HOTBAR_WIDTH = 184, HOTBAR_HEIGHT = 40;

    private record Label(Object key, float x, float y, double distance, String title, String detail, int color, Mark mark, float scale, float w, int rank) {}

    /** What a label looked like a frame ago, so it glides and doesn't jump. */
    private static final class Motion {
        float up, shown;
        boolean used;
    }

    private final List<Label> labels = new ArrayList<>();
    private final List<float[]> taken = new ArrayList<>();
    private final Map<Object, Motion> motions = new HashMap<>();
    private final float[] point = new float[3];
    private Canvas canvas;

    /** @param canvas the one this frame is drawn on */
    public void begin(Canvas canvas) {
        this.canvas = canvas;
        labels.clear();
    }

    /**
     * Adds a label above a point in the world, if that's in view.
     *
     * @param key    stays the same for the same thing from frame to frame
     * @param detail shown greyed after the distance, or null
     */
    public void add(Object key, double x, double y, double z, String title, String detail, int color, Mark mark, float scale) {
        add(key, x, y, z, title, detail, color, mark, scale, 2);
    }

    /** @param rank who gets room first: 0 for players and your own marks, 1 for finds, 2 for the rest */
    public void add(Object key, double x, double y, double z, String title, String detail, int color, Mark mark, float scale, int rank) {
        add(key, x, y, z, title, detail, color, mark, scale, rank, true);
    }

    public void add(Object key, double x, double y, double z, String title, String detail, int color, Mark mark, float scale, int rank, boolean metres) {
        if (!Projector.project(x, y, z, canvas.scale(), point)) return;
        var player = UnityClient.mc().player;
        double distance = player == null ? point[2] : Math.sqrt(player.distanceToSqr(x, y, z));
        boolean plain = detail == null || detail.isEmpty();
        String more = canvas.fit(Face.REGULAR, 7.5f, (metres ? Format.distance(distance) : "") + (metres && !plain ? " \u00b7 " : "") + (plain ? "" : detail), 260);
        float w = (canvas.width(Face.SEMIBOLD, 8, title) + (more.isEmpty() ? 19.5f : canvas.width(Face.REGULAR, 7.5f, more) + 24)) * scale;
        labels.add(new Label(key, point[0], point[1], distance, title, more, color, mark, scale, w, rank));
    }

    public void draw(float width, float height, float dt) {
        for (Motion m : motions.values()) m.used = false;
        if (LinesOff.away().contains(LinesOff.LABELS)) labels.removeIf(l -> l.rank > 0);
        labels.sort(Comparator.comparingInt(Label::rank).thenComparingDouble(Label::distance));
        taken.clear();
        // The hotbar, with hearts, food and levels above it, is Minecraft's.
        float gui = UnityClient.mc().getWindow().getGuiScale() / canvas.scale(), bar = HOTBAR_WIDTH * gui, tall = HOTBAR_HEIGHT * gui;
        taken.add(new float[] {(width - bar) / 2, height - tall, bar, tall});
        var focus = unity.modules.render.FocusView.current();
        if (focus.clearCentre()) taken.add(new float[] {width/2-18, height/2-15, 36, 30});
        int left = focus.limit(MOST);
        for (Label l : labels) {
            if (l.rank > 0 && left <= 0) break;
            float h = HEIGHT * l.scale, x = l.x - l.w / 2, y = l.y - h - 4;
            if (x > width || x + l.w < 0 || y > height || y + h < 0) continue;
            float free = clear(x, y, l.w, h);
            if (Float.isNaN(free)) continue;
            taken.add(new float[] {x, free, l.w, h});
            if (l.rank > 0) left--;
            Motion m = motions.computeIfAbsent(l.key, k -> new Motion());
            float up = y - free, ease = 1 - (float) Math.exp(-dt * 14);
            m.up = m.shown == 0 ? up : m.up + (up - m.up) * ease;
            m.shown = Math.min(1, m.shown + dt * 6);
            m.used = true;
        }
        for (Iterator<Motion> it = motions.values().iterator(); it.hasNext(); ) if (!it.next().used) it.remove();
        // The first go on top while they glide past each other.
        for (int i = labels.size() - 1; i >= 0; i--) {
            Motion m = motions.get(labels.get(i).key);
            if (m != null) pill(labels.get(i), m);
        }
        labels.clear();
    }

    /** The first free place at or above {@code y}, or NaN when there's none close by. */
    private float clear(float x, float y, float w, float h) {
        float at = y;
        for (int pass = 0; pass < ROWS * 3; pass++) {
            float next = at;
            for (float[] t : taken) if (x < t[0] + t[2] + GAP && t[0] < x + w + GAP && at < t[1] + t[3] + GAP && t[1] < at + h + GAP) next = Math.min(next, t[1] - h - GAP);
            if (next == at) return at;
            at = next;
            if (y - at > ROWS * (h + GAP)) return Float.NaN;
        }
        return Float.NaN;
    }

    private void pill(Label l, Motion m) {
        Canvas c = canvas;
        c.pushAlpha(m.shown);
        // Moved up to make room: a thread down to what it's about.
        if (m.up > 3) c.line(l.x, l.y - 4 - m.up, l.x, l.y, 0.75f, Theme.fade(l.color, 0.7f), Theme.fade(l.color, 0.15f));
        c.push(l.x, l.y - 4 - m.up, l.scale);
        float w = l.w / l.scale, x = -w / 2, y = -HEIGHT, mid = y + HEIGHT / 2;
        c.shadow(x, y + 1, w, HEIGHT, 4.5f, 5, 0x50000000);
        c.rect(x, y, w, HEIGHT, 4.5f, Theme.alpha(Theme.background(), 0xCC));
        c.stroke(x, y, w, HEIGHT, 4.5f, 0.5f, Theme.veil(0.13f));
        mark(c, l.mark, x + 7.5f, mid, l.color);
        float text = x + 13 + c.textMid(Face.SEMIBOLD, 8, l.title, x + 13, mid, Theme.text());
        c.textMid(Face.REGULAR, 7.5f, l.detail, text + 4.5f, mid, Theme.text2());
        c.pop();
        c.popAlpha();
    }

    private static void mark(Canvas c, Mark mark, float x, float y, int color) {
        c.glow(x, y, 5, Theme.fade(color, 0.35f));
        switch (mark) {
            case DOT -> c.circle(x, y, 1.9f, color);
            case RING -> c.ring(x, y, 2.3f, 1, color);
            case DIAMOND -> c.diamond(x, y, 2.9f, color);
        }
    }
}

package unity.gui.panels;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.Entity;
import unity.UnityClient;
import unity.gui.components.Plot;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.networking.sense.PacketIntel;
import unity.networking.sense.PacketKind;
import unity.networking.sense.PacketLog;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;

/** PacketSense's second tab: every packet that's still remembered, newest first, to search, filter and look back through. */
final class PacketTimeline {
    private static final List<String> WAYS = List.of("Both", "In", "Out");
    private static final int MOST = 3000, BINS = 110;
    private static final float ROW = 14;
    private static final int NONE = PacketLog.NONE;

    private final PacketsPage page;
    private final PacketLog.Filter filter = new PacketLog.Filter();
    private String text = "";
    private int way;
    /** Held still, to look at the past while more comes in. The newest event shown then. */
    private long held;
    private long chosen = -1;
    /** What was found last, and what it was found for. */
    private long[] found = {};
    private int[] spread = new int[BINS];
    private long spreadFrom, spreadTo, foundAt, foundEnd = -1;
    private String foundFor = "";

    PacketTimeline(PacketsPage page) {
        this.page = page;
    }

    /** Shows one chunk's packets. */
    void only(int x, int z) {
        reset();
        filter.x = x;
        filter.z = z;
    }

    private void reset() {
        filter.kinds.addAll(EnumSet.allOf(PacketKind.class));
        filter.text(text = "");
        filter.x = filter.z = filter.entity = NONE;
        way = 0;
        live();
    }

    private void live() {
        filter.until = held = 0;
        chosen = -1;
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        PacketIntel intel = UnityClient.get().packets;
        Canvas c = ui.c;
        controls(ui, x, y, w);
        y += 23;
        h -= 23;
        find(ui, intel.log);
        strip(ui, x, y, w, 38);
        y += 44;
        h -= 44;
        float side = Math.min(204, w * 0.36f), lw = w - side - 10;
        list(ui, intel.log, x, y, lw, h);
        Page.card(ui, x + lw + 10, y, side, h);
        PacketLog.Event e = chosen >= 0 ? intel.log.get(chosen) : null;
        if (e == null) {
            chosen = -1;
            Page.empty(ui, "Choose a packet", "When it came, what it's about, how long it waited and how often there's one like it.", x + lw + 10, y, side, h);
        } else detail(ui, intel, e, x + lw + 10, y, side, h);
    }

    private void controls(Ui ui, float x, float y, float w) {
        float field = w * 0.27f, ways = 92, at = x + field + 6, right = x + w - ways;
        text = ui.textField("timeline/search", text, "Name, 12 -4 or #entity", x, y, field, 17, 40, "search");
        filter.text(text);
        for (PacketKind k : PacketKind.ALL) {
            boolean on = filter.kinds.contains(k);
            String id = "timeline/kind/" + k;
            if (ui.click(id, at, y, 18, 17)) toggle(k, false);
            // The other button leaves only this one on.
            if (ui.click(id + "/only", at, y, 18, 17, 1)) toggle(k, true);
            float t = ui.ease(id, on ? 1 : 0, 16), hot = ui.ease(id + "/hot", ui.hover(id, at, y, 18, 17) ? 1 : 0, 18);
            ui.c.rect(at, y, 17, 17, 5, Theme.mix(Theme.veil(0.04f + 0.05f * hot), Theme.fade(k.color(), 0.24f), t));
            ui.c.stroke(at, y, 17, 17, 5, 0.5f, Theme.mix(Theme.veil(0.10f + 0.12f * hot), Theme.fade(k.color(), 0.75f), t));
            ui.c.icon(k.icon, at + 8.5f, y + 8.5f, 8, Theme.mix(Theme.disabled(), Theme.text(), t));
            if (ui.over(at, y, 18, 17)) ui.tooltip(k.label + ". Right-click for only this");
            at += 19.5f;
        }
        int next = ui.segmented("timeline/way", WAYS, way, right, y, ways, 17);
        way = next;
        filter.incoming = way != 2;
        filter.outgoing = way != 1;
        // What it's narrowed down to, each to be taken away again.
        if (filter.x != NONE) at += tag(ui, "timeline/chunk", "Chunk " + filter.x + ", " + filter.z, at + 4, y, right - at - 10, () -> filter.x = filter.z = NONE) + 4;
        if (filter.entity != NONE) tag(ui, "timeline/entity", "#" + filter.entity, at + 4, y, right - at - 10, () -> filter.entity = NONE);
    }

    private void toggle(PacketKind k, boolean only) {
        boolean alone = filter.kinds.size() == 1 && filter.kinds.contains(k);
        if (only) {
            filter.kinds.clear();
            if (alone) filter.kinds.addAll(EnumSet.allOf(PacketKind.class));
            else filter.kinds.add(k);
        } else if (!filter.kinds.remove(k)) filter.kinds.add(k);
    }

    private static float tag(Ui ui, String id, String label, float x, float y, float room, Runnable off) {
        String shown = ui.c.fit(Face.SEMIBOLD, 7.6f, label, room - 24);
        float w = ui.c.width(Face.SEMIBOLD, 7.6f, shown) + 24;
        if (room < 40) return 0;
        if (ui.click(id, x, y, w, 17)) off.run();
        float hot = ui.ease(id, ui.hover(id, x, y, w, 17) ? 1 : 0, 18);
        ui.lit(x, y, w, 17, 8.5f, 0.7f + 0.3f * hot);
        ui.c.textMid(Face.SEMIBOLD, 7.6f, shown, x + 8, y + 8.5f, Theme.text());
        ui.c.icon("x", x + w - 9, y + 8.5f, 7, Theme.mix(Theme.text2(), Theme.text(), hot));
        return w;
    }

    /** Looks through the log again when something changed, a few times a second at most. */
    private void find(Ui ui, PacketLog log) {
        long now = System.currentTimeMillis(), end = log.end();
        String wanted = filter.kinds + text + way + "/" + filter.x + "/" + filter.z + "/" + filter.entity + "/" + filter.until;
        boolean other = !wanted.equals(foundFor);
        if (!other && (end == foundEnd || now - foundAt < 250)) return;
        foundFor = wanted;
        foundAt = now;
        foundEnd = end;
        if (other || held == 0) found = log.find(filter, MOST);
        // The strip shows everything that's remembered, whatever time is being looked at.
        long until = filter.until;
        filter.until = 0;
        spreadFrom = log.since();
        spreadTo = Math.max(spreadFrom + 1000, now);
        spread = log.spread(filter, spreadFrom, spreadTo, BINS);
        filter.until = until;
    }

    /** How the packets that fit are spread over the time that's remembered. Click to look back. */
    private void strip(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ui.panel(x, y, w, h);
        float px = x + 8, pw = w - 16 - 62, ph = h - 16, top = y + 5, each = pw / BINS;
        int most = 1;
        for (int n : spread) most = Math.max(most, n);
        long span = spreadTo - spreadFrom;
        float mark = filter.until == 0 ? 1 : Math.max(0, Math.min(1, (filter.until - spreadFrom) / (float) span));
        for (int i = 0; i < BINS; i++) {
            if (spread[i] == 0) continue;
            float tall = Math.max(1, ph * spread[i] / most);
            c.rect(px + i * each, top + ph - tall, Math.max(c.pixel(), each - 0.75f), tall, 0.75f, (i + 0.5f) / BINS <= mark ? Theme.accent() : Theme.fade(Theme.accent(), 0.35f));
        }
        c.rect(px, top + ph, pw, c.pixel(), 0, Theme.veil(0.2f));
        for (int i = 0; i <= 4; i++) {
            String when = Plot.clock(spreadFrom + span * i / 4, span < 600_000);
            float tw = c.width(Face.MONO, 6.4f, when);
            c.textMid(Face.MONO, 6.4f, when, Math.max(px, Math.min(px + pw - tw, px + pw * i / 4 - tw / 2)), top + ph + 6, Theme.text2());
        }
        if (mark < 1) c.rect(px + pw * mark - 0.5f, top - 1, 1, ph + 2, 0, Theme.accent2());
        if (ui.hover("timeline/strip", px, y, pw, h)) {
            float t = (ui.mouseX - px) / pw;
            int i = Math.max(0, Math.min(BINS - 1, (int) (t * BINS)));
            c.rect(ui.mouseX - c.pixel() / 2, top - 1, c.pixel(), ph + 2, 0, Theme.veil(0.5f));
            ui.tooltip(spread[i] + (spread[i] == 1 ? " packet" : " packets") + " around " + Plot.clock(spreadFrom + (long) (span * t), true) + ". Click to look back from there");
        }
        if (ui.drag("timeline/strip", px, y, pw, h)) {
            filter.until = spreadFrom + (long) (span * Math.max(0.002f, Math.min(1, (ui.mouseX - px) / pw)));
            held = filter.until;
            ui.scrollTo("timeline/list", 0);
        }
        boolean live = held == 0;
        float bx = x + w - 60, by = y + (h - 18) / 2;
        if (ui.button("timeline/live", live ? "Live" : "Go live", bx, by, 52, 18, live ? 0 : Theme.accent()) && !live) {
            live();
            ui.scrollTo("timeline/list", 0);
        } else if (live && ui.over(bx, by, 52, 18)) ui.tooltip("New packets are added at the top as they come");
    }

    private void list(Ui ui, PacketLog log, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float foot = 13, head = 12, lh = h - foot - head;
        float when = x + 6, name = x + 62, what = x + w * 0.52f, chunk = x + w * 0.86f, took = x + w - 12;
        c.textMid(Face.REGULAR, 7.2f, "Time", when, y + 5, Theme.faint());
        c.textMid(Face.REGULAR, 7.2f, "Packet", name, y + 5, Theme.faint());
        c.textMid(Face.REGULAR, 7.2f, "About", what, y + 5, Theme.faint());
        c.textRight(Face.REGULAR, 7.2f, "Chunk", chunk, y + 5, Theme.faint());
        c.textRight(Face.REGULAR, 7.2f, "Work", took, y + 5, Theme.faint());
        y += head;
        if (found.length == 0) {
            Page.empty(ui, "Nothing fits", filter.everything() ? "Packets appear here as they come in." : filter.until != 0 ? "Nothing like it came before this moment. Go live to see the newest." : "Try fewer words, or switch more kinds back on.", x, y, w, lh);
        } else {
            float at = ui.beginScroll("timeline/list", x, y, w, lh);
            // Scrolling away from the newest holds the list still, or it would slide away under the eyes.
            if (held == 0 && at < y - ROW) held = System.currentTimeMillis();
            int first = Math.max(0, (int) ((y - at) / ROW)), last = Math.min(found.length, (int) ((y + lh - at) / ROW) + 1);
            for (int i = first; i < last; i++) {
                PacketLog.Event e = log.get(found[i]);
                float ry = at + i * ROW, cy = ry + ROW / 2;
                String id = "timeline/row/" + i;
                if (ui.click(id, x, ry, w - 7, ROW)) {
                    chosen = found[i];
                    if (held == 0) held = System.currentTimeMillis();
                }
                boolean here = found[i] == chosen, over = ui.hover(id, x, ry, w - 7, ROW);
                if (here) ui.soft(x, ry + 0.5f, w - 7, ROW - 1, 5, 1);
                else if (over || i % 2 == 0) c.rect(x, ry + 0.5f, w - 7, ROW - 1, 5, Theme.veil(over ? 0.07f : 0.02f));
                if (e == null) {
                    c.textMid(Face.REGULAR, 7.6f, "no longer remembered", name, cy, Theme.disabled());
                    continue;
                }
                c.textMid(Face.MONO, 7, precise(e.time()), when, cy, Theme.text2());
                c.icon(e.kind().icon, name + 3.5f, cy, 7.5f, Theme.mix(e.kind().color(), 0xFFFFFFFF, 0.15f));
                if (!e.incoming()) c.icon("arrow-up", name + 12.5f, cy, 6, Theme.text2());
                float tx = name + (e.incoming() ? 11 : 18);
                c.textMid(Face.REGULAR, 7.8f, c.fit(Face.REGULAR, 7.8f, Format.block(e.type()), what - tx - 5), tx, cy, Theme.text());
                c.textMid(Face.REGULAR, 7.6f, c.fit(Face.REGULAR, 7.6f, about(e), chunk - what - 42), what, cy, Theme.text2());
                if (e.located()) c.textRight(Face.MONO, 7, e.x() + ", " + e.z(), chunk, cy, Theme.text2());
                if (e.handled() != NONE) c.textRight(Face.MONO, 7, millis(e.handled()), took, cy, e.handled() >= 50_000 ? 0xFFF5B83D : Theme.text2());
            }
            ui.endScroll(x, y, w, lh, found.length * ROW);
        }
        long since = log.end() - log.first();
        String text = Format.count(found.length) + (found.length == MOST ? " latest" : "") + (filter.everything() ? "" : " that fit") + ", " + Format.count(since) + " remembered since " + Plot.clock(log.since(), true);
        c.textMid(Face.REGULAR, 7.4f, c.fit(Face.REGULAR, 7.4f, text, w), x, y + lh + foot / 2 + 1, Theme.text2());
    }

    private static String precise(long time) {
        return Plot.clock(time, true) + "." + String.format("%03d", Math.floorMod(time, 1000));
    }

    private static String millis(int micros) {
        return micros >= 10_000 ? Math.round(micros / 1000f) + " ms" : Format.number(micros / 1000.0, 2) + " ms";
    }

    /** The middle column: what it was, how many, and which entity. */
    private static String about(PacketLog.Event e) {
        List<String> parts = new ArrayList<>(3);
        if (e.what() != null) parts.add(e.what().replace('_', ' '));
        if (e.count() > 1) parts.add("\u00d7" + e.count());
        if (e.trip() != NONE) parts.add("after " + e.trip() + " ms");
        if (e.entity() != NONE) parts.add("#" + e.entity());
        return String.join("  ", parts);
    }

    private void detail(Ui ui, PacketIntel intel, PacketLog.Event e, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float ix = x + 12, iw = w - 25, foot = 47, at = ui.beginScroll("timeline/detail", x, y + 1, w, h - foot), start = at;
        c.circle(ix + 10, at + 19, 10, Theme.fade(e.kind().color(), 0.2f));
        c.icon(e.kind().icon, ix + 10, at + 19, 10, Theme.mix(e.kind().color(), 0xFFFFFFFF, 0.2f));
        c.textMid(Face.SEMIBOLD, 9.5f, c.fit(Face.SEMIBOLD, 9.5f, Format.block(e.type()), iw - 28), ix + 27, at + 14, Theme.text());
        c.textMid(Face.REGULAR, 7.6f, e.kind().label + (e.incoming() ? ", received" : ", sent by you"), ix + 27, at + 25, Theme.text2());
        at += 38;
        at += Page.row(ui, "Time", precise(e.time()), ix, at, iw);
        at += Page.row(ui, "That is", Format.ago(e.time()), ix, at, iw);
        if (e.what() != null) at += Page.row(ui, "About", e.what().replace('_', ' '), ix, at, iw);
        if (e.count() > 1) at += Page.row(ui, e.kind() == PacketKind.REMOVE ? "Entities" : "Blocks", String.valueOf(e.count()), ix, at, iw);
        if (e.entity() != NONE) at += Page.row(ui, "Entity", "#" + e.entity(), ix, at, iw);
        Entity body = e.entity() == NONE || UnityClient.mc().level == null ? null : UnityClient.mc().level.getEntity(e.entity());
        if (body != null) at += Page.row(ui, "Right now", Format.coords(body.getX(), body.getY(), body.getZ()), ix, at, iw);
        if (e.located()) at += Page.row(ui, "Chunk", e.x() + ", " + e.z(), ix, at, iw);
        at += Page.row(ui, "Size", e.size() == NONE ? "not measured" : PacketDashboard.size(e.size()), ix, at, iw);
        if (e.incoming()) {
            at += Page.row(ui, "Waited", e.waited() == NONE ? "handled at once" : millis(e.waited()), ix, at, iw);
            if (e.handled() != NONE) at += Page.row(ui, "Work", millis(e.handled()), ix, at, iw);
        }
        if (e.trip() != NONE) at += Page.row(ui, "Answer after", e.trip() + " ms", ix, at, iw);
        at += Page.row(ui, "Ping then", e.ping() == NONE ? "not known" : e.ping() + " ms", ix, at, iw) + 6;
        at += frequency(ui, intel, e, ix, at, iw);
        ui.endScroll(x, y + 1, w, h - foot, at - start + 4);
        float half = (w - 30) / 2, by = y + h - 43;
        if (ui.button("timeline/type", "Only this type", x + 12, by, half, 17)) filter.text(text = e.type());
        if (e.entity() != NONE && ui.button("timeline/body", "Only this entity", x + 18 + half, by, half, 17)) filter.entity = e.entity();
        by += 20;
        if (e.located()) {
            if (ui.button("timeline/place", "Only this chunk", x + 12, by, half, 17)) {
                filter.x = e.x();
                filter.z = e.z();
            }
            if (ui.button("timeline/map", "Show the chunk", x + 18 + half, by, half, 17)) page.chunk(e.x(), e.z());
        }
    }

    private final PacketLog.Filter alike = new PacketLog.Filter();
    private int[] rhythm = new int[24];
    private long rhythmAt, rhythmOf = -1;

    /** How often one like it came in the minute around it. */
    private float frequency(Ui ui, PacketIntel intel, PacketLog.Event e, float x, float y, float w) {
        Canvas c = ui.c;
        long now = System.currentTimeMillis(), to = Math.min(now, e.time() + 30_000), from = to - 60_000;
        if (rhythmOf != e.id() || now - rhythmAt > 1000) {
            rhythmOf = e.id();
            rhythmAt = now;
            alike.text(e.type());
            alike.incoming = e.incoming();
            alike.outgoing = !e.incoming();
            alike.entity = e.entity();
            alike.x = e.entity() == NONE ? e.x() : NONE;
            alike.z = e.entity() == NONE ? e.z() : NONE;
            rhythm = intel.log.spread(alike, from, to, rhythm.length);
        }
        int sum = 0, most = 1;
        for (int n : rhythm) {
            sum += n;
            most = Math.max(most, n);
        }
        String same = e.entity() != NONE ? "for this entity" : e.located() ? "for this chunk" : "";
        float at = y + Page.caption(ui, "How often", x, y);
        c.textMid(Face.REGULAR, 7.6f, c.fit(Face.REGULAR, 7.6f, (sum == 1 ? "The only one that minute " : sum + " that minute ") + same, w), x, at + 4, Theme.text2());
        at += 11;
        float each = w / rhythm.length;
        for (int i = 0; i < rhythm.length; i++) {
            float tall = 20f * rhythm[i] / most;
            c.rect(x + i * each, at, each - 1, 20, 1, Theme.veil(0.03f));
            if (rhythm[i] > 0) c.rect(x + i * each, at + 20 - Math.max(1, tall), each - 1, Math.max(1, tall), 1, e.kind().color());
        }
        float mark = x + w * (e.time() - from) / 60_000f;
        c.poly(Theme.text(), mark - 2.5f, at + 25, mark, at + 21.5f, mark + 2.5f, at + 25);
        return at + 28 - y;
    }
}

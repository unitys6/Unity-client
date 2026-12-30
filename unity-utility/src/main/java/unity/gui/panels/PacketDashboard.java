package unity.gui.panels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import unity.UnityClient;
import unity.gui.components.Plot;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.networking.sense.PacketIntel;
import unity.networking.sense.PacketKind;
import unity.networking.sense.PacketKind.Group;
import unity.networking.sense.PacketRates;
import unity.networking.sense.PacketRates.Measure;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;

/** PacketSense's first tab: the last minutes in charts that share one time axis. */
final class PacketDashboard {
    private static final List<String> RANGES = List.of("1 min", "5 min", "15 min", "1 hour");
    private static final int[] SECONDS = {1, 5, 15, 60};
    private static final int BINS = 60;
    /** The same colour means the same everywhere on this page; grey is the other half of a pair. */
    private static final int TERRAIN = Group.TERRAIN.color, ENTITIES = Group.ENTITIES.color, YOU = Group.YOU.color, GREY = Group.OTHER.color;

    /** One line of the table of the busiest packets. */
    private record Busy(String type, PacketKind kind, boolean incoming, int count, long bytes) {}

    private final Plot plot = new Plot();
    private int range;
    private long readAt, from;
    private int readRange = -1;
    private List<Plot.Series> groups, chunks, blocks, entities, movement, delay, handling, data, kinds;
    private List<Busy> busiest = List.of();
    private float received, sent, bytesIn, bytesOut, handled, worst;

    void draw(Ui ui, float x, float y, float w, float h) {
        PacketIntel intel = UnityClient.get().packets;
        int next = ui.segmented("packets/range", RANGES, range, x, y, Math.min(230, w * 0.45f), 17);
        if (next != range) range = next;
        Canvas c = ui.c;
        c.textRight(Face.REGULAR, 7.6f, "Averages over " + (SECONDS[range] == 1 ? "a second" : SECONDS[range] == 60 ? "a minute" : SECONDS[range] + " seconds") + ". Point at a chart to read it", x + w, y + 9, Theme.faint());
        read(intel);
        plot.range(from, BINS, SECONDS[range]);
        y += 23;
        h -= 23;
        float at = ui.beginScroll("packets/dash", x, y, w, h), start = at, iw = w - 9, gap = 7;
        // The latest numbers.
        float tile = (iw - 4 * gap) / 5;
        boolean sizes = intel.measured();
        Plot.stat(ui, "Received", rate(received), "packets a second", Theme.text(), x, at, tile, 44);
        Plot.stat(ui, "Sent", rate(sent), "packets a second", Theme.text(), x + (tile + gap), at, tile, 44);
        Plot.stat(ui, "Data", sizes ? size(bytesIn) + "/s" : "-", sizes ? size(bytesOut) + "/s sent, unpacked" : "not measured in singleplayer", Theme.text(), x + 2 * (tile + gap), at, tile, 44);
        float ping = last(delay.get(0)), trip = last(delay.get(1));
        Plot.stat(ui, "Ping", ping < 0 ? "-" : Math.round(ping) + " ms", trip < 0 ? "as the server measures it" : "last answer after " + Math.round(trip) + " ms", ping > 250 ? 0xFFF5B83D : Theme.text(), x + 3 * (tile + gap), at, tile, 44);
        Plot.stat(ui, "Work", Plot.amount(handled) + " ms", "a second, longest " + Plot.amount(worst) + " ms", worst >= 50 ? 0xFFF5B83D : Theme.text(), x + 4 * (tile + gap), at, tile, 44);
        at += 44 + gap;
        plot.columns(ui, "packets/all", "Packets received", "a second", groups, Plot::amount, x, at, iw, 118);
        at += 118 + gap;
        float half = (iw - gap) / 2;
        plot.columns(ui, "packets/chunks", "Chunks", "loaded and unloaded a second", chunks, Plot::amount, x, at, half, 92);
        plot.columns(ui, "packets/blocks", "Terrain updates", "a second", blocks, Plot::amount, x + half + gap, at, half, 92);
        at += 92 + gap;
        plot.columns(ui, "packets/entities", "Entities", "coming and going a second", entities, Plot::amount, x, at, half, 92);
        plot.columns(ui, "packets/movement", "Entity updates", "a second", movement, Plot::amount, x + half + gap, at, half, 92);
        at += 92 + gap;
        plot.lines(ui, "packets/delay", "Latency", "worst of each stretch", delay, v -> Plot.amount(v) + " ms", x, at, half, 92);
        plot.columns(ui, "packets/work", "Time your game spends on packets", "a second", handling, v -> Plot.amount(v) + " ms", x + half + gap, at, half, 92);
        at += 92 + gap;
        if (sizes) {
            plot.columns(ui, "packets/data", "Data", "a second, before compression", data, PacketDashboard::size, x, at, iw, 92);
            at += 92 + gap;
        }
        List<Plot.Mark> marks = new ArrayList<>();
        for (PacketIntel.Moment m : intel.moments()) marks.add(new Plot.Mark(m.time(), m.sort().icon, m.sort().color, m.sort().label, m.text()));
        List<String> icons = new ArrayList<>();
        for (PacketKind k : PacketKind.ALL) icons.add(k.icon);
        float tall = 36 + 12 + PacketKind.ALL.length * 10.5f;
        plot.heat(ui, "packets/heat", "Activity", "packets a second, by kind", kinds, icons, marks, Plot::amount, x, at, iw, tall);
        at += tall + gap;
        at += table(ui, x, at, iw);
        ui.endScroll(x, y, w, h, at - start);
    }

    private float table(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        float row = 13, h = 38 + Math.max(1, busiest.size()) * row + 6;
        ui.panel(x, y, w, h);
        float used = ui.label(Face.SEMIBOLD, 8, "Busiest packets", x + 10, y + 11, Theme.text());
        c.textMid(Face.REGULAR, 7.4f, "of those still in the timeline from this time", x + 16 + used, y + 11, Theme.faint());
        float name = x + 24, kind = x + w * 0.42f, count = x + w * 0.76f, bytes = x + w - 10, at = y + 26;
        c.textMid(Face.REGULAR, 7.2f, "Packet", name, at, Theme.faint());
        c.textMid(Face.REGULAR, 7.2f, "About", kind, at, Theme.faint());
        c.textRight(Face.REGULAR, 7.2f, "Count", count, at, Theme.faint());
        c.textRight(Face.REGULAR, 7.2f, "Data", bytes, at, Theme.faint());
        at += 6;
        c.rect(x + 10, at, w - 20, c.pixel(), 0, Theme.veil(0.10f));
        int most = busiest.isEmpty() ? 1 : busiest.getFirst().count;
        for (Busy b : busiest) {
            float cy = at + row / 2 + 1;
            c.icon(b.incoming ? "arrow-down" : "arrow-up", x + 15, cy, 7, Theme.text2());
            c.textMid(Face.REGULAR, 7.8f, c.fit(Face.REGULAR, 7.8f, Format.block(b.type), kind - name - 8), name, cy, Theme.text());
            c.rect(kind, cy - 2.75f, 5.5f, 5.5f, 1.5f, b.kind.color());
            c.textMid(Face.REGULAR, 7.6f, b.kind.label, kind + 10, cy, Theme.text2());
            float bw = (count - kind - 110) * b.count / most;
            c.rect(count - 34 - bw, cy - 1.5f, bw, 3, 1.5f, Theme.fade(Theme.accent(), 0.75f));
            c.textRight(Face.MONO, 7.6f, Format.count(b.count), count, cy, Theme.text());
            c.textRight(Face.MONO, 7.6f, b.bytes <= 0 ? "-" : size(b.bytes), bytes, cy, Theme.text2());
            at += row;
        }
        if (busiest.isEmpty()) c.textMid(Face.REGULAR, 7.8f, "Nothing in this time", name, at + row / 2 + 1, Theme.faint());
        return h;
    }

    /** Four times a second is plenty for numbers that change once a second. */
    private void read(PacketIntel intel) {
        long now = System.currentTimeMillis();
        if (range == readRange && now - readAt < 250) return;
        readAt = now;
        boolean other = range != readRange;
        readRange = range;
        int seconds = SECONDS[range];
        from = (PacketRates.last(now, seconds) - (long) (BINS - 1) * seconds) * 1000;
        PacketRates r = intel.rates;
        groups = new ArrayList<>();
        for (Group g : Group.values()) groups.add(new Plot.Series(g.label, g.color, r.of(g, now, BINS, seconds)));
        chunks = List.of(series("Loaded", TERRAIN, PacketKind.CHUNK, now), series("Unloaded", GREY, PacketKind.UNLOAD, now));
        blocks = List.of(series("Blocks", TERRAIN, PacketKind.BLOCK, now), series("Sections and light", GREY, PacketKind.SECTION, now));
        entities = List.of(series("Appeared", ENTITIES, PacketKind.SPAWN, now), series("Removed", GREY, PacketKind.REMOVE, now));
        movement = List.of(series("Movement", ENTITIES, PacketKind.MOVE, now), series("Details", GREY, PacketKind.ENTITY, now));
        delay = List.of(new Plot.Series("Ping", GREY, r.of(Measure.PING, now, BINS, seconds)), new Plot.Series("Answers to you", YOU, r.of(Measure.TRIP, now, BINS, seconds)));
        float[] spent = r.of(Measure.HANDLED, now, BINS, seconds);
        for (int i = 0; i < BINS; i++) spent[i] /= 1000;
        handling = List.of(new Plot.Series("Time spent", TERRAIN, spent));
        data = List.of(new Plot.Series("Received", TERRAIN, r.of(Measure.BYTES_IN, now, BINS, seconds)), new Plot.Series("Sent", YOU, r.of(Measure.BYTES_OUT, now, BINS, seconds)));
        kinds = new ArrayList<>();
        for (PacketKind k : PacketKind.ALL) kinds.add(new Plot.Series(k.label, k.color(), r.of(k, now, BINS, seconds)));
        // Averages of the last five seconds, so the numbers can be read.
        received = mean(r, Measure.RECEIVED, now);
        sent = mean(r, Measure.SENT, now);
        bytesIn = mean(r, Measure.BYTES_IN, now);
        bytesOut = mean(r, Measure.BYTES_OUT, now);
        handled = mean(r, Measure.HANDLED, now) / 1000;
        worst = 0;
        for (float v : r.of(Measure.WORST, now, BINS, seconds)) worst = Math.max(worst, v / 1000);
        // The whole log is read for this one.
        if (other || now / 1000 % 2 == 0) busiest = busiest(intel);
    }

    private Plot.Series series(String label, int color, PacketKind kind, long now) {
        return new Plot.Series(label, color, UnityClient.get().packets.rates.of(kind, now, BINS, SECONDS[range]));
    }

    private static float mean(PacketRates r, Measure m, long now) {
        float sum = 0;
        for (float v : r.of(m, now, 5, 1)) sum += v;
        return sum / 5;
    }

    private static final class Tally {
        PacketKind kind;
        int count;
        long bytes;
    }

    private List<Busy> busiest(PacketIntel intel) {
        Map<String, Tally> in = new HashMap<>(), out = new HashMap<>();
        intel.log.since(from, (kind, incoming, type, time, cx, cz, entity, bytes) -> {
            Tally t = (incoming ? in : out).computeIfAbsent(type, k -> new Tally());
            t.kind = kind;
            t.count++;
            t.bytes += bytes;
        });
        List<Busy> all = new ArrayList<>();
        in.forEach((type, t) -> all.add(new Busy(type, t.kind, true, t.count, t.bytes)));
        out.forEach((type, t) -> all.add(new Busy(type, t.kind, false, t.count, t.bytes)));
        all.sort(Comparator.comparingInt(b -> -b.count));
        return all.subList(0, Math.min(10, all.size()));
    }

    private static float last(Plot.Series s) {
        for (int i = s.values().length - 1; i >= 0; i--) if (s.values()[i] >= 0) return s.values()[i];
        return -1;
    }

    private static String rate(float v) {
        return Plot.amount(v);
    }

    static String size(double bytes) {
        return bytes >= 1024 * 1024 ? Format.number(bytes / 1024 / 1024, 1) + " MB" : bytes >= 1024 ? Format.number(bytes / 1024, bytes < 10_240 ? 1 : 0) + " kB" : Math.round(bytes) + " B";
    }
}

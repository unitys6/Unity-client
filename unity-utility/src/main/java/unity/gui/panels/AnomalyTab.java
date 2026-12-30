package unity.gui.panels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.world.TerrainAnomalies;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.analysis.Classification;
import unity.world.analysis.Evidence.Kind;
import unity.world.analysis.RegionAnalyzer.Finding;
import unity.world.analysis.RegionAnalyzer.Result;
import unity.world.analysis.Site;

/** The Terrain Anomaly Detector's findings: each with its class, how sure it is, why, where and when. */
final class AnomalyTab {
    private enum Group {
        ALL("All", f -> true),
        PLACES("Places", f -> false),
        DUG("Excavation", f -> f.kind() == Kind.TUNNEL || f.kind() == Kind.STAIRS || f.kind() == Kind.SHAFT || f.kind() == Kind.ROOM || f.kind() == Kind.FILLED),
        SHAPES("Shapes", f -> f.kind() == Kind.FLATTENED || f.kind() == Kind.SURFACE_CUT || f.kind() == Kind.TERRAIN),
        PATTERNS("Patterns", f -> f.kind() == Kind.PATTERN),
        AREAS("Areas", f -> f.kind() == Kind.REGION),
        CHANGES("Differences", f -> f.kind() == Kind.HISTORY || f.kind() == Kind.SEED);

        final String label;
        final Predicate<Finding> of;

        Group(String label, Predicate<Finding> of) {
            this.label = label;
            this.of = of;
        }
    }

    /** A finding or a place, in the same terms. */
    private record Entry(Group group, String icon, String title, String type, int color, String detail, float sure, int x, int y, int z, int[] box, int chunks, long time) {}

    private static final List<String> SORTS = List.of("Surest", "Nearest", "Newest"), GROUPS = java.util.Arrays.stream(Group.values()).map(g -> g.label).toList();
    private final WorldPage page;
    private final int[] counts = new int[Group.values().length];
    private Group group = Group.ALL;
    private int sort;
    private Result known;
    private List<Entry> entries = List.of();

    AnomalyTab(WorldPage page) {
        this.page = page;
    }

    private void gather(Result r) {
        if (r == known) return;
        known = r;
        List<Entry> out = new ArrayList<>();
        for (Site s : r.sites()) {
            out.add(new Entry(Group.PLACES, s.kind() == Site.Kind.BASE ? "house" : "map-pin", s.title(), s.kind().label, s.kind().color, s.why(), s.score() / 100f, s.x(), s.y(), s.z(), s.box(), s.chunks(), s.time()));
        }
        for (Finding f : r.findings()) {
            Group g = Group.ALL;
            for (Group of : Group.values()) if (of != Group.ALL && of.of.test(f)) g = of;
            Classification c = f.classification();
            String icon = switch (f.kind()) {
                case TUNNEL, STAIRS, SHAFT, ROOM -> "pickaxe";
                case FLATTENED, SURFACE_CUT -> "ruler";
                case PATTERN -> "grid-3x3";
                case HISTORY -> "history";
                case SEED -> "globe";
                case REGION -> "layers";
                default -> "mountain";
            };
            out.add(new Entry(g, icon, f.title(), c.label, c.color, f.detail(), f.confidence(), f.centreX(), f.box()[1], f.centreZ(), f.box(), f.chunks(), f.time()));
        }
        entries = out;
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        TerrainAnomalies module = UnityClient.get().modules.get(TerrainAnomalies.class);
        gather(UnityClient.get().world.region());
        Vec3 me = UnityClient.mc().player.position();
        List<Entry> certain = entries.stream().filter(e -> module.certain(e.sure)).toList();
        java.util.Arrays.fill(counts, 0);
        for (Entry e : certain) {
            counts[0]++;
            if (e.group != Group.ALL) counts[e.group.ordinal()]++;
        }
        group = Group.values()[ui.pills("anomalies/group", GROUPS, counts, group.ordinal(), x, y, w - 178)];
        sort = ui.segmented("anomalies/sort", SORTS, sort, x + w - 170, y, 170, 17);
        y += 25;
        h -= 25;
        Comparator<Entry> order = switch (sort) {
            case 1 -> Comparator.comparingDouble(e -> me.distanceToSqr(e.x, me.y, e.z));
            case 2 -> Comparator.comparingLong(e -> -e.time);
            // A place says more than any one shape in it.
            default -> Comparator.comparingDouble(e -> -(e.group == Group.PLACES ? 1 : 0) - e.sure * (1 + Math.log(e.chunks)) / 10);
        };
        List<Entry> shown = certain.stream().filter(e -> group == Group.ALL || e.group == group).sorted(order).limit(200).toList();
        int left = entries.size() - certain.size();
        if (shown.isEmpty()) {
            Page.empty(ui, "Nothing unusual so far", "Tunnels, shafts, flattened ground, straight cuts and changed areas show up here." + (left > 0 ? " " + left + " less certain ones are left out." : ""), x, y, w, h);
            return;
        }
        float at = ui.beginScroll("anomalies", x, y, w, h), start = at;
        for (int i = 0; i < shown.size(); i++) at += card(ui, i, shown.get(i), me, x, at, w - 9) + 6;
        if (left > 0) {
            c.textCentered(Face.REGULAR, 7.6f, left + (left == 1 ? " finding" : " findings") + " below " + Math.round(module.least() * 100) + "% left out. The module's Confidence setting decides that", x + w / 2, at + 6, Theme.faint());
            at += 14;
        }
        ui.endScroll(x, y, w, h, at - start);
    }

    private float card(Ui ui, int i, Entry e, Vec3 me, float x, float y, float w) {
        Canvas c = ui.c;
        List<String> lines = c.wrap(Face.REGULAR, 8, e.detail, w - 214);
        float h = Math.max(48, 40 + lines.size() * 10.5f);
        if (!c.visible(x, y, w, h)) return h;
        Page.card(ui, x, y, w, h);
        c.rect(x + 10, y + 10, 20, 20, 6, Theme.alpha(e.color, 0x26));
        c.icon(e.icon, x + 20, y + 20, 11, e.color);
        float tx = x + 38, used = c.textMid(Face.SEMIBOLD, 9, c.fit(Face.SEMIBOLD, 9, e.title, w - 230), tx, y + 14, Theme.text());
        float pw = ui.labelWidth(Face.SEMIBOLD, 6.8f, e.type) + 10;
        c.rect(tx + used + 7, y + 8.5f, pw, 11, 5.5f, Theme.alpha(e.color, 0x30));
        ui.labelCentered(Face.SEMIBOLD, 6.8f, e.type, tx + used + 7 + pw / 2, y + 14, Theme.mix(e.color, Theme.text(), 0.4f));
        for (int k = 0; k < lines.size(); k++) c.textMid(Face.REGULAR, 8, lines.get(k), tx, y + 27 + k * 10.5f, Theme.text2());
        int[] b = e.box;
        c.textMid(Face.REGULAR, 7.2f, (b[3] - b[0] + 1) + " x " + (b[4] - b[1] + 1) + " x " + (b[5] - b[2] + 1) + " blocks" + (e.chunks > 1 ? " over " + e.chunks + " chunks" : "") + ", seen " + Format.ago(e.time), tx, y + h - 9, Theme.faint());
        // How sure, as a number and a bar.
        float rx = x + w - 12;
        c.textRight(Face.SEMIBOLD, 9, Math.round(e.sure * 100) + "%", rx, y + 13, Theme.text());
        c.rect(rx - 62, y + 11.5f, 36, 3, 1.5f, Theme.veil(0.12f));
        c.rect(rx - 62, y + 11.5f, 36 * e.sure, 3, 1.5f, e.color);
        c.textRight(Face.MONO, 7.5f, e.x + ", " + e.y + ", " + e.z, rx, y + 26, Theme.text2());
        c.textRight(Face.MONO, 7.5f, Format.distance(Math.hypot(e.x - me.x, e.z - me.z)), rx - 40, y + h - 10, Theme.text2());
        if (ui.icon("anomaly/map/" + i, "map", rx - 24, y + h - 10, 9, "Show on the map")) page.open(e.x >> 4, e.z >> 4);
        if (ui.icon("anomaly/wp/" + i, "map-pin", rx - 6, y + h - 10, 9, "Save a waypoint")) WorldPage.waypoint(e.title, e.x, e.y, e.z);
        return h;
    }
}

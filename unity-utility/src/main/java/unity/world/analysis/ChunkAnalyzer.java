package unity.world.analysis;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import unity.world.analysis.BlockTraits.Space;
import unity.world.analysis.BlockTraits.Traits;
import unity.world.analysis.Evidence.Kind;
import unity.world.chunks.BlockVolume;
import unity.world.growth.Exposure;
import unity.world.growth.Growth;
import unity.world.seed.SeedDiff;
import unity.world.underground.ChunkExtras;

/**
 * ChunkSleuth's detectors. Pure computation on a {@link BlockVolume}, run on a worker thread. What was dug
 * is {@link DigFinder}'s work.
 */
public final class ChunkAnalyzer {
    private static final byte OPEN = DigFinder.OPEN, FLUID = DigFinder.FLUID, SOLID = DigFinder.SOLID;
    private static final int SPOTS = 24, CELLAR = 8, HOARD = 6, PACKED = 4, DUG = 6, PILLAR = 16, TURNED = 8;

    private final int cx, cz;
    private final BlockVolume v;
    private final int h;
    private final byte[] space;
    private final int[] ground = new int[256];
    private final List<Evidence> evidence = new ArrayList<>();
    private List<Dig> digs = List.of();
    private final List<ChunkReport.Spot> spots = new ArrayList<>();

    private final Masking masking;
    private final Collection<Structures> near;
    private final List<ChunkExtras.Orphan> listed;
    /** How the seed makes this chunk, compared with how it is, or null when that isn't known. Settles whatever would be a guess otherwise. */
    private final SeedDiff.Result land;
    private final List<NameLog.Named> named;

    private ChunkAnalyzer(int cx, int cz, BlockVolume volume, Masking masking, Collection<Structures> near, List<ChunkExtras.Orphan> listed, SeedDiff.Result land, List<NameLog.Named> named) {
        this.named = named;
        this.land = land == null || land.foreign() ? null : land;
        this.listed = listed;
        this.masking = masking;
        this.near = near;
        this.cx = cx;
        this.cz = cz;
        v = volume;
        h = volume.height;
        space = new byte[h * 256];
    }

    /**
     * @param changes  difference from the last visit, or null
     * @param activity block changes the server has sent while watching
     * @param exposure how long the chunk was kept loaded, or null when nobody looked
     * @param masking  which of the blocks can be relied on
     * @param near     structures that reach into this chunk from others, see {@link Structures#around}
     * @param listed   chests and the like the server listed without sending their blocks
     * @param land     what isn't as the world's seed makes it, or null when that isn't known
     * @param named    what the lists of the sections name that isn't there
     */
    public static ChunkReport analyze(int cx, int cz, long time, BlockVolume volume, ChunkReport.Changes changes, int activity, Exposure exposure, Masking masking, Collection<Structures> near, List<ChunkExtras.Orphan> listed, SeedDiff.Result land, List<NameLog.Named> named) {
        return new ChunkAnalyzer(cx, cz, volume, masking, near, listed, land, named).run(time, changes, activity, exposure == null ? Exposure.UNKNOWN : exposure);
    }

    public static ChunkReport analyze(int cx, int cz, long time, BlockVolume volume, ChunkReport.Changes changes, int activity, Exposure exposure, Masking masking, Collection<Structures> near, List<ChunkExtras.Orphan> listed, SeedDiff.Result land) {
        return analyze(cx, cz, time, volume, changes, activity, exposure, masking, near, listed, land, List.of());
    }

    public static ChunkReport analyze(int cx, int cz, long time, BlockVolume volume, ChunkReport.Changes changes, int activity, Exposure exposure, Masking masking, Collection<Structures> near, List<ChunkExtras.Orphan> listed) {
        return analyze(cx, cz, time, volume, changes, activity, exposure, masking, near, listed, null);
    }

    public static ChunkReport analyze(int cx, int cz, long time, BlockVolume volume, ChunkReport.Changes changes, int activity, Exposure exposure) {
        return analyze(cx, cz, time, volume, changes, activity, exposure, Masking.of(volume), Set.of(), List.of());
    }

    public static ChunkReport analyze(int cx, int cz, long time, BlockVolume volume, ChunkReport.Changes changes, int activity) {
        return analyze(cx, cz, time, volume, changes, activity, null);
    }

    private ChunkReport run(long time, ChunkReport.Changes changes, int activity, Exposure exposure) {
        String[] palette = v.palette();
        Traits[] traits = new Traits[palette.length];
        for (int i = 0; i < palette.length; i++) traits[i] = BlockTraits.of(palette[i]);
        short[] cells = v.cells();
        int[] counts = new int[palette.length];
        // Air or plain rock at the very bottom says nothing: it's the void, or the server holding something back.
        int blank = masking.held * 256, caveAir = -1;
        for (int i = 0; i < palette.length; i++) if (palette[i].equals("minecraft:cave_air")) caveAir = i;
        BitSet generated = new BitSet(caveAir < 0 ? 0 : cells.length);
        for (int i = 0; i < cells.length; i++) {
            int id = cells[i];
            // Made-up blocks aren't there at all.
            if (!masking.swapped(i)) counts[id]++;
            if (id == caveAir) generated.set(i);
            space[i] = masking.notOpen(i) ? SOLID : traits[id].space() == Space.OPEN ? OPEN : traits[id].space() == Space.FLUID ? FLUID : SOLID;
        }

        // The ground: the highest rock or soil in each column (trees and buildings don't count).
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        double sum = 0;
        for (int c = 0; c < 256; c++) {
            int y = h - 1;
            while (y > 0 && !traits[cells[y << 8 | c]].host()) y--;
            ground[c] = y;
            min = Math.min(min, y);
            max = Math.max(max, y);
            sum += y;
        }
        double rough = 0;
        for (int c = 0; c < 256; c++) {
            if ((c & 15) < 15) rough += Math.abs(ground[c] - ground[c + 1]);
            if (c < 240) rough += Math.abs(ground[c] - ground[c + 16]);
        }
        ChunkReport.Surface surface = new ChunkReport.Surface(min + v.minY, max + v.minY, sum / 256 + v.minY, rough / 480);

        ChunkReport.Part[] parts = new ChunkReport.Part[palette.length];
        for (int i = 0; i < parts.length; i++) parts[i] = part(traits[i]);
        short[][] layers = new short[h / 16][ChunkReport.Part.ALL.length];
        for (int i = blank; i < cells.length; i++) layers[i >> 12][parts[cells[i]].ordinal()]++;

        int underground = 0, open = 0, host = 0;
        Map<String, int[]> ores = new TreeMap<>();
        Map<String, Integer> showing = new TreeMap<>();
        for (int c = 0; c < 256; c++) {
            for (int y = 0; y < ground[c]; y++) {
                int i = y << 8 | c;
                Traits t = traits[cells[i]];
                if (i >= blank) {
                    underground++;
                    if (space[i] != SOLID) open++;
                    if (t.host()) host++;
                }
                if (t.ore() == null) continue;
                ores.computeIfAbsent(t.ore(), k -> new int[(h + ChunkReport.BIN - 1) / ChunkReport.BIN])[y / ChunkReport.BIN]++;
                if (beside(i)) showing.merge(t.ore(), 1, Integer::sum);
            }
        }
        double caves = underground == 0 ? 0 : (double) open / underground;

        Map<String, Integer> blocks = new HashMap<>();
        for (int i = 0; i < palette.length; i++) if (counts[i] > 0) blocks.merge(palette[i].replace("minecraft:", ""), counts[i], Integer::sum);
        Map<String, Integer> sorted = new LinkedHashMap<>();
        blocks.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> sorted.put(e.getKey(), e.getValue()));

        boolean obfuscated = masking.faked();

        Set<Structures> own = EnumSet.noneOf(Structures.class);
        own.addAll(Structures.in(blocks, near));
        for (ChunkExtras.Orphan o : listed) if (Structures.listed(o.type()) instanceof Structures s) own.add(s);
        List<Structures> signs = List.copyOf(own), structures = new ArrayList<>(signs);
        own.addAll(near);
        for (Structures s : near) if (!signs.contains(s) && blocks.keySet().stream().anyMatch(b -> BlockTraits.of("minecraft:" + b).placed() > 0 && s.explains(b))) structures.add(s);
        // Where no blocks come through, one that's known by its shape has nothing else to show for itself.
        if (masking.summary.cover() > 0) for (Structures s : Blueprints.KNOWN) if (near.contains(s) && !structures.contains(s)) structures.add(s);
        for (Structures s : structures) {
            evidence.add(new Evidence(Kind.STRUCTURE, capital(s.label), (signs.contains(s) ? "The blocks of " + s.label + " are here" : capital(s.label) + " stands close by") + ", so building blocks that match it aren't counted.", 0, 0.8f, null));
        }
        if (obfuscated) {
            evidence.add(new Evidence(Kind.OBFUSCATED, "Ores aren't real here", String.format(java.util.Locale.ROOT, "%.0f%% of the rock is ore, which generation never does. The server swaps buried blocks for others. Caves, tunnels, rooms and what touches them are real.", 100 * masking.ores), 0, 0.95f, null));
        }
        // Once it's known what came with the land, a structure explains nothing more: what's left isn't part of one.
        Collection<Structures> doubted = land == null ? own : Set.of();
        boolean[][] explained = land == null ? explained(structures, blocks) : new boolean[palette.length][3];
        placedBlocks(explained);
        packed(doubted);
        hidden(doubted);
        named(doubted, blocks);
        // Swapped blocks don't matter here: open space and the walls around it are sent as they are.
        digs = new DigFinder(cx, cz, v.minY, h, space, ground, generated).find();
        // A cave the server has shown only half of is cut off flat, and looks dug. A shaft stays one, however much of it is missing.
        if (masking.summary.filler() != Masking.Filler.NONE) {
            int cut = v.minY + masking.summary.held();
            digs = digs.stream().filter(d -> d.type() == Dig.Type.SHAFT || d.box()[1] > cut + 1).toList();
        }
        if (land != null) digs = digs.stream().filter(d -> made(d.box()) * 2 >= d.volume()).toList();
        if (near.contains(Structures.DRAGON_ISLAND)) digs = digs.stream().filter(d -> !Structures.arrival(d.box())).toList();
        digging(land == null ? structures : List.of());
        filled(land == null ? own : List.of());
        turned(counts);
        foreign(own);
        spots(explained);
        patterns(traits, land == null ? structures : List.of());
        if (land == null) {
            flattened(rough / 480);
            cuts();
            if (!islands()) terrain(surface, caves);
        } else {
            evidence.removeIf(e -> e.kind() == Kind.PATTERN && made(e.box()) < 3);
            different();
        }
        if (changes != null && changes.deep() > 0) {
            int n = changes.deep();
            float weight = (float) Math.min(0.75, 0.12 + Math.log10(n) * 0.22);
            evidence.add(new Evidence(Kind.HISTORY, n + (n == 1 ? " block differs underground" : " blocks differ underground"), "In all, " + changes.placed() + " added, " + changes.removed() + " removed and " + changes.replaced()
                + " swapped since your last visit." + (changes.mined().isEmpty() ? "" : " Ore that's gone: " + mined(changes.mined()) + "."), weight, 0.9f, changes.box()));
        }
        if (activity > 0) {
            evidence.add(new Evidence(Kind.ACTIVITY, activity + (activity == 1 ? " live change" : " live changes"), activity + " blocks changed underground while you were near.",
                (float) Math.min(0.5, activity / 100.0), 0.6f, null));
        }
        // Where blocks aren't sent, a hall full of chests has nothing square about it but its walls.
        if (masking.since > 0) {
            evidence.add(new Evidence(Kind.OBFUSCATED, "As last seen", "The server only sends the shape of this ground now. It showed the real blocks before, and those are what you see here. Open space is as it is now.", 0, 0.8f, null));
        }
        Rows rows = masking.summary.cover() > 0 ? Rows.of(space, generated, masking.summary.cover()) : null;
        List<Wall> walls = rows == null ? List.of() : WallFinder.find(cx, cz, v.minY, rows);
        List<Edge> edges = rows == null ? List.of() : EdgeFinder.find(cx, cz, v.minY, rows);
        walls(walls);
        growth(exposure);
        evidence.sort(Comparator.comparingDouble(e -> -e.strength()));
        return new ChunkReport(cx, cz, time, v.minY, h, surface, caves, underground, host, sorted, ores, showing, layers, obfuscated, changes, activity, evidence, digs, walls, edges, List.copyOf(spots), lights(explained), List.copyOf(structures), signs, List.copyOf(own), exposure, masking.summary, land);
    }

    /** Whether a cell is known to be as the seed made it. */
    private boolean natural(int cell) {
        return land != null && land.natural(cell);
    }

    /** How many cells of a box in the world aren't as the seed made them. */
    private int made(int[] b) {
        return land.within(b[0] - cx * 16, b[1] - v.minY, b[2] - cz * 16, b[3] - cx * 16, b[4] - v.minY, b[5] - cz * 16);
    }

    /** What was dug or built since the land was made. Close to the surface animals, monsters and roots leave their marks too. */
    private void different() {
        int n = 0;
        for (SeedDiff.Spot s : land.spots()) {
            if (s.gone() < DUG && s.built() == 0 || n++ == 5) continue;
            double weight = 0.95 * (1 - Math.exp(-(s.gone() / 14.0 + s.built() * 0.35))) * (s.deep() ? 1 : 0.35);
            evidence.add(new Evidence(Kind.SEED, capital(s.words()), "The world's seed makes this place another way" + (s.built() == 0 ? ": there was rock here." : ". Placed: " + s.what(4) + "."), (float) weight, 0.95f, new int[] {s.x0(), s.y0(), s.z0(), s.x1(), s.y1(), s.z1()}));
        }
    }

    /** Whether a cell touches open space, as far as this chunk shows. */
    private boolean beside(int i) {
        int x = i & 15, z = i >> 4 & 15, y = i >> 8;
        return x > 0 && space[i - 1] == OPEN || x < 15 && space[i + 1] == OPEN || z > 0 && space[i - 16] == OPEN || z < 15 && space[i + 16] == OPEN
            || y > 0 && space[i - 256] == OPEN || y < h - 1 && space[i + 256] == OPEN;
    }

    /** "12 diamond, 3 gold", most first. */
    public static String mined(Map<String, Integer> ores) {
        return String.join(", ", ores.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).map(e -> e.getValue() + " " + e.getKey()).toList());
    }

    private static ChunkReport.Part part(Traits t) {
        if (t.ore() != null) return ChunkReport.Part.ORE;
        if (t.host()) return ChunkReport.Part.ROCK;
        if (t.space() == Space.FLUID) return ChunkReport.Part.FLUID;
        if (t.placed() >= 0.3f) return ChunkReport.Part.BUILT;
        return t.space() == Space.OPEN ? ChunkReport.Part.OPEN : ChunkReport.Part.OTHER;
    }

    /** Time somebody spent nearby. That says nothing about whether they touched this chunk, so it adds nothing to the score. */
    private void growth(Exposure e) {
        if (e.atLeast() >= 1200) {
            evidence.add(new Evidence(Kind.GROWTH, "Kept loaded for " + Exposure.words(e.atLeast()) + " or more", "Going by how far its " + e.by().label
                + " has grown. That only happens while somebody is near, or something keeps the chunk loaded." + (e.own() < 0 ? " You've been here before, so some of it may be your own time." : e.own() > 60 ? " Your own earlier visits are taken off." : ""), 0, 0.95f, null));
        }
        tended(e.tended());
        if (e.grownGeode()) {
            // Somebody stayed near for hours. Where that may have been you, it says less.
            int[] g = e.geode();
            evidence.add(new Evidence(Kind.GROWTH, "Grown amethyst", e.clusters() + " of " + e.faces() + " sides carry a full crystal. A new geode has far fewer; the rest took hours to grow, and they only grow while somebody is near.",
                e.own() == 0 ? 0.4f : 0.15f, 0.95f, g == null ? null : new int[] {g[0] - 3, g[1] - 3, g[2] - 3, g[0] + 3, g[1] + 3, g[2] + 3}));
        }
        if (e.since() != null && e.since().atLeast() >= 300) {
            evidence.add(new Evidence(Kind.GROWTH, "Somebody was here since your last visit", "Plants here grew by " + e.since().steps() + " stages. That takes the chunk " + Exposure.words(e.since().atLeast()) + " of being loaded at least, while you were away.", 0, 0.95f, null));
        }
    }

    /** Plants that generation only leaves finished, and that aren't. */
    private void tended(Growth.Tended t) {
        int sure = t.bamboo() + t.planted();
        if (sure == 0 && t.picked() < 4) return;
        List<String> what = new ArrayList<>();
        if (t.bamboo() > 0) what.add(t.bamboo() + (t.bamboo() == 1 ? " stalk" : " stalks") + " of bamboo still growing, and wild bamboo is finished from the start");
        if (t.planted() > 0) what.add(t.planted() + (t.planted() == 1 ? " berry bush" : " berry bushes") + " just planted");
        if (t.picked() > 0) what.add(t.picked() + (t.picked() == 1 ? " berry bush" : " berry bushes") + " picked, by somebody or a fox");
        double weight = Math.min(0.6, sure == 0 ? 0 : 0.14 + 0.1 * Math.log(sure) / Math.log(2)) + (t.picked() < 4 ? 0 : Math.min(0.15, 0.04 + t.picked() * 0.01));
        int at = t.cell(), x = cx * 16 + (at & 15), y = v.minY + (at >> 8), z = cz * 16 + (at >> 4 & 15);
        evidence.add(new Evidence(Kind.TENDED, sure > 0 ? sure + (sure == 1 ? " plant" : " plants") + " somebody cut or planted" : t.picked() + " berry bushes picked", capital(String.join("; ", what)) + ".", (float) weight, sure > 0 ? 0.9f : 0.5f,
            new int[] {x, y, z, x, y, z}));
    }

    /** Which part of a column a cell is in: 0 above the ground, 1 in it, 2 well below, where nothing that stands on it reaches. */
    private int zone(int i) {
        int y = i >> 8, top = ground[i & 255];
        return y > top ? 0 : y >= top - CELLAR ? 1 : 2;
    }

    /** For each block of the palette and each {@link #zone}, whether a structure accounts for it there. */
    private boolean[][] explained(Collection<Structures> structures, Map<String, Integer> blocks) {
        String[] palette = v.palette();
        boolean[][] out = new boolean[palette.length][3];
        for (int p = 0; p < palette.length; p++) {
            String name = palette[p].replace("minecraft:", "");
            int n = blocks.getOrDefault(name, 0);
            // Village hay lands in the cave below when there's one under the square.
            for (Structures s : structures) if (s.explains(name, n)) for (int zone = 0; zone < 3; zone++) out[p][zone] |= !(s.surface && zone == 2 && !name.equals("hay_block")) && !(s.buried && zone == 0);
        }
        return out;
    }

    private void placedBlocks(boolean[][] explained) {
        String[] palette = v.palette();
        int[] counts = new int[palette.length];
        boolean[] wanted = new boolean[palette.length];
        for (int p = 0; p < palette.length; p++) wanted[p] = palette[p].startsWith("minecraft:") && BlockTraits.of(palette[p]).placed() > 0;
        short[] cells = v.cells();
        for (int i = 0; i < cells.length; i++) if (wanted[cells[i]] && !masking.swapped(i) && !explained[cells[i]][zone(i)] && !natural(i)) counts[cells[i]]++;
        double weight = 0;
        int total = 0;
        List<Map.Entry<String, Integer>> named = new ArrayList<>();
        for (int p = 0; p < palette.length; p++) {
            if (counts[p] == 0) continue;
            // The first few of a kind say the most.
            weight += weight(palette[p].substring(10), BlockTraits.of(palette[p]).placed(), counts[p]);
            total += counts[p];
            named.add(Map.entry(palette[p].substring(10), counts[p]));
        }
        if (total == 0 || weight < 0.3) return;
        named.sort(Comparator.comparingDouble(e -> -BlockTraits.of("minecraft:" + e.getKey()).placed() * (1 + Math.log(e.getValue()))));
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < Math.min(3, named.size()); i++) list.append(i == 0 ? "" : ", ").append(named.get(i).getValue()).append(' ').append(named.get(i).getKey().replace('_', ' '));
        evidence.add(new Evidence(Kind.PLACED_BLOCKS, total + (total == 1 ? " placed block" : " placed blocks"),
            "Blocks generation doesn't normally put here: " + list + (named.size() > 3 ? " and " + (named.size() - 3) + " more kinds." : "."),
            (float) (1 - Math.exp(-weight / 3.2)), 0.85f, null));
    }

    private static double weight(String name, float placed, int n) {
        return placed * (1 + Math.log(n)) * (n >= HOARD && BlockTraits.container(name) ? 2 : 1);
    }

    /**
     * Chests, barrels, furnaces and hoppers side by side. In 7455 chunks of untouched world no structure but a mansion has
     * more than {@value #PACKED} within two blocks of each other: they scatter theirs, and people line them up.
     */
    private void packed(Collection<Structures> here) {
        List<ChunkReport.Spot> left = new ArrayList<>();
        String[] palette = v.palette();
        boolean[] wanted = new boolean[palette.length];
        boolean any = false;
        for (int i = 0; i < palette.length; i++) any |= wanted[i] = palette[i].startsWith("minecraft:") && kept(palette[i].substring(10));
        short[] cells = v.cells();
        if (any) for (int i = 0; i < cells.length && left.size() < 2000; i++) if (wanted[cells[i]] && !masking.swapped(i) && !natural(i)) left.add(new ChunkReport.Spot(cx * 16 + (i & 15), (i >> 8) + v.minY, cz * 16 + (i >> 4 & 15), palette[cells[i]].substring(10)));
        for (ChunkExtras.Orphan o : listed) if (kept(o.type()) && !brought(o)) left.add(new ChunkReport.Spot(o.x(), o.y(), o.z(), o.type()));
        int least = here.contains(Structures.MANSION) ? Integer.MAX_VALUE : here.isEmpty() ? 3 : PACKED + 1, most = 0;
        List<ChunkReport.Spot> all = new ArrayList<>();
        while (!left.isEmpty()) {
            List<ChunkReport.Spot> group = new ArrayList<>(List.of(left.removeLast()));
            for (int i = 0; i < group.size(); i++) {
                ChunkReport.Spot at = group.get(i);
                for (java.util.Iterator<ChunkReport.Spot> it = left.iterator(); it.hasNext(); ) {
                    ChunkReport.Spot s = it.next();
                    if (Math.abs(s.x() - at.x()) > 2 || Math.abs(s.y() - at.y()) > 2 || Math.abs(s.z() - at.z()) > 2) continue;
                    group.add(s);
                    it.remove();
                }
            }
            if (group.size() < least) continue;
            most = Math.max(most, group.size());
            all.addAll(group);
        }
        if (all.isEmpty()) return;
        int[] box = RegionAnalyzer.none();
        for (ChunkReport.Spot s : all) RegionAnalyzer.grow(box, new int[] {s.x(), s.y(), s.z(), s.x(), s.y(), s.z()});
        spots.addAll(all.subList(0, Math.min(SPOTS, all.size())));
        evidence.add(new Evidence(Kind.PLACED_BLOCKS, most + " containers side by side", "Chests, barrels, furnaces or hoppers stand packed together. Trial chambers, dungeons and villages scatter theirs.", (float) (1 - Math.exp(-most / 4.5)), 0.9f, box));
    }

    /** Whether it's something to store or work things in, as people put side by side. */
    private static boolean kept(String n) {
        return BlockTraits.container(n) || n.equals("dropper") || n.equals("dispenser") || n.equals("crafter");
    }

    /** Whether the seed puts something the server listed where it is. */
    private boolean brought(ChunkExtras.Orphan o) {
        return land != null && land.brings((o.y() - v.minY) << 8 | (o.z() & 15) << 4 | o.x() & 15, o.type());
    }

    /** What the server listed and left out, unless a structure accounts for it. On such ground nothing else shows a base. */
    private void hidden(Collection<Structures> here) {
        Map<String, Integer> all = new TreeMap<>(), left = new TreeMap<>();
        for (ChunkExtras.Orphan o : listed) all.merge(o.type(), 1, Integer::sum);
        int[] box = RegionAnalyzer.none();
        for (ChunkExtras.Orphan o : listed) {
            if (brought(o)) continue;
            if (BlockTraits.listed(o.type()) == 0 || o.y() < v.minY || o.y() >= v.minY + h) continue;
            int cell = (o.y() - v.minY) << 8 | (o.z() & 15) << 4 | o.x() & 15, n = all.get(o.type());
            // Where no ground was sent at all, nobody can tell whether this is under it.
            int zone = ground[cell & 255] == 0 ? 1 : zone(cell);
            if (here.stream().anyMatch(s -> s.accounts(o.type(), n) && !(s.surface && zone == 2) && !(s.buried && zone == 0))) continue;
            left.merge(o.type(), 1, Integer::sum);
            RegionAnalyzer.grow(box, new int[] {o.x(), o.y(), o.z(), o.x(), o.y(), o.z()});
            if (BlockTraits.base(o.type()) && spots.size() < SPOTS && spots.stream().noneMatch(s -> s.x() == o.x() && s.y() == o.y() && s.z() == o.z())) spots.add(new ChunkReport.Spot(o.x(), o.y(), o.z(), o.type()));
        }
        double weight = 0;
        for (Map.Entry<String, Integer> e : left.entrySet()) weight += weight(e.getKey(), BlockTraits.listed(e.getKey()), e.getValue());
        if (weight < 0.3) return;
        int total = left.values().stream().mapToInt(Integer::intValue).sum();
        String list = String.join(", ", left.entrySet().stream().sorted(Comparator.comparingDouble(e -> -weight(e.getKey(), BlockTraits.listed(e.getKey()), e.getValue()))).limit(3).map(e -> e.getValue() + " " + e.getKey().replace('_', ' ')).toList());
        evidence.add(new Evidence(Kind.PLACED_BLOCKS, total + (total == 1 ? " hidden block" : " hidden blocks"),
            "The server listed these without sending the blocks themselves: " + list + (left.size() > 3 ? " and " + (left.size() - 3) + " more kinds." : "."), (float) (1 - Math.exp(-weight / 3.2)), 0.85f, box));
    }

    /** What only people bring, named in the list of a section that has none of it. */
    private void named(Collection<Structures> here, Map<String, Integer> blocks) {
        Set<String> names = new java.util.TreeSet<>();
        int[] box = RegionAnalyzer.none();
        for (NameLog.Named n : named) {
            // Seen or listed in this chunk: that's counted already.
            if (blocks.containsKey(n.block()) || here.stream().anyMatch(s -> s.explains(n.block())) || listed.stream().anyMatch(o -> n.block().endsWith(o.type()))) continue;
            names.add(n.block());
            int y = v.minY + n.section() * 16;
            RegionAnalyzer.grow(box, new int[] {cx * 16, y, cz * 16, cx * 16 + 15, y + 15, cz * 16 + 15});
        }
        if (names.isEmpty()) return;
        double weight = 0;
        for (String n : names) weight += BlockTraits.of("minecraft:" + n).placed();
        List<String> words = names.stream().limit(4).map(n -> n.replace('_', ' ')).toList();
        evidence.add(new Evidence(Kind.PLACED_BLOCKS, names.size() == 1 ? "A block that isn't shown" : names.size() + " kinds of blocks that aren't shown",
            "What the server sent for this part of the chunk names " + String.join(", ", words) + (names.size() > 4 ? " and " + (names.size() - 4) + " more" : "") + ", but not where. Either the server hides them, or they stood here not long ago.", (float) (1 - Math.exp(-weight / 1.8)), 0.75f, box));
    }

    // ------------------------------------------------------------ digging

    /** Says what the shapes {@link DigFinder} found amount to. */
    private void digging(List<Structures> structures) {
        // Corridors of these are built from templates, whose air can't be told from anybody's digging.
        float doubt = structures.stream().anyMatch(s -> s.halls) ? 0.35f : 1;
        // One along the chunk's edge has a wall that's in the next chunk. RegionAnalyzer settles those.
        List<Dig> level = digs.stream().filter(d -> d.flat() && d.closed()).sorted(Comparator.comparingInt(d -> -d.length() * d.wide() * d.tall())).toList();
        if (!level.isEmpty()) {
            Dig best = level.getFirst();
            int n = level.size(), longest = level.stream().mapToInt(Dig::length).max().orElse(0);
            boolean drilled = best.type() == Dig.Type.DRILLED;
            String size = best.wide() == 1 && best.tall() == 2 ? "one block wide and two high" : best.wide() + " wide and " + best.tall() + " high";
            evidence.add(new Evidence(Kind.TUNNEL, n > 1 ? n + " straight tunnels" : drilled ? "Drilled tunnel" : "Straight tunnel",
                (n == 1 ? "A passage " : n + " passages, the largest ") + size + ", straight and level for up to " + longest + " blocks. Caves don't form like that.",
                n > 2 || drilled ? 0.8f : 0.65f, doubt * Math.min(0.95f, 0.5f + (longest - DigFinder.TUNNEL) * 0.05f + (n - 1) * 0.08f + (drilled ? 0.15f : 0)), best.box()));
        }
        single(Dig.Type.STAIRS, Kind.STAIRS, "Dug staircase", " staircases", 0.65f, doubt);
        single(Dig.Type.SHAFT, Kind.SHAFT, "Vertical shaft", " vertical shafts", 0.55f, doubt);
        List<Dig> rooms = digs.stream().filter(d -> d.type() == Dig.Type.ROOM).sorted(Comparator.comparingInt(d -> -d.volume())).toList();
        if (rooms.isEmpty() || structures.contains(Structures.DUNGEON) && rooms.size() == 1) return;
        int[] b = rooms.getFirst().box();
        evidence.add(new Evidence(Kind.ROOM, rooms.size() == 1 ? "Square-cut room" : rooms.size() + " square-cut rooms",
            "An underground space of " + (b[3] - b[0] + 1) + " x " + (b[4] - b[1] + 1) + " x " + (b[5] - b[2] + 1) + " with flat walls, floor and ceiling.",
            0.7f, structures.isEmpty() ? 0.8f : 0.4f, b));
    }

    /** Holes that somebody filled in again. What stands around one along the chunk's edge isn't known here. */
    private void filled(Collection<Structures> structures) {
        String[] palette = v.palette();
        FillFinder.Kind[] kinds = new FillFinder.Kind[palette.length];
        for (int i = 0; i < kinds.length; i++) kinds[i] = FillFinder.Kind.of(palette[i]);
        short[] cells = v.cells();
        int from = Math.max(masking.held, masking.summary.cover());
        FillFinder.Cells all = (x, y, z) -> x < 0 || x > 15 || z < 0 || z > 15 ? FillFinder.Kind.EDGE : y < from ? null : kinds[cells[y << 8 | z << 4 | x]];
        if (masking.faked()) all = FillFinder.without(all, FillFinder.strewn(all, v.minY, masking.summary.faked()));
        List<FillFinder.Fill> fills = FillFinder.find(all, v.minY, h).stream().map(f -> new FillFinder.Fill(cx * 16 + f.x0(), f.y0() + v.minY, cz * 16 + f.z0(), cx * 16 + f.x1(), f.y1() + v.minY, cz * 16 + f.z1(), f.block(), f.made(), f.edge()))
            // Pillars of a ruin that lies in the ground look the same.
            .filter(f -> !f.made() || f.depth() >= PILLAR || structures.stream().noneMatch(s -> s.explains(f.block())))
            .filter(f -> land == null || made(new int[] {f.x0(), f.y0(), f.z0(), f.x1(), f.y1(), f.z1()}) * 2 >= f.depth())
            .sorted(Comparator.comparingInt(f -> -f.depth())).toList();
        if (fills.isEmpty()) return;
        FillFinder.Fill best = fills.getFirst();
        float weight = (best.made() ? 0.5f : 0.27f) + (best.depth() - FillFinder.LEAST) * 0.03f + (fills.size() - 1) * 0.08f;
        evidence.add(new Evidence(Kind.FILLED, fills.size() == 1 ? "Filled-in hole" : fills.size() + " filled-in holes", capital(best.detail()) + ". Nature doesn't stack blocks like that, so somebody dug down here and closed it again.",
            Math.min(best.made() ? 0.85f : 0.65f, weight), best.edge() ? 0.75f : 0.92f, new int[] {best.x0(), best.y0(), best.z0(), best.x1(), best.y1(), best.z1()}));
    }

    /**
     * Deepslate only lies on its side where somebody placed it against a wall, or in an ancient city. Where a good part of
     * all of it does, that's the server turning its made-up blocks at random.
     */
    private void turned(int[] counts) {
        int[] all = v.turned();
        if (all.length == 0 || near.contains(Structures.ANCIENT_CITY)) return;
        int n = 0, rock = 0;
        int[] box = RegionAnalyzer.none();
        for (int i : all) {
            if (masking.swapped(i)) continue;
            n++;
            int x = cx * 16 + (i & 15), y = (i >> 8) + v.minY, z = cz * 16 + (i >> 4 & 15);
            RegionAnalyzer.grow(box, new int[] {x, y, z, x, y, z});
        }
        for (int p = 0; p < counts.length; p++) if (v.palette()[p].endsWith("deepslate")) rock += counts[p];
        if (n == 0 || n > TURNED && n * 10 > rock) return;
        evidence.add(new Evidence(Kind.TURNED, n + " deepslate on " + (n == 1 ? "its side" : "their sides"), "The ground is made of deepslate that stands upright, every block of it. " + (n == 1 ? "This one was" : "These were")
            + " placed against a wall by somebody.", (float) Math.min(0.9, 0.5 + 0.1 * Math.log(n) / Math.log(2)), 0.9f, box));
    }

    /** Dirt, stone and the like down where the ground has none of it. */
    private void foreign(Collection<Structures> structures) {
        ForeignRock.Found f = ForeignRock.find(v, masking);
        // Those have a few blocks of their own.
        if (f == null || !f.patches() && (structures.contains(Structures.ANCIENT_CITY) || structures.contains(Structures.TRIAL_CHAMBER)) && (f.rubble() > 0 || f.count() < 60)) return;
        String what = String.join(" and ", f.kinds().stream().limit(2).toList());
        int[] b = f.box();
        double much = Math.log(f.count()) / Math.log(2);
        evidence.add(new Evidence(Kind.FOREIGN, capital(what) + " deep in the deepslate", (f.patches() ? "The server hides this ground and fills it in with whatever rock is the most common in each patch of 4 blocks. " + f.count() + " of the patches are "
            : "There are " + f.count() + " blocks of ") + String.join(", ", f.kinds()) + (f.patches() ? "" : " here") + ". None of that forms so far down, so somebody brought it.",
            (float) Math.min(0.9, f.patches() ? 0.36 + 0.1 * much : 0.15 + 0.08 * much), 0.9f, new int[] {cx * 16 + b[0], b[1], cz * 16 + b[2], cx * 16 + b[3], b[4], cz * 16 + b[5]}));
    }

    /** One wall so large and flat that it says enough by itself. */
    private void walls(List<Wall> walls) {
        Wall w = walls.stream().filter(k -> k.known() && k.wide() >= WallFinder.LONG && k.area() >= WallFinder.LARGE).max(Comparator.comparingInt(Wall::area)).orElse(null);
        if (w == null) return;
        int[] box = w.alongX() ? new int[] {w.from(), w.low(), w.plane(), w.to(), w.high(), w.plane()} : new int[] {w.plane(), w.low(), w.from(), w.plane(), w.high(), w.to()};
        evidence.add(new Evidence(Kind.ROOM, "Large flat wall", "A wall " + w.wide() + " wide and " + w.tall() + " high without a bump in it. Caves bend.", 0.7f, 0.85f, box));
    }

    private void single(Dig.Type type, Kind kind, String one, String many, float weight, float doubt) {
        List<Dig> all = digs.stream().filter(d -> d.type() == type).sorted(Comparator.comparingInt(d -> -d.length())).toList();
        if (all.isEmpty()) return;
        Dig best = all.getFirst();
        String detail = type == Dig.Type.STAIRS ? "Steps one block wide lead " + best.length() + " blocks down in a dead straight line."
            : "A hole " + (best.wide() == 1 && best.tall() == 1 ? "one block wide" : best.wide() + " by " + best.tall() + " blocks wide") + " drops straight down for " + best.length() + " blocks.";
        evidence.add(new Evidence(kind, all.size() == 1 ? one : all.size() + many, detail, weight, doubt * Math.min(0.92f, 0.55f + (best.length() - 7) * 0.03f + (all.size() - 1) * 0.06f), best.box()));
    }

    /** Torches, lanterns and the like below the ground. In a cave they say that somebody was there. */
    private List<ChunkReport.Spot> lights(boolean[][] explained) {
        String[] palette = v.palette();
        boolean[] wanted = new boolean[palette.length];
        boolean any = false;
        for (int i = 0; i < palette.length; i++) {
            String name = palette[i].substring(palette[i].indexOf(':') + 1);
            wanted[i] = BlockTraits.lamp(name);
            any |= wanted[i];
        }
        if (!any) return List.of();
        List<ChunkReport.Spot> found = new ArrayList<>();
        short[] cells = v.cells();
        for (int i = 0; i < cells.length && found.size() < SPOTS; i++) {
            if (!wanted[cells[i]] || (i >> 8) >= ground[i & 255] || masking.swapped(i) || explained[cells[i]][zone(i)] || natural(i)) continue;
            String id = palette[cells[i]];
            found.add(new ChunkReport.Spot(cx * 16 + (i & 15), (i >> 8) + v.minY, cz * 16 + (i >> 4 & 15), id.substring(id.indexOf(':') + 1)));
        }
        return List.copyOf(found);
    }

    /** Where the blocks are that only players bring, for up to {@value #SPOTS} of them. */
    private void spots(boolean[][] explained) {
        String[] palette = v.palette();
        boolean[] wanted = new boolean[palette.length];
        boolean any = false;
        for (int i = 0; i < palette.length; i++) {
            String name = palette[i].substring(palette[i].indexOf(':') + 1);
            wanted[i] = palette[i].startsWith("minecraft:") && BlockTraits.base(name);
            any |= wanted[i];
        }
        if (!any) return;
        short[] cells = v.cells();
        for (int i = 0; i < cells.length && spots.size() < SPOTS; i++) {
            if (wanted[cells[i]] && !masking.swapped(i) && !explained[cells[i]][zone(i)] && !natural(i)) {
                ChunkReport.Spot s = new ChunkReport.Spot(cx * 16 + (i & 15), (i >> 8) + v.minY, cz * 16 + (i >> 4 & 15), palette[cells[i]].substring(10));
                if (!spots.contains(s)) spots.add(s);
            }
        }
    }

    // ------------------------------------------------------------ surface

    /** Whether the top of the rock is the bedrock roof of the Nether, about which nothing is worth saying. */
    private boolean roofed() {
        int n = 0;
        for (int c = 0; c < 256; c++) if (ground[c] >= 0 && ground[c] < h && v.palette()[v.cells()[ground[c] << 8 | c]].equals("minecraft:bedrock")) n++;
        return n > 200;
    }

    /** Whether the land floats in the void, as in the End. How much of it is hollow, or how far it drops at its edge, says nothing there. */
    private boolean islands() {
        return masking.summary.ground() == Masking.Ground.VOID || endStone();
    }

    /** Whether the ground is the End's. Where a server makes its land another way, it can reach all the way down. */
    private boolean endStone() {
        int n = 0;
        for (int c = 0; c < 256; c++) if (ground[c] >= 0 && ground[c] < h && v.palette()[v.cells()[ground[c] << 8 | c]].equals("minecraft:end_stone")) n++;
        return n > 64;
    }

    private void flattened(double roughness) {
        if (roofed()) return;
        // The largest single level, counting only columns whose rock is right at the surface.
        int[] levels = new int[h];
        for (int g : ground) levels[g]++;
        int best = 0;
        for (int y = 0; y < h; y++) if (levels[y] > levels[best]) best = y;
        if (levels[best] < 230 || islands() && best == 0 || space[BlockVolume.index(8, Math.min(h - 1, best + 1), 8)] == FLUID) return;
        boolean perfect = levels[best] == 256;
        // Plains are this flat now and then; it only adds to other evidence.
        evidence.add(new Evidence(Kind.FLATTENED, perfect ? "Completely level ground" : "Nearly level ground",
            levels[best] + " of 256 columns end at exactly Y " + (best + v.minY) + ". Plains and flat worlds do this as well.", perfect ? 0.22f : 0.12f, 0.4f, null));
    }

    /** Walls in the landscape: a step of five or more along a straight line across the whole chunk. */
    private void cuts() {
        for (boolean alongX : new boolean[] {true, false}) {
            for (int b = 0; b < 15; b++) {
                int sign = 0, least = Integer.MAX_VALUE;
                boolean straight = true;
                for (int a = 0; a < 16 && straight; a++) {
                    int here = alongX ? b << 4 | a : a << 4 | b, there = alongX ? b + 1 << 4 | a : a << 4 | b + 1;
                    int step = ground[there] - ground[here];
                    // Where one side is the void, it's the edge of an island.
                    if (Math.abs(step) < 5 || islands() && (ground[here] == 0 || ground[there] == 0) || sign != 0 && Integer.signum(step) != sign) straight = false;
                    sign = Integer.signum(step);
                    least = Math.min(least, Math.abs(step));
                }
                if (!straight) continue;
                evidence.add(new Evidence(Kind.SURFACE_CUT, "Straight wall in the terrain", "The ground steps by at least " + least + " blocks along a dead straight line across the chunk." + (islands() ? " Islands in the End have ledges like that as well." : ""),
                    islands() ? 0.1f : 0.45f, islands() ? 0.4f : 0.75f, null));
                return;
            }
        }
    }

    /** Placed blocks repeating at a fixed spacing along a line: rows of torches, pillars, farm lanes. */
    private void patterns(Traits[] traits, List<Structures> structures) {
        short[] cells = v.cells();
        String[] palette = v.palette();
        boolean[] built = new boolean[traits.length];
        for (int i = 0; i < built.length; i++) {
            String name = palette[i].replace("minecraft:", "");
            // The speckled floor of a monster room lines up by chance.
            built[i] = traits[i].placed() >= 0.3f && !name.equals("mossy_cobblestone") && structures.stream().noneMatch(s -> s.explains(name));
        }
        int bestHits = 0, bestPeriod = 0;
        int[] box = null;
        String what = null;
        for (int y = 0; y < h; y++) {
            for (int line = 0; line < 32; line++) {
                boolean alongX = line < 16;
                int fixed = line & 15;
                for (int period = 2; period <= 7; period++) {
                    for (int start = 0; start < period; start++) {
                        int id = -1, hits = 0, last = 0;
                        for (int a = start; a < 16; a += period) {
                            int at = y << 8 | (alongX ? fixed << 4 | a : a << 4 | fixed), cell = cells[at];
                            if (!built[cell] || masking.swapped(at) || id >= 0 && cell != id) break;
                            // In a solid row every spacing matches; there has to be something else in between.
                            int between = cells[y << 8 | (alongX ? fixed << 4 | Math.min(15, a + 1) : Math.min(15, a + 1) << 4 | fixed)];
                            if (between == cell && a < 15) break;
                            id = cell;
                            hits++;
                            last = a;
                        }
                        if (hits >= 3 && hits * period >= 9 && hits > bestHits) {
                            bestHits = hits;
                            bestPeriod = period;
                            what = palette[id].replace("minecraft:", "").replace('_', ' ');
                            box = alongX ? world(start, y, fixed, last, y, fixed) : world(fixed, y, start, fixed, y, last);
                        }
                    }
                }
            }
        }
        if (bestHits == 0) return;
        evidence.add(new Evidence(Kind.PATTERN, "Evenly spaced " + what, bestHits + " " + what + " exactly " + bestPeriod + " blocks apart in a line.",
            0.4f, Math.min(0.9f, 0.4f + bestHits * 0.1f), box));
    }

    private void terrain(ChunkReport.Surface surface, double caves) {
        if (caves > 0.33 && !roofed()) {
            evidence.add(new Evidence(Kind.TERRAIN, "Very open underground", String.format(java.util.Locale.ROOT, "%.0f%% of the ground here is hollow. Large caves and aquifers do this naturally.", caves * 100), 0.3f, 0.8f, null));
        }
        if (surface.max() - surface.min() > 70) {
            evidence.add(new Evidence(Kind.TERRAIN, "Extreme heights", "The ground varies by " + (surface.max() - surface.min()) + " blocks within this one chunk.", 0.25f, 0.9f, null));
        }
    }

    private int[] world(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new int[] {cx * 16 + x0, y0 + v.minY, cz * 16 + z0, cx * 16 + x1, y1 + v.minY, cz * 16 + z1};
    }

    private static String capital(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}

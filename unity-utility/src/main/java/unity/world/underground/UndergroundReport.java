package unity.world.underground;

import java.util.List;
import unity.world.analysis.Evidence;

/**
 * One chunk seen from the side: which sections arrived, what's in them, and what stands out. Immutable.
 *
 * @param surface    lowest ground height in the chunk
 * @param heights    whether the server sent a height map
 * @param mismatches columns whose height map points at a block that wasn't sent
 * @param floorHoles blocks missing from the bedrock floor, or -1 when there's no floor to check
 * @param evidence   what stands out in the terrain, with its place
 * @param clues      light and block data that don't fit the blocks
 * @param remembered made from a stored snapshot, which has no light or height data
 */
public record UndergroundReport(int x, int z, long time, int minY, int surface, List<Section> sections, boolean heights, int mismatches, int floorHoles,
                                List<Evidence> evidence, List<Clue> clues, boolean remembered) {
    public int maxY() {
        return minY + sections.size() * 16 - 1;
    }

    /** The section at a height, or null outside the world. */
    public Section at(int y) {
        int i = Math.floorDiv(y - minY, 16);
        return i < 0 || i >= sections.size() ? null : sections.get(i);
    }

    /**
     * This report, judging every light up to a height as an earlier one did if that knew it already. After any change
     * Minecraft works the light out again, right through ground it was never sent, and then lava can look like a
     * lantern. Lights that weren't there before are news from the server, such as a torch somebody just placed.
     *
     * @param relit sections whose light the server has sent anew, counted from the one below the world. What was
     *              read there before is out of date
     */
    UndergroundReport withLightOf(UndergroundReport first, int top, java.util.BitSet relit) {
        List<Clue> known = first.clues.stream().filter(c -> lit(c, top) && !relit.get((c.y() - minY >> 4) + 1)).toList(), all = new java.util.ArrayList<>(clues), lights = new java.util.ArrayList<>(known);
        all.removeIf(c -> lit(c, top));
        for (Clue c : clues) if (lit(c, top) && known.stream().noneMatch(k -> UndergroundAnalyzer.near(k.x(), k.y(), k.z(), c.x(), c.y(), c.z()))) lights.add(c);
        boolean fresh = lights.size() > known.size();
        // The most telling first, as ever: a torch mustn't be left out for all the lava that was there before it.
        lights.sort(java.util.Comparator.comparingDouble(c -> -c.confidence()));
        all.addAll(lights.subList(0, Math.min(lights.size(), UndergroundAnalyzer.MAX_LIGHTS)));
        List<Evidence> shapes = new java.util.ArrayList<>(evidence);
        List<Evidence> before = first.evidence.stream().filter(e -> lit(e, top) && !relit.get((e.box()[1] - minY >> 4) + 1)).toList();
        if (!fresh || !before.isEmpty()) shapes.removeIf(e -> lit(e, top));
        shapes.addAll(before);
        return new UndergroundReport(x, z, time, minY, surface, sections, heights, mismatches, floorHoles, List.copyOf(shapes), List.copyOf(all), remembered);
    }

    private static boolean lit(Clue c, int top) {
        return c.kind() == Clue.Kind.LIGHT && c.y() <= top;
    }

    private static boolean lit(Evidence e, int top) {
        return e.title().equals(UndergroundAnalyzer.LIT_ROOM) && e.box()[1] <= top;
    }
}

package unity.utils;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tells crowds from single ones: of many of a kind in one place only a few are kept. */
public final class Crowds {
    /** @param kind what counts as the same; @param near whether it's too close to leave out */
    public record One(int id, Object kind, double x, double y, double z, boolean near) {}

    private record Place(Object kind, int x, int y, int z) {}

    /** The edge of the cubes they're counted in, in blocks. */
    static final int SIZE = 8;

    private Crowds() {}

    /**
     * Always leaves the same ones out as long as nobody comes or goes, so that nothing flickers.
     *
     * @param most how many of a kind may be in a place
     * @return the ids of those that are too many
     */
    public static IntSet tooMany(Iterable<One> all, int most) {
        Map<Place, List<One>> places = new HashMap<>();
        for (One o : all) places.computeIfAbsent(new Place(o.kind, Math.floorDiv((int) Math.floor(o.x), SIZE), Math.floorDiv((int) Math.floor(o.y), SIZE), Math.floorDiv((int) Math.floor(o.z), SIZE)), k -> new ArrayList<>()).add(o);
        IntSet out = new IntOpenHashSet();
        for (List<One> here : places.values()) {
            if (here.size() <= most) continue;
            // Those near you are drawn anyway, and count.
            here.sort(Comparator.comparing((One o) -> !o.near).thenComparingInt(One::id));
            for (int i = most; i < here.size(); i++) if (!here.get(i).near) out.add(here.get(i).id);
        }
        return out;
    }
}

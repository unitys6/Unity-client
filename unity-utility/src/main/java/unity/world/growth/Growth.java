package unity.world.growth;

import java.util.List;

/**
 * Everything in one chunk that grows at a known pace, as it stood at one moment. Immutable.
 *
 * @param marks one per plant, or per open face of a budding amethyst block
 */
public record Growth(List<Mark> marks) {
    public static final Growth NONE = new Growth(List.of());

    /**
     * @param key      where it stands: the cell of its root, or of the budding block times 8 plus the side
     * @param stage    how far along it is, in {@link Plant}'s own stages; -1 when it's done and that can't be told
     * @param progress everything it has grown since it was rooted: what's compared between two visits
     * @param free     whether there's room for it to grow
     */
    public record Mark(Plant plant, int key, int stage, int progress, boolean free) {
        /** How fast its progress goes up per turn, 0 when it's done or has no room. */
        double pace() {
            if (!free) return 0;
            return switch (plant) {
                // A stalk three high stops; a cactus still counts up to its last stage.
                case CANE -> progress >= 32 ? 0 : 1;
                case CACTUS -> progress >= 47 ? 0 : 1;
                case BAMBOO -> progress >= 15 ? 0 : plant.chance;
                case DRIPSTONE -> progress >= 7 ? 0 : plant.chance;
                default -> stage >= plant.last ? 0 : plant.chance;
            };
        }
    }

    /** The middle of the budding amethyst, in blocks from the chunk's corner and the bottom of the world. Null without any. */
    public int[] geode() {
        long x = 0, y = 0, z = 0, n = 0;
        for (Mark m : marks) {
            if (m.plant != Plant.AMETHYST) continue;
            int cell = m.key >> 3;
            x += cell & 15;
            z += cell >> 4 & 15;
            y += cell >> 8;
            n++;
        }
        return n == 0 ? null : new int[] {(int) (x / n), (int) (y / n), (int) (z / n)};
    }

    /**
     * What somebody planted or cut, going by plants that generation only leaves finished.
     *
     * @param bamboo  stalks that still grow: planted or cut
     * @param planted berry bushes too young to have been picked
     * @param picked  berry bushes growing back; a fox can have done that too
     * @param cell    where one of them stands, or -1
     */
    public record Tended(int bamboo, int planted, int picked, int cell) {
        public static final Tended NONE = new Tended(0, 0, 0, -1);
    }

    public Tended tended() {
        int bamboo = 0, planted = 0, picked = 0, cell = -1;
        for (Mark m : marks) {
            if (m.plant == Plant.BAMBOO) bamboo++;
            else if (m.plant != Plant.BERRIES) continue;
            else if (m.stage == 0) planted++;
            else picked++;
            cell = m.key;
        }
        return cell < 0 ? Tended.NONE : new Tended(bamboo, planted, picked, cell);
    }

    /** Open sides of budding amethyst in the chunk. */
    public int faces() {
        return count(0);
    }

    /** How many of those carry a full-grown cluster. */
    public int clusters() {
        return count(Plant.AMETHYST.last);
    }

    private int count(int stage) {
        int n = 0;
        for (Mark m : marks) if (m.plant == Plant.AMETHYST && m.stage >= stage) n++;
        return n;
    }
}

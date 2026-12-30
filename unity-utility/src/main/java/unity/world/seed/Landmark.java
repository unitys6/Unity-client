package unity.world.seed;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Buildings Minecraft always sets into the corner of the chunk they start in, so a few of their blocks at the right
 * places tell that chunk for certain. All four are spread the same way over the world and differ in their salt only.
 */
public enum Landmark {
    DESERT_PYRAMID("Desert pyramid", 14357617) {
        @Override
        boolean at(Blocks b, int turn, Cell from) {
            if (!from.name.equals("blue_terracotta") || from.x != 10 || from.z != 10) return false;
            for (int[] p : ORANGE) if (!b.is(p[0], from.y, p[1], "orange_terracotta")) return false;
            return true;
        }
    },
    IGLOO("Igloo", 14357618) {
        @Override
        boolean at(Blocks b, int turn, Cell from) {
            int y = from.y;
            return from.name.equals("furnace") && from.at(turned(turn, 5, 7)) && b.is(turned(turn, 5, 5), y, "crafting_table") && b.is(turned(turn, 5, 6), y, "redstone_torch")
                && b.is(turned(turn, 1, 5), y, "red_bed") && b.is(turned(turn, 1, 6), y, "red_bed");
        }

        /** Turned around a point inside of it. */
        private static int[] turned(int turn, int x, int z) {
            return switch (turn) {
                case 0 -> new int[] {x, z};
                case 1 -> new int[] {8 - z, x + 2};
                case 2 -> new int[] {6 - x, 10 - z};
                default -> new int[] {z - 2, 8 - x};
            };
        }
    },
    JUNGLE_TEMPLE("Jungle temple", 14357619) {
        @Override
        boolean at(Blocks b, int turn, Cell from) {
            if (!from.name.equals("chiseled_stone_bricks") || !from.at(faced(turn, 8, 11, 14))) return false;
            for (int x = 8; x <= 10; x++) if (!b.is(faced(turn, x, 11, 14), from.y, "chiseled_stone_bricks") || !b.is(faced(turn, x, 12, 14), from.y, "lever")) return false;
            return true;
        }
    },
    SWAMP_HUT("Swamp hut", 14357620) {
        @Override
        boolean at(Blocks b, int turn, Cell from) {
            return from.name.equals("potted_red_mushroom") && from.at(faced(turn, 1, 5, 8)) && b.is(faced(turn, 3, 6, 8), from.y - 1, "crafting_table") && b.is(faced(turn, 4, 6, 8), from.y - 1, "cauldron");
        }
    };

    public static final int SPACING = 32, SPREAD = 24;
    /** The pattern in the middle of a desert pyramid's floor. */
    private static final int[][] ORANGE = {{10, 7}, {10, 8}, {9, 9}, {11, 9}, {7, 10}, {8, 10}, {12, 10}, {13, 10}, {9, 11}, {11, 11}, {10, 12}, {10, 13}};
    /** The blocks these are told by, without "minecraft:". */
    public static final Set<String> KEYS = Set.of("blue_terracotta", "orange_terracotta", "furnace", "crafting_table", "redstone_torch", "red_bed", "chiseled_stone_bricks", "lever", "potted_red_mushroom", "cauldron");
    /** Of those, one that each building has and little else does: without it there's no need to look further. */
    public static final Set<String> RARE = Set.of("blue_terracotta", "red_bed", "chiseled_stone_bricks", "potted_red_mushroom");

    public final String label;
    final int salt;

    Landmark(String label, int salt) {
        this.label = label;
        this.salt = salt;
    }

    /** A block of {@link #KEYS}: x and z within its chunk. */
    public record Cell(int x, int y, int z, String name) {
        boolean at(int[] p) {
            return x == p[0] && z == p[1];
        }
    }

    static final class Blocks {
        private final Map<Integer, String> all = new HashMap<>();

        boolean is(int x, int y, int z, String name) {
            return name.equals(all.get((y + 2048) << 8 | z << 4 | x));
        }

        boolean is(int[] p, int y, String name) {
            return is(p[0], y, p[1], name);
        }
    }

    abstract boolean at(Blocks b, int turn, Cell from);

    /** Where a point of the plan lands for each way a building can face. @param deep the last z of the plan */
    private static int[] faced(int turn, int x, int z, int deep) {
        return switch (turn) {
            case 0 -> new int[] {x, z};
            case 1 -> new int[] {x, deep - z};
            case 2 -> new int[] {deep - z, x};
            default -> new int[] {z, x};
        };
    }

    /** What starts in the chunk these blocks are from, or null. */
    public static Landmark of(List<Cell> cells) {
        Blocks b = new Blocks();
        for (Cell c : cells) b.all.put((c.y + 2048) << 8 | c.z << 4 | c.x, c.name);
        for (Landmark l : values()) for (Cell c : cells) for (int turn = 0; turn < 4; turn++) if (l.at(b, turn, c)) return l;
        return null;
    }
}

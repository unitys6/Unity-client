package unity.world.waypoints;

/** Nether portal arithmetic: one block in the Nether is eight in the Overworld, rounded down. */
public final class Portals {
    public static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";

    private Portals() {}

    public static int toNether(int overworld) {
        return Math.floorDiv(overworld, 8);
    }

    public static int toOverworld(int nether) {
        return nether * 8;
    }

    /** Whether positions in the two dimensions can be converted into each other. */
    public static boolean linked(String a, String b) {
        return a.equals(b) || a.equals(OVERWORLD) && b.equals(NETHER) || a.equals(NETHER) && b.equals(OVERWORLD);
    }

    /** A coordinate moved from one dimension to another; unchanged when they aren't linked. */
    public static int convert(int value, String from, String to) {
        if (from.equals(OVERWORLD) && to.equals(NETHER)) return toNether(value);
        if (from.equals(NETHER) && to.equals(OVERWORLD)) return toOverworld(value);
        return value;
    }
}

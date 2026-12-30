package unity.utils;

/** Compares pieces of armour that go in the same place. */
public final class ArmorWorth {
    /** Less than this isn't worth changing for. */
    public static final double MARGIN = 0.05;

    private ArmorWorth() {}

    /**
     * In armour points. A level of Protection takes off 4 % of what gets through the armour, where a point of armour takes
     * off 4 % of everything, so with the rest of a set on it's worth a bit under half a point.
     *
     * @param special levels of Fire, Blast and Projectile Protection, which only count against one thing
     * @param extras levels of everything else that's no curse
     */
    public static double of(double armor, double toughness, double steadiness, int protection, int special, int extras) {
        return armor + 0.3 * toughness + steadiness + 0.45 * protection + 0.2 * special + 0.06 * extras;
    }

    public static boolean better(double than, double worn) {
        return than > 0 && than > worn + MARGIN;
    }
}

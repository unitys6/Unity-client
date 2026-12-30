package unity.craft;

/**
 * What to do next to get enough rockets, going by what you carry.
 *
 * @param amount how many are still missing of what's to be fetched, or how often to craft
 */
public record RocketPlan(Step step, int amount) {
    public enum Step { ENOUGH, FETCH_POWDER, FETCH_CANE, MAKE_PAPER, MAKE_ROCKETS, NO_POWDER, NO_PAPER }

    /** One recipe makes three rockets, and three pieces of cane make three sheets. */
    private static final int EACH = 3;

    /**
     * Gunpowder comes first: without any, there's no point in cutting cane.
     *
     * @param power        gunpowder in one rocket, 1 to 3
     * @param powderAround whether there may be more of it somewhere near
     * @param caneAround   the same for sugar cane
     */
    public static RocketPlan next(int rockets, int want, int paper, int cane, int powder, int power, boolean powderAround, boolean caneAround) {
        int crafts = ceil(want - rockets, EACH);
        if (crafts <= 0) return new RocketPlan(Step.ENOUGH, 0);
        if (powder < crafts * power && powderAround) return new RocketPlan(Step.FETCH_POWDER, crafts * power - powder);
        int possible = Math.min(crafts, powder / power);
        if (possible == 0) return new RocketPlan(Step.NO_POWDER, crafts * power - powder);
        if (paper >= possible) return new RocketPlan(Step.MAKE_ROCKETS, possible);
        int batches = ceil(possible - paper, EACH);
        if (cane < batches * EACH && caneAround) return new RocketPlan(Step.FETCH_CANE, batches * EACH - cane);
        batches = Math.min(batches, cane / EACH);
        if (batches > 0) return new RocketPlan(Step.MAKE_PAPER, batches);
        return paper > 0 ? new RocketPlan(Step.MAKE_ROCKETS, paper) : new RocketPlan(Step.NO_PAPER, possible);
    }

    private static int ceil(int n, int by) {
        return Math.floorDiv(n + by - 1, by);
    }
}

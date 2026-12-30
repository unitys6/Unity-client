package unity.utils;

/** When a stack counts as running low. */
public final class LowStack {
    private LowStack() {}

    /** @param percent of a full stack. One item is always low, whatever the size of the stack. */
    public static boolean low(int count, int max, int percent) {
        return count > 0 && max > 1 && count < max && count <= Math.max(1, max * percent / 100);
    }
}

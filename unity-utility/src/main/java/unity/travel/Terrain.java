package unity.travel;

/** Blocks as the planner sees them. Something that wasn't received is {@link Cells#UNKNOWN}, never empty. */
interface Terrain {
    /** A code from {@link Cells}. */
    int cell(int x, int y, int z);
}

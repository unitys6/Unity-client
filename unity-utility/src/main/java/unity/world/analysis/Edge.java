package unity.world.analysis;

/**
 * Where a flat ceiling meets a straight wall, or the piece of that in one chunk. It's given by the open cells in the
 * corner, just below the ceiling and just before the wall.
 *
 * @param alongX whether it runs along x, so that all of it has the same z
 * @param side   on which side of the open space the wall is: 1 towards higher coordinates, -1 towards lower
 * @param plane  the z (or x) of the open cells
 * @param from   where it starts along its run, in world coordinates like everything here
 * @param to     where it ends, included
 */
public record Edge(boolean alongX, int side, int y, int plane, int from, int to) {
    public int length() {
        return to - from + 1;
    }

    public int[] box() {
        return alongX ? new int[] {from, y, plane, to, y, plane} : new int[] {plane, y, from, plane, y, to};
    }
}

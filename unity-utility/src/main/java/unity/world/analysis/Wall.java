package unity.world.analysis;

/**
 * A flat, filled piece of wall beside open space.
 *
 * @param alongX whether it runs along x, so that all of it has the same z
 * @param side   on which side of the open space the rock is: 1 towards higher coordinates, -1 towards lower
 * @param plane  the z (or x) of the last open cells before the rock
 * @param from   where it starts along its run, in world coordinates like everything here
 * @param to     where it ends, included
 * @param known  false when the rock itself is in the next chunk, so nobody has looked at it yet
 */
public record Wall(boolean alongX, int side, int plane, int from, int to, int low, int high, boolean known) {
    public int wide() {
        return to - from + 1;
    }

    public int tall() {
        return high - low + 1;
    }

    public int area() {
        return wide() * tall();
    }
}

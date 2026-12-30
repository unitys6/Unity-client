package unity.world.analysis;

/**
 * One shape somebody dug: where it is and how big.
 *
 * @param box    world bounds {x0, y0, z0, x1, y1, z1}, both ends included
 * @param length blocks along its run; for a room, its longer side
 * @param wide   width across the run
 * @param tall   height; for a shaft its other width
 * @param rise   for a staircase, whether it climbs (1) or drops (-1) along x or z
 * @param open   the side that touches the chunk's edge, where the wall isn't known: -1 low, 1 high, 0 neither
 * @param alongX whether it runs along x; means nothing for shafts and rooms
 */
public record Dig(Type type, int[] box, int length, int wide, int tall, int rise, int open, boolean alongX) {
    public enum Type {
        TUNNEL("Tunnel"), DRILLED("Drilled tunnel"), STAIRS("Staircase"), SHAFT("Shaft"), ROOM("Room"),
        /** A large space with flat walls around it, whatever stands inside. Known by its walls alone. */
        HALL("Hall"),
        /** A smaller one, known by its ceiling. Open when that alone isn't proof. */
        BUILT("Room");

        public final String label;

        Type(String label) {
            this.label = label;
        }
    }

    /** Whether every wall of it was seen, so it's certain what it is. */
    public boolean closed() {
        return open == 0;
    }

    public boolean flat() {
        return type == Type.TUNNEL || type == Type.DRILLED;
    }

    /** Whether it's something long and thin, not a space. */
    public boolean lined() {
        return type != Type.ROOM && type != Type.HALL && type != Type.BUILT;
    }

    public int volume() {
        return (box[3] - box[0] + 1) * (box[4] - box[1] + 1) * (box[5] - box[2] + 1);
    }

    /** "tunnel 12 m", "room 5 x 4 x 6", "hall 40 x 12 x 40". */
    public String words() {
        return !lined() ? type.label.toLowerCase(java.util.Locale.ROOT) + " " + (box[3] - box[0] + 1) + "\u00d7" + (box[4] - box[1] + 1) + "\u00d7" + (box[5] - box[2] + 1) : type.label.toLowerCase(java.util.Locale.ROOT) + " " + length + " m";
    }
}

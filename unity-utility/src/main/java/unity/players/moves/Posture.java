package unity.players.moves;

/**
 * How a player's figure stands: for each part its place in sixteenths of a block, as a difference to where it usually
 * is, and its three turns. Down is +y and ahead is -z, as in Minecraft's models.
 */
public final class Posture {
    public static final int ALL = 0, HEAD = 1, BODY = 2, RIGHT_ARM = 3, LEFT_ARM = 4, RIGHT_LEG = 5, LEFT_LEG = 6, PARTS = 7;
    /** Where the legs meet the body, below the neck. */
    private static final float HIPS = 12;

    /** x, y, z and the turns around them in radians. */
    public final float[][] part = new float[PARTS][6];
    /** Which parts are wanted another way than usual. */
    public final boolean[] set = new boolean[PARTS];

    public Posture clear() {
        for (int i = 0; i < PARTS; i++) {
            java.util.Arrays.fill(part[i], 0);
            set[i] = false;
        }
        return this;
    }

    public Posture turn(int which, float x, float y, float z) {
        set[which] = true;
        part[which][3] = x;
        part[which][4] = y;
        part[which][5] = z;
        return this;
    }

    public Posture move(int which, float x, float y, float z) {
        set[which] = true;
        part[which][0] += x;
        part[which][1] += y;
        part[which][2] += z;
        return this;
    }

    /** Both arms, or both legs, as mirror images of each other. */
    public Posture both(int right, float x, float y, float z) {
        turn(right, x, y, z);
        return turn(right + 1, x, -y, -z);
    }

    /** Leans the body forward from the hips, with the head and the arms going along. */
    public Posture lean(float angle) {
        float s = (float) Math.sin(angle), c = (float) Math.cos(angle);
        move(BODY, 0, HIPS - HIPS * c, -HIPS * s);
        part[BODY][3] += angle;
        move(HEAD, 0, HIPS - HIPS * c, -HIPS * s);
        for (int arm = RIGHT_ARM; arm <= LEFT_ARM; arm++) move(arm, 0, (HIPS - 2) * (1 - c), -(HIPS - 2) * s);
        return this;
    }

    /** Between how it stands now and another way, of which only the parts that are set count. */
    public Posture towards(Posture to, float share) {
        for (int i = 0; i < PARTS; i++) {
            if (!to.set[i]) continue;
            set[i] = true;
            for (int k = 0; k < 6; k++) part[i][k] += (to.part[i][k] - part[i][k]) * share;
        }
        return this;
    }
}

package unity.rendering.wear;

/**
 * A cape as a strip of cloth that hangs from the shoulders: gravity pulls it down, the air it's moved through carries it
 * along. In sixteenths of a block in the back's own directions: x to the left, y down, z backwards.
 */
public final class Cloth {
    public static final int ROWS = 14;
    private static final float STEP = 1 / 120f, GRAVITY = 150, AIR = 1.05f, SLOWING = 1.6f;

    private final float[] x = new float[ROWS + 1], y = new float[ROWS + 1], z = new float[ROWS + 1];
    private final float[] oldX = new float[ROWS + 1], oldY = new float[ROWS + 1], oldZ = new float[ROWS + 1];
    private float left, time, length = 16, kick;

    public Cloth() {
        rest(16);
    }

    /** Hangs straight down. */
    public void rest(float length) {
        this.length = length;
        for (int i = 0; i <= ROWS; i++) {
            x[i] = oldX[i] = 0;
            y[i] = oldY[i] = length * i / ROWS;
            z[i] = oldZ[i] = 0.2f + 0.10f * y[i];
        }
        left = 0;
    }

    /**
     * Goes on by some time.
     *
     * @param vx, vy, vz how fast the back moves, in its own directions, in blocks a second
     * @param turning how fast it turns, in radians a second
     * @param lean how far it's bent forward, in radians
     * @param leg how far back a leg is swung, in radians: it pushes the cloth away */
    public void move(float dt, float vx, float vy, float vz, float turning, float lean, float leg, float length, float wind) {
        this.length = length;
        kick = (float) Math.tan(Math.clamp(leg - lean, 0, 0.8f));
        left = Math.min(left + dt, 0.1f);
        float downY = (float) Math.cos(lean) * GRAVITY, downZ = -(float) Math.sin(lean) * GRAVITY;
        // Faster than this, a cape doesn't fly any higher.
        float speed = (float) Math.sqrt(vx * vx + vy * vy + vz * vz), most = speed > 14 ? 14 / speed : 1;
        float airX = -vx * 16 * most, airY = -vy * 16 * most, airZ = -vz * 16 * most, up = Math.max(0, -airY), gusts = wind * 16 + Math.min(speed, 14) * 9;
        while (left >= STEP) {
            left -= STEP;
            time += STEP;
            for (int i = 1; i <= ROWS; i++) {
                float down = i / (float) ROWS, wave = time * (3.2f + Math.min(speed, 14) * 0.95f) - down * 5.2f;
                float gust = gusts * down * ((float) Math.sin(wave) + 0.5f * (float) Math.sin(wave * 1.7f + 1.3f)), side = gusts * 0.35f * down * (float) Math.sin(wave * 0.63f + 0.7f);
                float wx = (x[i] - oldX[i]) / STEP, wy = (y[i] - oldY[i]) / STEP, wz = (z[i] - oldZ[i]) / STEP;
                // Turning swings what's behind the back sideways.
                float ax = (airX + side - turning * (z[i] + 2) * 3 - wx) * AIR - wx * SLOWING, ay = (airY - wy) * AIR - wy * SLOWING + downY, az = (airZ + gust - wz) * AIR - wz * SLOWING + downZ;
                // Air from below gets under it and spreads it out.
                if (y[i] > 0) az += up * AIR * 0.75f * y[i] / length;
                float nx = x[i] + wx * STEP + ax * STEP * STEP, ny = y[i] + wy * STEP + ay * STEP * STEP, nz = z[i] + wz * STEP + az * STEP * STEP;
                oldX[i] = x[i];
                oldY[i] = y[i];
                oldZ[i] = z[i];
                x[i] = nx;
                y[i] = ny;
                z[i] = nz;
            }
            for (int round = 0; round < 6; round++) hold();
        }
    }

    /** Keeps the rows as far apart as they are, the top on the shoulders and all of it out of the back and the legs. */
    private void hold() {
        float part = length / ROWS;
        for (int i = 1; i <= ROWS; i++) {
            float dx = x[i] - x[i - 1], dy = y[i] - y[i - 1], dz = z[i] - z[i - 1], d = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz)), off = (d - part) / d;
            // The first hangs on something that doesn't give way.
            float up = i == 1 ? 0 : 0.5f, down = 1 - up;
            x[i - 1] += dx * off * up;
            y[i - 1] += dy * off * up;
            z[i - 1] += dz * off * up;
            x[i] -= dx * off * down;
            y[i] -= dy * off * down;
            z[i] -= dz * off * down;
        }
        // Cloth bends, but doesn't fold up on itself.
        for (int i = 2; i <= ROWS; i++) {
            float dx = x[i] - x[i - 2], dy = y[i] - y[i - 2], dz = z[i] - z[i - 2], d = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz)), least = part * 1.93f;
            if (d >= least) continue;
            float off = (d - least) / d * 0.5f;
            x[i] -= dx * off;
            y[i] -= dy * off;
            z[i] -= dz * off;
            if (i == 2) continue;
            x[i - 2] += dx * off;
            y[i - 2] += dy * off;
            z[i - 2] += dz * off;
        }
        x[0] = y[0] = 0;
        z[0] = 0.2f;
        for (int i = 1; i <= ROWS; i++) {
            float row = part * i;
            z[i] = Math.max(z[i], 0.25f + 0.055f * row);
            // Blown up it stands off, rather than folding back over the head.
            if (y[i] < y[i - 1]) z[i] = Math.max(z[i], z[i - 1] + 0.55f * part);
            // The legs begin at twelve. One that swings back lifts the cloth, but doesn't throw it.
            float leg = 0.3f + (y[i] - 11) * kick;
            if (y[i] > 11 && z[i] < leg) {
                oldZ[i] += leg - z[i];
                z[i] = leg;
            }
            // Neither over the head nor far to the side.
            y[i] = Math.max(y[i], -0.42f * row);
            x[i] = Math.clamp(x[i], -0.35f * row, 0.35f * row);
        }
    }

    public float x(int row) {
        return x[row];
    }

    public float y(int row) {
        return y[row];
    }

    public float z(int row) {
        return z[row];
    }

    /** The time that the small waves across the cloth go by. */
    public float time() {
        return time;
    }
}

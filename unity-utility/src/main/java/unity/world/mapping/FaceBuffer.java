package unity.world.mapping;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Faces for the graphics card, written one after the other into memory that grows with them. */
final class FaceBuffer {
    /** Bytes per corner: three floats and a colour. */
    static final int STRIDE = 16;
    /** Enough for any landscape; a limit in case a server sends something odd. */
    static final int MOST = 260_000;
    private ByteBuffer data = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());
    private int faces;

    /** Call before the four corners of a face. Whether there's still room for one. */
    boolean face() {
        if (faces >= MOST) return false;
        if (data.remaining() < STRIDE * 4) {
            ByteBuffer larger = ByteBuffer.allocateDirect(data.capacity() * 2).order(ByteOrder.nativeOrder());
            data.flip();
            data = larger.put(data);
        }
        faces++;
        return true;
    }

    /** @param color red, green and blue; {@code alpha} 0 to 1 */
    void corner(float x, float y, float z, int color, float alpha) {
        data.putFloat(x).putFloat(y).putFloat(z);
        data.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) Math.round(Math.max(0, Math.min(1, alpha)) * 255));
    }

    boolean full() {
        return faces >= MOST;
    }

    int faces() {
        return faces;
    }

    /** Done writing: ready to be read from the start. */
    ByteBuffer finish() {
        return data.flip();
    }

    static int mix(int a, int b, float t) {
        int out = 0xFF000000;
        for (int s = 0; s < 24; s += 8) out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
        return out;
    }
}

package unity.rendering;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import unity.UnityClient;

/** Where world positions land on screen, using the exact matrices the last frame was drawn with. */
public final class Projector {
    private static final Matrix4f MATRIX = new Matrix4f();
    private static final Vector4f POINT = new Vector4f();
    private static final Vector4f HAZE = new Vector4f();
    private static Vec3 camera = Vec3.ZERO;
    private static float tanHalfFov = 0.7f;

    private Projector() {}

    public static void capture(Matrix4fc view, Matrix4fc projection, Vec3 position, Vector4f haze) {
        HAZE.set(haze);
        projection.mul(view, MATRIX);
        tanHalfFov = 1 / Math.max(0.01f, projection.m11());
        camera = position;
    }

    /** From the world around the camera to a place on the screen, -1 to 1 each way. */
    public static Matrix4f matrix() {
        return new Matrix4f(MATRIX);
    }

    /** The colour the world ends in. */
    public static Vector4f haze() {
        return HAZE;
    }

    /** From a place on the screen (-1 to 1 each way) back into the world around the camera. */
    public static Matrix4f back() {
        return MATRIX.invert(new Matrix4f());
    }

    /** Half the height of the view at a distance of one block. */
    public static float tanHalfFov() {
        return tanHalfFov;
    }

    public static Vec3 camera() {
        return camera;
    }

    /** Which way on the screen a point lies from its middle, also behind you: x to the right and y down, of length one. */
    public static void toward(double x, double y, double z, float[] out) {
        POINT.set((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z), 1);
        MATRIX.transform(POINT);
        float dx = POINT.x * UnityClient.mc().getWindow().getWidth(), dy = -POINT.y * UnityClient.mc().getWindow().getHeight(), l = (float) Math.sqrt(dx * dx + dy * dy);
        out[0] = l < 1e-3f ? 0 : dx / l;
        out[1] = l < 1e-3f ? 1 : dy / l;
    }

    /**
     * Projects to units of {@code unit} physical pixels. Fills {@code out} with x, y and the distance in
     * front of the camera; false when the point is behind it.
     */
    public static boolean project(double x, double y, double z, float unit, float[] out) {
        POINT.set((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z), 1);
        MATRIX.transform(POINT);
        if (POINT.w <= 0.05f) return false;
        out[0] = (POINT.x / POINT.w * 0.5f + 0.5f) * UnityClient.mc().getWindow().getWidth() / unit;
        out[1] = (0.5f - POINT.y / POINT.w * 0.5f) * UnityClient.mc().getWindow().getHeight() / unit;
        out[2] = POINT.w;
        return true;
    }
}

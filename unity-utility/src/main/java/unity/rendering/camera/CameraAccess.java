package unity.rendering.camera;

/** What {@link net.minecraft.client.Camera} lets Unity do; implemented by its mixin. */
public interface CameraAccess {
    /** {@code detached}: the camera isn't in the player's head, so their body is drawn. */
    void unity$place(double x, double y, double z, float yaw, float pitch, boolean detached);

    /** How far the camera can go back from where it is, up to {@code distance}, without entering a block. */
    float unity$room(float distance);

    /** Moves back along the line of sight. */
    void unity$back(float distance);
}

package unity.rendering.camera;

import net.minecraft.client.Camera;

/** A module that changes what the game looks from or how close it looks. Asked by {@link CameraRig} while it's active. */
public interface View {
    /** What the view-status pill says about it. {@code level}: where the value lies between its limits, 0 to 1. */
    record Status(String icon, String name, String value, float level, long changed) {}

    boolean viewing();

    /** The mouse turned by this much, in Minecraft's units (0.15 degrees). True keeps it from the player. */
    default boolean turn(double x, double y) {
        return false;
    }

    /** The wheel turned. True keeps it from the hotbar. */
    default boolean scroll(double by) {
        return false;
    }

    /** Whether it decides where the camera is; the first view that does gets it. */
    default boolean moves() {
        return false;
    }

    /** Places the camera, right after Minecraft did. {@code dt}: seconds since the last frame. */
    default void place(Camera camera, CameraAccess to, float partial, float dt) {}

    Status viewStatus();
}

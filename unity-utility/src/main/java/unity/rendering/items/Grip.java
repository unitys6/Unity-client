package unity.rendering.items;

import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Where an arm is when it holds something. Every item says how it lies in a hand that others see, and how it stands in
 * your own view. The one undone and the other done puts the hand around it here just as it is there.
 *
 * <p>All matrices lead from the arm's own space, in blocks: the shoulder at 0, the arm along y to the fist.
 */
public final class Grip {
    /** As thick as the arm looks beside most tools. */
    public static final float SIZE = 0.8f;
    /** How far below the middle of the view a fist may be, for each block it's away: a little above the edge of the screen. */
    private static final float LOWEST = 0.55f;
    /** The same to the side: well inside of a narrow window, too. */
    private static final float OUTERMOST = 0.95f;
    /** Thicker than this, an item is held by its side. Longer than that, it's a pole. A picture counts as a whole square, 0.91 high as it's tilted. */
    private static final double THICK = 0.25, LONG = 1.2;
    /** Further than this from its usual direction an arm looks broken. */
    private static final double BENT = Math.cos(Math.toRadians(70));
    private static final ItemTransform TOOL_FIRST = ItemLooks.at(0, -90, 25, 1.13f, 3.2f, 1.13f, 0.68f), TOOL_THIRD = ItemLooks.at(0, -90, 55, 0, 4, 0.5f, 0.85f);

    private Grip() {}

    /** From an item's cube, with its middle at 0, to where it's drawn. */
    static Matrix4f placed(ItemTransform t, boolean left) {
        float k = (float) (Math.PI / 180), s = left ? -1 : 1;
        return new Matrix4f().translate(s * t.translation().x(), t.translation().y(), t.translation().z())
            .rotate(new Quaternionf().rotationXYZ(t.rotation().x() * k, s * t.rotation().y() * k, s * t.rotation().z() * k)).scale(t.scale().x(), t.scale().y(), t.scale().z());
    }

    /** From an item's cube, from 0 to 1, to where it's drawn. */
    public static Matrix4f item(ItemTransform t, boolean left) {
        return placed(t, left).translate(-0.5f, -0.5f, -0.5f);
    }

    /** From where an item is drawn to the arm holding it, as Minecraft does it for the players you see. */
    static Matrix4f inHand(boolean left, boolean slim) {
        float side = left ? -1 : 1;
        return new Matrix4f().translate(slim ? side * 0.5f / 16 : 0, 0, 0).rotateX((float) (-Math.PI / 2)).rotateY((float) Math.PI).translate(side / 16f, 0.125f, -0.625f);
    }

    /** The middle of the fist. */
    static Vector3f fist(boolean left, boolean slim) {
        return new Vector3f((left ? 1 : -1) * (slim ? 0.5f : 1) / 16, 9 / 16f, 0);
    }

    private static Matrix4f around(ItemTransform first, ItemTransform third, boolean left, boolean slim) {
        return placed(first, left).mul(placed(third, left).invert()).mul(inHand(left, slim).invert());
    }

    /** Which way it leads from the shoulder. */
    static Vector3f direction(Matrix4fc arm) {
        return arm.transformDirection(new Vector3f(0, 1, 0)).normalize();
    }

    /** The same arm in another size, with the fist where it is. */
    private static Matrix4f sized(Matrix4f arm, Vector3f fist, float size) {
        float now = arm.getScale(new Vector3f()).y;
        return arm.translate(fist).scale(size / now).translate(-fist.x, -fist.y, -fist.z);
    }

    /**
     * @param handle where to take what has no handle of its own, see {@link #handle}
     * @param size   of the arm, 1 for the usual
     */
    public static Matrix4f hold(ItemTransform first, ItemTransform third, Vector3fc handle, boolean left, boolean slim, float size) {
        Vector3f fist = fist(left, slim);
        Matrix4f usual = around(TOOL_FIRST, TOOL_THIRD, left, slim);
        if (first != ItemTransform.NO_TRANSFORM && third != ItemTransform.NO_TRANSFORM) {
            Matrix4f own = around(first, third, left, slim);
            if (direction(own).dot(direction(usual)) > BENT) return sized(own, fist, SIZE * size);
        }
        return reach(usual.getUnnormalizedRotation(new Quaternionf()), handle, fist, size);
    }

    /** Where to take something that has no handle, going by the box around it as it's drawn. */
    public static Vector3f handle(AABB box, boolean left) {
        Vector3f at = new Vector3f((float) box.getCenter().x, (float) box.minY, (float) box.getCenter().z);
        // A pole leans away from you, so further up is further off.
        if (box.getYsize() > LONG) return at.add(0, (float) box.getYsize() * 0.7f, (float) box.getZsize() * -0.2f);
        if (box.getXsize() > THICK) return at.add((left ? -1 : 1) * ((float) box.getXsize() / 2 - 0.05f), (float) box.getYsize() * 0.4f, 0);
        return at.add(0, (float) box.getYsize() * 0.2f, 0);
    }

    /** An arm turned a certain way, with its fist at a point. */
    static Matrix4f reach(Quaternionf turned, Vector3fc at, Vector3f fist, float size) {
        return new Matrix4f().translate(at).rotate(turned).scale(SIZE * size).translate(-fist.x, -fist.y, -fist.z);
    }

    /** How far an item has to move in your view for the fist around it to show, when the hand is at rest. */
    public static Vector3f show(Matrix4fc arm, boolean left, boolean slim) {
        float side = left ? -1 : 1;
        Vector3f fist = arm.transformPosition(fist(left, slim)).add(side * 0.56f, -0.52f, -0.72f);
        return new Vector3f(side * Math.clamp(OUTERMOST * -fist.z - side * fist.x, -0.3f, 0), Math.clamp(LOWEST * fist.z - fist.y, 0, 0.45f), 0);
    }

    /** The other arm, coming from below its shoulder to a point in the view. */
    public static Matrix4f pull(Vector3fc at, boolean left, boolean slim, float size) {
        // It leads up, forwards and towards the middle. Smaller, as a string is much closer to the eye than a handle.
        Quaternionf turned = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f(left ? 0.30f : -0.30f, 0.80f, -0.52f).normalize()).rotateY((float) Math.PI);
        return reach(turned, at, fist(left, slim), size * 0.6f);
    }
}

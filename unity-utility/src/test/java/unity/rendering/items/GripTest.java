package unity.rendering.items;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class GripTest {
    private static final ItemTransform FIRST = ItemLooks.at(0, -90, 25, 1.13f, 3.2f, 1.13f, 0.68f), THIRD = ItemLooks.at(0, -90, 55, 0, 4, 0.5f, 0.85f);
    private static final ItemTransform FLAT = ItemLooks.at(0, 0, 0, 0, 3, 1, 0.55f), BOW = ItemLooks.at(-80, 260, -40, -1, -2, 2.5f, 0.9f);

    /** Where the fist ends up for an item. */
    private static Vector3f fist(ItemTransform first, ItemTransform third, Vector3f low, boolean left) {
        return Grip.hold(first, third, low, left, false, 1).transformPosition(Grip.fist(left, false));
    }

    @Test
    void theFistIsAtTheHandleOfATool() {
        // The lower end of a sword's picture is its handle, at the lower left.
        Vector3f handle = Grip.item(FIRST, false).transformPosition(new Vector3f(3 / 16f, 3 / 16f, 0.5f)), fist = fist(FIRST, THIRD, new Vector3f(), false);
        assertTrue(handle.distance(fist) < 0.2f, "the fist is " + handle.distance(fist) + " from the handle: " + fist + ", " + handle);
    }

    @Test
    void theArmComesFromBehindAndBelow() {
        for (ItemTransform third : new ItemTransform[] {THIRD, FLAT, BOW}) {
            Vector3f way = Grip.direction(Grip.hold(FIRST, third, new Vector3f(0, -0.1f, 0), false, false, 1));
            assertTrue(way.z < -0.3f && way.y > -0.2f, "it leads " + way);
        }
    }

    @Test
    void whatHasNoHandleIsHeldWhereItsTaken() {
        Vector3f low = new Vector3f(0.1f, -0.15f, 0);
        assertTrue(fist(FIRST, FLAT, low, false).distance(low) < 0.05f);
    }

    @Test
    void theLeftHandMirrorsTheRight() {
        Vector3f right = fist(FIRST, THIRD, new Vector3f(), false), left = fist(FIRST, THIRD, new Vector3f(), true);
        assertEquals(right.x, -left.x, 1e-4);
        assertEquals(right.y, left.y, 1e-4);
        assertEquals(right.z, left.z, 1e-4);
    }

    @Test
    void theArmKeepsItsSize() {
        Matrix4f arm = Grip.hold(FIRST, BOW, new Vector3f(), false, true, 1);
        assertEquals(Grip.SIZE, arm.getScale(new Vector3f()).y, 1e-3);
    }

    @Test
    void toolsComeUpUntilTheFistShows() {
        Matrix4f tool = Grip.hold(FIRST, THIRD, new Vector3f(), false, false, 1);
        Vector3f way = Grip.show(tool, false, false);
        assertTrue(way.y > 0.02f && way.y < 0.3f, "it comes up by " + way.y);
        assertEquals(0, way.x, 1e-6);
        Matrix4f high = Grip.hold(FIRST, FLAT, new Vector3f(0, 0.4f, 0), false, false, 1);
        assertEquals(0, Grip.show(high, false, false).y, 1e-6);
    }

    @Test
    void blocksAreHeldByTheirSideAndNothingJumpsUp() {
        AABB block = new AABB(-0.283, -0.2, -0.283, 0.283, 0.2, 0.283), picture = new AABB(0.05, -0.252, -0.381, 0.092, 0.652, 0.522), trident = new AABB(0.2, -1.134, -0.28, 0.42, 0.65, 0.535);
        for (AABB box : new AABB[] {block, picture, trident}) for (boolean left : new boolean[] {false, true}) {
            Vector3f at = Grip.handle(box, left), way = Grip.show(Grip.hold(FIRST, FLAT, at, left, false, 1), left, false);
            assertTrue(way.y >= 0 && way.y < 0.3f && Math.abs(way.x) < 0.2f, box + " moves by " + way);
            // Whatever it is, the fist ends up inside the view.
            Vector3f fist = new Vector3f(at).add(way).add(left ? -0.56f : 0.56f, -0.52f, -0.72f);
            assertTrue(-fist.y / -fist.z < 0.56f && Math.abs(fist.x) / -fist.z < 0.96f, box + " is held at " + fist);
        }
        // Low enough that what's on a picture shows above the hand.
        assertTrue(Grip.handle(picture, false).y < -0.05f);
        assertTrue(Grip.handle(block, false).x > 0.2f && Grip.handle(block, true).x < -0.2f);
    }
}

package unity.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class PetBodyTest {
    /** A floor at 0 and some boxes on it. */
    private static PetBody.Surroundings world(AABB... boxes) {
        List<AABB> all = new java.util.ArrayList<>(List.of(boxes));
        all.add(new AABB(-500, -5, -500, 500, 0, 500));
        return new PetBody.Surroundings() {
            @Override
            public Vec3 collide(AABB box, Vec3 move) {
                double y = move.y;
                for (AABB b : all) if (box.maxX > b.minX + 1e-7 && box.minX < b.maxX - 1e-7 && box.maxZ > b.minZ + 1e-7 && box.minZ < b.maxZ - 1e-7) {
                    if (y < 0 && box.minY >= b.maxY - 1e-7) y = Math.max(y, b.maxY - box.minY);
                    if (y > 0 && box.maxY <= b.minY + 1e-7) y = Math.min(y, b.minY - box.maxY);
                }
                box = box.move(0, y, 0);
                double x = move.x;
                for (AABB b : all) if (box.maxY > b.minY + 1e-7 && box.minY < b.maxY - 1e-7 && box.maxZ > b.minZ + 1e-7 && box.minZ < b.maxZ - 1e-7) {
                    if (x > 0 && box.maxX <= b.minX + 1e-7) x = Math.min(x, b.minX - box.maxX);
                    if (x < 0 && box.minX >= b.maxX - 1e-7) x = Math.max(x, b.maxX - box.minX);
                }
                box = box.move(x, 0, 0);
                double z = move.z;
                for (AABB b : all) if (box.maxY > b.minY + 1e-7 && box.minY < b.maxY - 1e-7 && box.maxX > b.minX + 1e-7 && box.minX < b.maxX - 1e-7) {
                    if (z > 0 && box.maxZ <= b.minZ + 1e-7) z = Math.min(z, b.minZ - box.maxZ);
                    if (z < 0 && box.minZ >= b.maxZ - 1e-7) z = Math.max(z, b.maxZ - box.minZ);
                }
                return new Vec3(x, y, z);
            }

            @Override
            public boolean free(AABB box) {
                return all.stream().noneMatch(box::intersects);
            }

            @Override
            public boolean known(Vec3 at) {
                return true;
            }

            @Override
            public boolean water(Vec3 at) {
                return false;
            }
        };
    }

    private static PetBody.Owner owner(double x, double y, double z, double pace) {
        return new PetBody.Owner(new Vec3(x, y, z), 0, pace, true);
    }

    private static double away(PetBody pet, double x, double z) {
        return Math.hypot(pet.at().x - x, pet.at().z - z);
    }

    @Test
    void staysNearSomebodyWhoWalksAndSprints() {
        for (boolean flies : new boolean[] {false, true}) for (double pace : new double[] {0.216, 0.28, 0.36}) {
            PetBody pet = new PetBody(flies, 0.6, 0.7, new Random(3));
            pet.tick(owner(0, 0, 0, 0), world());
            double farthest = 0;
            int came = 0;
            for (int i = 0; i < 1200; i++) {
                pet.tick(owner(0, 0, i * pace, pace), world());
                farthest = Math.max(farthest, away(pet, 0, i * pace));
                if (pet.came()) came++;
            }
            assertEquals(0, came, "it had to be put back while its owner went " + pace);
            assertTrue(farthest < 9, "it falls back to " + farthest + " at " + pace);
        }
    }

    @Test
    void sitsDownBesideSomebodyWhoStands() {
        PetBody pet = new PetBody(false, 0.6, 0.7, new Random(5));
        int sat = 0;
        for (int i = 0; i < 2400; i++) {
            pet.tick(owner(0, 0, 0, 0), world());
            if (pet.sits()) sat++;
            assertTrue(away(pet, 0, 0) < 6.5, "it strolls off to " + pet.at());
            assertEquals(0, pet.at().y, 0.6);
        }
        assertTrue(sat > 1200 && sat < 2390, "it sat for " + sat + " of 2400 ticks");
    }

    @Test
    void jumpsUpStepsAndIsPutBackWhenAWallIsInTheWay() {
        PetBody pet = new PetBody(false, 0.6, 0.7, new Random(7));
        PetBody.Surroundings stairs = world(new AABB(-20, 0, 5, 20, 1, 50), new AABB(-20, 0, 8, 20, 2, 50), new AABB(-20, 0, 11, 20, 3, 50));
        pet.tick(owner(0, 0, 0, 0), stairs);
        for (int i = 0; i < 100; i++) {
            double z = i * 0.2, y = z >= 11 ? 3 : z >= 8 ? 2 : z >= 5 ? 1 : 0;
            pet.tick(owner(0, y, z, 0.2), stairs);
            assertFalse(pet.came(), "it couldn't get up the stairs, at " + z);
        }
        for (int i = 0; i < 80; i++) pet.tick(owner(0, 3, 20, 0), stairs);
        assertEquals(3, pet.at().y, 0.01);
        assertTrue(away(pet, 0, 20) < 4);
        // Shut in behind a wall that's too high.
        PetBody.Surroundings wall = world(new AABB(-40, 0, 5, 40, 4, 6));
        PetBody other = new PetBody(false, 0.6, 0.7, new Random(7));
        other.tick(owner(0, 0, 0, 0), wall);
        for (int i = 0; i < 200; i++) other.tick(owner(0, 0, 10, 0), wall);
        assertTrue(away(other, 0, 10) < 6.5 && other.at().z > 6, "still behind the wall at " + other.at());
    }

    @Test
    void comesAlongWhenItsOwnerIsSuddenlyElsewhere() {
        for (boolean flies : new boolean[] {false, true}) {
            PetBody pet = new PetBody(flies, 0.6, 0.7, new Random(9));
            pet.tick(owner(0, 0, 0, 0), world());
            pet.tick(owner(200, 0, 100, 0), world());
            assertTrue(pet.came());
            assertTrue(away(pet, 200, 100) < 3);
            assertEquals(pet.at(), pet.before(), "it would be drawn on its way there");
        }
    }

    @Test
    void whatWalksWaitsUntilItsOwnerHasLanded() {
        PetBody pet = new PetBody(false, 0.6, 0.7, new Random(13));
        pet.tick(owner(0, 0, 0, 0), world());
        for (int i = 0; i < 100; i++) pet.tick(new PetBody.Owner(new Vec3(0, 60, i * 1.5), 0, 1.5, false), world());
        assertTrue(pet.gone(), "it's still there");
        pet.tick(owner(0, 0, 200, 0), world());
        assertTrue(!pet.gone() && pet.came() && away(pet, 0, 200) < 3);
        // Switched on in the air: it's on the ground below, to begin with.
        PetBody other = new PetBody(false, 0.6, 0.7, new Random(13));
        other.tick(new PetBody.Owner(new Vec3(0.5, 6, 0.5), 0, 0, false), world());
        assertTrue(!other.gone() && other.at().y < 0.1, "it's at " + other.at());
    }

    @Test
    void neverAppearsInsideOfAWall() {
        // A corridor one block wide.
        PetBody.Surroundings tunnel = world(new AABB(-30, 0, -30, 0, 3, 30), new AABB(1, 0, -30, 30, 3, 30), new AABB(-30, 2, -30, 30, 3, 30));
        PetBody pet = new PetBody(false, 0.6, 0.7, new Random(11));
        pet.tick(owner(0.5, 0, 0, 0), tunnel);
        assertTrue(pet.at().x > 0.29 && pet.at().x < 0.71, "it's in the wall at " + pet.at());
    }
}

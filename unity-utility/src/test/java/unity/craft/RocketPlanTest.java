package unity.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import unity.craft.RocketPlan.Step;

class RocketPlanTest {
    private static RocketPlan plan(int rockets, int paper, int cane, int powder, int power, boolean powderAround, boolean caneAround) {
        return RocketPlan.next(rockets, 64, paper, cane, powder, power, powderAround, caneAround);
    }

    @Test
    void enoughIsEnough() {
        assertEquals(new RocketPlan(Step.ENOUGH, 0), plan(64, 0, 0, 0, 1, true, true));
        assertEquals(new RocketPlan(Step.ENOUGH, 0), plan(70, 9, 9, 9, 1, true, true));
    }

    @Test
    void gunpowderComesFirst() {
        assertEquals(new RocketPlan(Step.FETCH_POWDER, 22), plan(0, 64, 0, 0, 1, true, true));
        assertEquals(new RocketPlan(Step.FETCH_POWDER, 56), plan(0, 64, 0, 10, 3, true, true));
        assertEquals(Step.NO_POWDER, plan(0, 64, 0, 2, 3, false, true).step());
    }

    @Test
    void withLittleGunpowderNoMoreCaneIsCutThanNeeded() {
        // Enough for five crafts: five sheets, so two times three pieces of cane.
        assertEquals(new RocketPlan(Step.FETCH_CANE, 6), plan(0, 0, 0, 5, 1, false, true));
        assertEquals(new RocketPlan(Step.FETCH_CANE, 1), plan(0, 0, 5, 5, 1, false, true));
        assertEquals(new RocketPlan(Step.MAKE_PAPER, 2), plan(0, 0, 6, 5, 1, false, true));
        assertEquals(new RocketPlan(Step.MAKE_ROCKETS, 5), plan(0, 6, 0, 5, 1, false, true));
    }

    @Test
    void usesWhatIsThereWhenNothingMoreIsAround() {
        assertEquals(new RocketPlan(Step.MAKE_PAPER, 1), plan(0, 0, 5, 64, 1, false, false));
        assertEquals(new RocketPlan(Step.MAKE_ROCKETS, 2), plan(0, 2, 2, 64, 1, false, false));
        assertEquals(new RocketPlan(Step.NO_PAPER, 22), plan(0, 0, 2, 64, 1, false, false));
        assertEquals(new RocketPlan(Step.MAKE_ROCKETS, 1), plan(62, 5, 0, 1, 1, false, false));
    }
}

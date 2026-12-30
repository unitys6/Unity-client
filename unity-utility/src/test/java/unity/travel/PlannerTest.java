package unity.travel;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import unity.travel.Planner.End;
import unity.travel.Planner.Kind;
import unity.travel.Planner.Plan;
import unity.travel.Planner.Step;

/** On small made-up worlds: a floor at height 0 to stand on at 1, unless something else is put there. */
class PlannerTest {
    private final Map<Long, Integer> blocks = new HashMap<>();
    private int floor = Cells.FULL;
    /** Chunks from here on haven't been received. */
    private int unknownFrom = 100;

    private static long key(int x, int y, int z) {
        return (x + 1000L) << 40 | (z + 1000L) << 20 | y + 100;
    }

    private int cell(int x, int y, int z) {
        if (x >= unknownFrom) return Cells.UNKNOWN;
        if (y < -8) return Planner.VOID;
        // A rim, so that a search without a way comes to an end.
        if (Math.abs(x) > 40 || Math.abs(z) > 40) return Cells.FULL;
        Integer put = blocks.get(key(x, y, z));
        return put != null ? put : y == 0 ? floor : Cells.AIR;
    }

    private void put(int cell, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) blocks.put(key(x, y, z), cell);
    }

    private Plan plan(int x, int y, int z) {
        Planner planner = new Planner(this::cell);
        return planner.plan(planner.start(0.5, 16, 0.5), x, y, z, 0, List.of(), 50_000, () -> false);
    }

    private static boolean touches(Plan plan, int x1, int z1, int x2, int z2) {
        return plan.steps().stream().anyMatch(s -> s.x() >= x1 && s.x() <= x2 && s.z() >= z1 && s.z() <= z2);
    }

    private static Step last(Plan plan) {
        return plan.steps().getLast();
    }

    @Test
    void straightOverOpenGround() {
        Plan plan = plan(10, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertEquals(11, plan.steps().size());
        assertTrue(plan.steps().stream().allMatch(s -> s.z() == 0 && s.h() == 16));
    }

    @Test
    void roundAWallWithoutCuttingItsCorners() {
        put(Cells.FULL, 5, 1, -6, 5, 3, 6);
        Plan plan = plan(10, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertFalse(touches(plan, 5, -6, 5, 6));
        for (int i = 1; i < plan.steps().size(); i++) {
            Step a = plan.steps().get(i - 1), b = plan.steps().get(i);
            assertEquals(0, Cells.top(cell(a.x(), 1, b.z())), "through a corner");
            assertEquals(0, Cells.top(cell(b.x(), 1, a.z())), "through a corner");
        }
    }

    @Test
    void upStairsAndDownAgain() {
        for (int i = 0; i < 4; i++) {
            put(Cells.FULL, 4 + i, 1, -40, 4 + i, i + 1, 40);
            put(Cells.FULL | Cells.STAIR, 4 + i, i + 1, 0, 4 + i, i + 1, 0);
        }
        put(Cells.FULL, 8, 1, -40, 12, 4, 40);
        put(Cells.FULL, 13, 1, -40, 13, 1, 40);
        Plan plan = plan(16, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertTrue(plan.steps().stream().anyMatch(s -> s.h() == 80));
        assertTrue(plan.steps().stream().anyMatch(s -> s.kind() == Kind.STAIR));
        assertTrue(plan.steps().stream().anyMatch(s -> s.kind() == Kind.DROP));
    }

    @Test
    void neverUpTwoOrDownFour() {
        put(Cells.FULL, 5, 1, -40, 40, 2, 40);
        assertEquals(End.NO_WAY, plan(10, 3, 0).end());
        blocks.clear();
        // Standing on four high, with nothing but the drop around.
        put(Cells.FULL, 0, 1, 0, 0, 4, 0);
        Planner planner = new Planner(this::cell);
        assertEquals(End.NO_WAY, planner.plan(new int[] {0, 5, 0}, 10, 1, 0, 0, List.of(), 50_000, () -> false).end());
    }

    @Test
    void overASlabAndUnderNothingLow() {
        put(Cells.solid(0, 8) | Cells.STAND, 3, 1, -40, 3, 1, 40);
        Plan plan = plan(6, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertTrue(plan.steps().stream().anyMatch(s -> s.h() == 24));
        assertTrue(plan.steps().stream().noneMatch(s -> s.kind() == Kind.JUMP));
        // A block over the slab leaves too little room.
        put(Cells.FULL, 3, 4, -40, 3, 5, 40);
        assertEquals(End.THERE, plan(6, 1, 0).end());
        put(Cells.FULL, 3, 3, -40, 3, 3, 40);
        assertEquals(End.NO_WAY, plan(6, 1, 0).end());
    }

    @Test
    void notOverAGapToTheVoid() {
        for (int x = 4; x <= 6; x++) put(Cells.AIR, x, 0, -40, x, 0, 40);
        assertEquals(End.NO_WAY, plan(10, 1, 0).end());
        // One bridge, and it's taken with care.
        put(Cells.FULL, 4, 0, 9, 6, 0, 9);
        Plan plan = plan(10, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertTrue(touches(plan, 5, 9, 5, 9));
        assertTrue(plan.steps().stream().filter(s -> s.x() == 5).allMatch(Step::edge));
    }

    @Test
    void roundLavaFireAndCactus() {
        put(Cells.LAVA, 4, 0, -3, 7, 0, 3);
        Plan plan = plan(10, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertFalse(touches(plan, 4, -3, 7, 3));
        assertTrue(plan.steps().stream().noneMatch(Step::edge), "keeps away from the edge when there's room");
        put(Cells.DANGER, 4, 1, -40, 4, 1, 40);
        assertEquals(End.NO_WAY, plan(10, 1, 0).end());
    }

    @Test
    void whatWasntReceivedIsNeitherEmptyNorAWall() {
        unknownFrom = 16;
        Plan plan = plan(30, 1, 0);
        assertEquals(End.EDGE, plan.end());
        assertEquals(15, last(plan).x());
        // A hole in the floor there would be nothing to know about.
        assertTrue(plan.steps().stream().allMatch(s -> s.x() < 16));
        // That end was tried: another one, further along.
        Planner planner = new Planner(this::cell);
        Plan other = planner.plan(planner.start(0.5, 16, 0.5), 30, 1, 0, 0, List.of(new int[] {15, 0}), 50_000, () -> false);
        assertEquals(End.EDGE, other.end());
        assertTrue(Math.abs(last(other).z()) > 6);
    }

    @Test
    void noWayIntoAClosedRoom() {
        put(Cells.FULL, 8, 1, -2, 12, 4, 2);
        put(Cells.AIR, 9, 1, -1, 11, 3, 1);
        assertEquals(End.NO_WAY, plan(10, 1, 0).end());
    }

    @Test
    void swimsAcrossAndStaysOnTop() {
        put(Cells.WATER, 4, -3, -40, 12, 0, 40);
        put(Cells.FULL, 4, -4, -40, 12, -4, 40);
        Plan plan = plan(16, 1, 0);
        assertEquals(End.THERE, plan.end());
        assertTrue(plan.steps().stream().anyMatch(s -> s.kind() == Kind.SWIM));
        assertTrue(plan.steps().stream().allMatch(s -> s.y() >= 0));
    }

    @Test
    void climbsALadder() {
        put(Cells.FULL, 5, 1, -40, 40, 6, 40);
        put(Cells.CLIMB, 4, 1, 0, 4, 6, 0);
        Plan plan = plan(10, 7, 0);
        assertEquals(End.THERE, plan.end());
        assertTrue(plan.steps().stream().filter(s -> s.kind() == Kind.CLIMB).count() >= 4);
    }

    @Test
    void stopsWhenTheBudgetIsSpentOrNobodyWantsItAnyMore() {
        put(Cells.FULL, 30, 1, -40, 30, 4, 40);
        Planner planner = new Planner(this::cell);
        Plan plan = planner.plan(planner.start(0.5, 16, 0.5), 38, 1, 0, 0, List.of(), 400, () -> false);
        assertEquals(End.CLOSER, plan.end());
        assertTrue(plan.looked() <= 400);
        assertEquals(End.CANCELLED, planner.plan(planner.start(0.5, 16, 0.5), 38, 1, 0, 0, List.of(), 50_000, () -> true).end());
    }

    @Test
    void neverStartsInsideSomething() {
        put(Cells.FULL, -3, 0, -3, 3, 6, 3);
        assertEquals(End.NO_START, plan(10, 1, 0).end());
    }
}

package unity.world.bases;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import unity.world.bases.BaseGroups.Group;
import unity.world.bases.BaseGroups.Item;

class BaseGroupsTest {
    private static Item item(int x, int y, int z, String name, boolean theirs) {
        return new Item(x, y, z, name, BaseKind.of(name), theirs, false);
    }

    private static List<Item> row(int x, int y, int z, int n, String name, boolean theirs) {
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(item(x + i, y, z, name, theirs));
        return out;
    }

    @Test
    void knowsWhatBasesAreMadeOf() {
        assertEquals(BaseKind.STORAGE, BaseKind.of("light_blue_shulker_box"));
        assertEquals(BaseKind.STORAGE, BaseKind.of("waxed_oxidized_copper_chest"));
        assertEquals(BaseKind.STORAGE, BaseKind.of("oak_shelf"));
        assertEquals(BaseKind.STATIONS, BaseKind.of("chiseled_bookshelf"));
        assertEquals(BaseKind.MACHINES, BaseKind.of("water_cauldron"));
        assertEquals(BaseKind.REDSTONE, BaseKind.of("redstone_lamp"));
        assertEquals(BaseKind.REDSTONE, BaseKind.of("powered_rail"));
        assertEquals(BaseKind.LAMPS, BaseKind.of("wall_torch"));
        assertEquals(BaseKind.BUILT, BaseKind.of("spruce_planks"));
        for (String nature : List.of("stone", "deepslate", "oak_log", "air", "water", "diamond_ore", "raw_iron_block", "amethyst_block", "sculk", "glowstone")) assertNull(BaseKind.of(nature), nature);
    }

    @Test
    void blocksCloseTogetherAreOneBase() {
        List<Item> all = row(0, -20, 0, 8, "chest", false);
        all.addAll(row(12, -18, 3, 4, "hopper", false));
        all.addAll(row(200, -20, 0, 9, "barrel", false));
        List<Group> bases = BaseGroups.of(all, 6);
        assertEquals(2, bases.size());
        assertEquals(12, bases.getFirst().items().size());
        assertArrayEquals(new int[] {0, -20, 0, 15, -18, 3}, bases.getFirst().box());
        assertEquals("8 chest, 4 hopper", bases.getFirst().words(3));
    }

    @Test
    void worksOnBothSidesOfZeroAndFarOut() {
        for (int at : new int[] {-3, -30_000_000 + 10, 29_999_900}) {
            List<Group> bases = BaseGroups.of(row(at, -60, at, 7, "chest", false), 6);
            assertEquals(1, bases.size(), "at " + at);
            assertEquals(7, bases.getFirst().items().size());
        }
    }

    @Test
    void aStructuresOwnBlocksDontMakeABase() {
        assertTrue(BaseGroups.of(row(0, 0, 0, 20, "chest", true), 1).isEmpty());
        // But they light up in one that somebody built around them.
        List<Item> all = row(0, 0, 0, 5, "chest", true);
        all.addAll(row(0, 2, 0, 6, "ender_chest", false));
        assertEquals(11, BaseGroups.of(all, 6).getFirst().items().size());
    }

    @Test
    void threeKindsAreEnough() {
        List<Item> all = new ArrayList<>(List.of(item(0, 0, 0, "chest", false), item(1, 0, 0, "furnace", false)));
        assertTrue(BaseGroups.of(all, 6).isEmpty());
        all.add(item(2, 0, 0, "crafting_table", false));
        assertEquals(1, BaseGroups.of(all, 6).size());
    }

    @Test
    void aLitTunnelIsNeitherABaseNorPartOfOne() {
        List<Item> all = new ArrayList<>();
        for (int i = 0; i < 40; i++) all.add(item(i * 5, 0, 0, "torch", false));
        assertTrue(BaseGroups.of(all, 6).isEmpty());
        all.addAll(row(0, 0, 2, 8, "chest", false));
        Group base = BaseGroups.of(all, 6).getFirst();
        assertTrue(base.items().size() > 8 && base.box()[3] < 24, "only the lamps beside it: " + base.box()[3]);
    }

    @Test
    void portalsAndAnchorsAreLeftAnywhere() {
        assertTrue(BaseGroups.of(row(0, 0, 0, 10, "nether_portal", false), 6).isEmpty());
        assertTrue(BaseGroups.of(row(0, 0, 0, 10, "respawn_anchor", false), 6).isEmpty());
    }
}

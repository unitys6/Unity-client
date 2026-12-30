package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class NatureTest {
    private static boolean self(String before, String after, boolean unknown, boolean wet) {
        return Nature.change("minecraft:" + before, "minecraft:" + after, unknown, () -> wet);
    }

    @Test
    void knowsWhatHappensByItself() {
        assertTrue(self("air", "short_grass", false, false), "grass grows");
        assertTrue(self("dirt", "grass_block", false, false), "grass spreads");
        assertTrue(self("crimson_nylium", "netherrack", false, false), "nylium dies under a block");
        assertTrue(self("warped_nylium", "netherrack", true, false), "nylium dies under a block");
        assertFalse(self("crimson_nylium", "air", false, false), "somebody dug it up");
        assertTrue(self("oak_leaves", "air", false, false), "leaves fall");
        assertTrue(self("gravel", "air", false, false), "gravel falls");
        assertTrue(self("air", "water", false, false), "water flows");
        assertTrue(self("lava", "obsidian", false, false), "lava cools");
        assertTrue(self("air", "cobblestone", false, true), "lava cools as it flows");
        assertTrue(self("air", "stone", true, false), "seen only after it cooled");
    }

    @Test
    void machinesRunByThemselves() {
        assertTrue(self("piston_head", "air", false, false));
        assertTrue(self("air", "moving_piston", false, false));
        assertTrue(self("moving_piston", "white_concrete", false, false), "carried there");
        assertTrue(self("white_concrete", "moving_piston", false, false), "carried away");
        assertTrue(self("melon", "air", false, false), "a farm at work");
        assertFalse(self("air", "piston", false, false), "somebody built one");
        assertFalse(self("observer", "air", false, false), "somebody took one");
    }

    @Test
    void knowsWhatTakesAHand() {
        assertFalse(self("stone", "air", false, false));
        assertFalse(self("deepslate", "air", false, true), "mined next to water");
        assertFalse(self("air", "cobblestone", false, false), "nothing there to cool");
        assertFalse(self("air", "chest", false, true));
        assertFalse(self("air", "oak_planks", true, true));
        assertFalse(self("diamond_ore", "air", false, false));
    }

    @Test
    void rockThatWasOnlySentIsNobodysWork() {
        // As sent by a server that fills caves with rock while water and lava run in them.
        for (String[] c : new String[][] {{"deepslate", "water"}, {"tuff", "water"}, {"deepslate", "lava"}, {"deepslate", "cobblestone"}, {"stone", "obsidian"}}) assertTrue(self(c[0], c[1], false, false), c[0] + " to " + c[1]);
        assertFalse(self("deepslate", "air", false, false), "mined");
        assertFalse(self("deepslate", "cobbled_deepslate", false, false), "no water makes that");
        assertFalse(self("chest", "lava", false, false), "nobody sends a chest for rock");
    }

    @Test
    void whatChangedInHiddenGroundMayHaveBeenTheSameBefore() {
        // The server left out what was there, so it looks like air became something.
        for (String id : new String[] {"dirt", "grass_block", "farmland", "sculk_sensor", "sculk_shrieker", "deepslate_redstone_ore", "weathered_cut_copper", "dead_tube_coral_block"})
            assertTrue(self("air", id, true, false), id);
        for (String id : new String[] {"chest", "oak_planks", "waxed_oxidized_copper", "cobbled_deepslate", "torch", "redstone_block"}) assertFalse(self("air", id, true, false), id);
        // Where the ground was sent, somebody did put it there.
        assertFalse(self("air", "dirt", false, false));
        assertFalse(self("air", "sculk_sensor", false, false));
    }

    @Test
    void whatWaterAndMobsLeaveIsLitter() {
        for (String id : new String[] {"moss_carpet", "wheat_seeds", "oak_sapling", "poppy", "gravel", "red_sand", "pointed_dripstone", "rotten_flesh", "bone", "string", "big_dripleaf", "glow_berries", "egg", "azalea", "flowering_azalea"})
            assertTrue(Nature.litter("minecraft:" + id), id);
        for (String id : new String[] {"cobblestone", "cobbled_deepslate", "diamond", "raw_iron", "torch", "oak_planks", "iron_pickaxe", "ender_chest", "coal", "netherite_scrap", "white_bed"})
            assertFalse(Nature.litter("minecraft:" + id), id);
    }
}

package unity.world.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;
import unity.world.storage.Stash.Held;

class StashLogTest {
    private static Held held(int slot, String id, int count, String words, Held... inside) {
        return new Held(slot, "minecraft:" + id, count, id, null, words, List.of(inside));
    }

    private static Stash chest(int x, int z, int x2, int z2, long time, Held... items) {
        return new Stash("chest", "", x, 10, z, x2, z2, x == x2 && z == z2 ? 27 : 54, time, List.of(items));
    }

    @Test
    void countsWhatsInBoxesTooButNothingTwice() {
        Held box = held(1, "red_shulker_box", 1, "red shulker box red shulker box", held(0, "diamond", 64, "diamond diamond"), held(1, "diamond_sword", 1, "diamond sword diamond sword sharpness v"));
        Stash s = chest(0, 0, 0, 0, 1, held(0, "diamond", 10, "diamond diamond"), box, held(2, "dirt", 5, "dirt dirt"));
        assertEquals(75, s.count("diamond"));
        assertEquals(74, s.count("Diamond ") - s.count("sharpness"));
        assertEquals(1, s.count("sword sharp"), "each word on its own, in any order");
        assertEquals(1, s.count("shulker"));
        assertEquals(0, s.count("emerald"));
    }

    @Test
    void openedAgainItReplacesWhatWasKnown() {
        StashLog log = new StashLog();
        log.put(chest(5, 5, 5, 5, 1));
        log.put(chest(6, 5, 6, 5, 2));
        log.put(chest(8, 5, 8, 5, 2));
        assertEquals(3, log.all().size());
        // The two were joined to a large one since.
        log.put(chest(6, 5, 5, 5, 3, held(0, "dirt", 1, "dirt")));
        assertEquals(2, log.all().size());
        assertSame(log.at(5, 10, 5), log.at(6, 10, 5));
        assertEquals(3, log.at(5, 10, 5).time());
        assertNull(log.at(5, 11, 5));
        assertTrue(log.remove(5, 10, 5));
        assertFalse(log.remove(6, 10, 5));
        assertEquals(1, log.all().size());
    }

    @Test
    void theEnderChestIsTheSameEverywhere() {
        StashLog log = new StashLog();
        log.put(new Stash(Stash.ENDER, "", 1, 1, 1, 1, 1, 27, 1, List.of()));
        log.put(new Stash(Stash.ENDER, "", 900, 1, 1, 900, 1, 27, 2, List.of()));
        assertEquals(1, log.all().size());
        assertNull(log.at(900, 1, 1));
        assertFalse(log.remove(900, 1, 1));
    }

    @Test
    void keepsEverything() {
        StashLog log = new StashLog();
        JsonObject data = JsonParser.parseString("{\"id\":\"minecraft:diamond_sword\",\"components\":{\"a\":1}}").getAsJsonObject();
        log.put(new Stash("barrel", "Loot", -7, -30, 9, -7, 9, 27, 1234567890123L, List.of(new Held(26, "minecraft:diamond_sword", 1, "Stabby", data, "stabby diamond sword", List.of(held(3, "dirt", 2, "dirt"))))));
        log.put(chest(1, 2, 2, 2, 5));
        StashLog again = StashLog.load(JsonParser.parseString(log.save().toString()).getAsJsonObject());
        assertEquals(log.all(), again.all());
    }

    @Test
    void whatsBrokenIsLeftOut() {
        StashLog log = StashLog.load(JsonParser.parseString("{\"chests\":[3,{},{\"x\":1,\"y\":2,\"z\":3,\"size\":99999,\"items\":[{\"id\":\"\",\"count\":3},{\"id\":\"a\",\"count\":0},{\"id\":\"b\",\"count\":2,\"inside\":7},\"x\"]}]}").getAsJsonObject());
        assertEquals(1, log.all().size());
        assertEquals(108, log.all().getFirst().size());
        assertEquals(1, log.all().getFirst().items().size());
        assertTrue(StashLog.load(null).all().isEmpty());
    }

    @Test
    void theOldestGoesWhenThereAreTooMany() {
        StashLog log = new StashLog();
        for (int i = 0; i < 4005; i++) log.put(chest(i * 3, 0, i * 3, 0, i == 7 ? 0 : 100 + i));
        assertEquals(4000, log.all().size());
        assertNull(log.at(21, 10, 0));
        assertNotNull(log.at(4004 * 3, 10, 0));
    }
}

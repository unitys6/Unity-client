package unity.world.bases;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class BaseLogTest {
    private static final String HERE = "minecraft:overworld", NETHER = "minecraft:the_nether";

    @Test
    void findsNearEachOtherAreOneBase() {
        BaseLog log = new BaseLog();
        Base first = log.add("Base", "3 chests", 100, 20, 100, HERE, 5, false);
        assertNotNull(first);
        assertNull(log.add("Base", "3 chests and 2 beds", 140, 30, 60, HERE, 6, false));
        assertEquals("3 chests and 2 beds", first.what);
        assertNull(log.add("Base", "a bed", 100, 20, 100, HERE, 7, false));
        assertEquals("3 chests and 2 beds", first.what, "less than was known already");
        assertNotNull(log.add("Base", "", 100, 20, 100, NETHER, 7, false));
        assertNotNull(log.add("Base", "", 100 + BaseLog.SAME, 20, 100, HERE, 8, false));
        assertEquals(3, log.all().size());
        assertSame(first, log.at(120, 120, HERE));
        assertNull(log.at(100, 400, HERE));
    }

    @Test
    void namesAreNeverTheSame() {
        BaseLog log = new BaseLog();
        for (int i = 0; i < 4; i++) log.add("Base", "", i * 1000, 0, 0, HERE, i, false);
        assertEquals("[Base, Base 2, Base 3, Base 4]", log.all().stream().map(b -> b.name).toList().toString());
        log.all().get(1).name = "Home";
        assertEquals("Base 2", log.add("Base", "", 9000, 0, 0, HERE, 9, false).name);
    }

    @Test
    void crossedOutOnesStayAwayUnlessYouAsk() {
        BaseLog log = new BaseLog();
        Base b = log.add("Base", "", -500, 12, 700, HERE, 1, false);
        log.remove(b);
        for (int[] off : new int[][] {{0, 0}, {25, -25}, {-31, 31}}) assertNull(log.add("Base", "", -500 + off[0], 12, 700 + off[1], HERE, 2, false), off[0] + " " + off[1]);
        BaseLog again = BaseLog.load(log.save());
        assertNull(again.add("Base", "", -500, 12, 700, HERE, 3, false), "after a restart too");
        assertNotNull(again.add("Base", "", -500, 12, 700, NETHER, 3, false));
        assertNotNull(again.add("Base", "", -500, 12, 700, HERE, 4, true));
        assertNotNull(log.add("Base", "", -200, 12, 700, HERE, 5, false));
    }

    @Test
    void keepsEverything() {
        BaseLog log = new BaseLog();
        Base b = log.add("Base", "6 blocks", 1, -30, -9, NETHER, 1234567890123L, false);
        b.name = "Kelp \"farm\"";
        b.note = "Two people, \u00e9v\u00e9ry evening";
        b.visited = 99;
        b.picture = "ab12-55.png";
        b.from = 33.5;
        Base r = BaseLog.load(JsonParser.parseString(log.save().toString()).getAsJsonObject()).all().getFirst();
        assertEquals(b.id, r.id);
        assertEquals(b.name + b.note + b.what + b.dimension + b.picture, r.name + r.note + r.what + r.dimension + r.picture);
        assertEquals(b.x + " " + b.y + " " + b.z + " " + b.found + " " + b.visited + " " + b.from, r.x + " " + r.y + " " + r.z + " " + r.found + " " + r.visited + " " + r.from);
    }

    @Test
    void whatsBrokenIsLeftOut() {
        JsonObject json = JsonParser.parseString("{\"bases\":[1,null,{\"name\":\"no place\"},{\"x\":4,\"z\":1e12},{\"x\":4,\"z\":5,\"picture\":\"../../../secret.png\"},{\"x\":\"a\",\"z\":[]}],\"crossed\":[{},\"minecraft:overworld 3 3\"]}").getAsJsonObject();
        BaseLog log = BaseLog.load(json);
        assertEquals(1, log.all().size());
        assertEquals("", log.all().getFirst().picture, "only files of its own");
        assertNull(log.add("Base", "", 200, 0, 200, HERE, 0, false));
        assertEquals(0, BaseLog.load(null).all().size());
        assertEquals(0, BaseLog.load(new JsonObject()).all().size());
    }
}

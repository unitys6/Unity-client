package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.chunks.BlockVolume;
import unity.world.mapping.ChunkMap;

/** Small rooms on servers that send the same rock for every block, and the structures that have such rooms too. */
class RoomTest {
    private static final String ROCK = "minecraft:deepslate", AIR = "minecraft:air", FOLDER = "trial_chambers/";
    private static final int SIZE = 6;

    private interface Shape {
        /** Whether a cell is open, or null where it's as nature made it. */
        Boolean open(int x, int y, int z);
    }

    private static Blueprints pieces(String... names) {
        Blueprints all = new Blueprints();
        for (String name : names) {
            try (InputStream in = Blueprints.class.getResourceAsStream("/data/minecraft/structure/" + name + ".nbt")) {
                assertNotNull(in, "the game has no " + name);
                all.add(name.startsWith(FOLDER) ? Structures.TRIAL_CHAMBER : Structures.ANCIENT_CITY, name, in);
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }
        return all;
    }

    private static final Blueprints CHAMBER = pieces(FOLDER + "chamber/chamber_8");

    /** Natural ground with something in it, sent as shapes below y 0. */
    private static RegionAnalyzer.Result look(Blueprints known, Set<Long> missing, Shape shape) {
        Map<Long, ChunkReport> reports = new HashMap<>();
        Map<Long, ChunkMap> maps = new HashMap<>();
        for (int cx = 0; cx < SIZE; cx++) for (int cz = 0; cz < SIZE; cz++) {
            if (missing.contains(ChunkReport.key(cx, cz))) continue;
            BlockVolume real = ChunkAnalyzerTest.nature(cx * 31L + cz).build();
            BlockVolume.Builder sent = new BlockVolume.Builder(-64, 384);
            for (int y = -64; y < 320; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                Boolean open = y < 0 ? shape.open(cx * 16 + x, y, cz * 16 + z) : null;
                String is = open == null ? real.block(x, y + 64, z) : open ? AIR : ROCK;
                sent.set(x, y, z, y < 0 && !is.endsWith("air") ? ROCK : is);
            }
            BlockVolume v = sent.build();
            Masking m = Masking.of(v);
            assertTrue(m.summary.cover() > 0, "it isn't known that only shapes were sent");
            ChunkReport r = ChunkAnalyzer.analyze(cx, cz, 0, v, null, 0, null, m, Set.of(), List.of());
            reports.put(r.key(), r);
            maps.put(r.key(), new ChunkMap(cx, cz, v, new int[v.palette().length], false, m));
        }
        return RegionAnalyzer.analyse(reports.values(), maps::get, new RoomFinder(() -> known));
    }

    /** A room with walls three thick around it, and chests along its floor. */
    private static Shape room(int x0, int y0, int z0, int x1, int y1, int z1) {
        return (x, y, z) -> {
            if (x < x0 - 3 || x > x1 + 3 || y < y0 - 3 || y > y1 + 3 || z < z0 - 3 || z > z1 + 3) return null;
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1 && !(y < y0 + 2 && z % 3 == 0);
        };
    }

    private static List<Dig> built(RegionAnalyzer.Result r) {
        return r.digs().stream().filter(d -> d.type() == Dig.Type.BUILT).toList();
    }

    @Test
    void aSmallRoomIsKnownByItsCeiling() {
        // Over the border of two chunks, one wall right on it.
        RegionAnalyzer.Result r = look(CHAMBER, Set.of(), room(43, -40, 32, 51, -34, 40));
        List<Dig> found = built(r);
        assertEquals(1, found.size(), found.toString());
        assertArrayEquals(new int[] {43, -40, 32, 51, -34, 40}, found.getFirst().box(), Arrays.toString(found.getFirst().box()));
        assertTrue(found.getFirst().closed());
        Site site = r.sites().stream().filter(s -> s.kind() == Site.Kind.BASE).findFirst().orElseThrow();
        assertEquals("Likely base", site.title());
        assertTrue(site.score() >= 70 && site.tags().contains("room 9\u00d77\u00d79"), site.toString());
    }

    @Test
    void severalShortEdgesCountTogether() {
        assertEquals(1, built(look(CHAMBER, Set.of(), room(43, -40, 36, 47, -36, 42))).size());
        // One that small could be anything.
        assertEquals(0, built(look(CHAMBER, Set.of(), room(43, -40, 36, 45, -38, 38))).size());
    }

    @Test
    void natureHasNone() {
        assertEquals(0, built(look(CHAMBER, Set.of(), (x, y, z) -> null)).size());
    }

    @Test
    void nothingIsSaidWithoutTheGamesOwnPieces() {
        assertEquals(0, built(look(Blueprints.NONE, Set.of(), room(43, -40, 32, 51, -34, 40))).size());
    }

    @Test
    void nothingIsSaidBesideChunksThatNeverCame() {
        assertEquals(0, built(look(CHAMBER, Set.of(ChunkReport.key(4, 2)), room(43, -40, 32, 51, -34, 40))).size());
    }

    @Test
    void aTrialChamberIsOne() {
        Shape chamber = chamber(false);
        RegionAnalyzer.Result r = look(CHAMBER, Set.of(), chamber);
        assertFalse(r.shapes().isEmpty(), "it isn't recognized");
        assertEquals(Structures.TRIAL_CHAMBER, r.shapes().getFirst().of());
        assertEquals(0, built(r).size(), built(r).toString());
        // Somebody else's piece doesn't explain it.
        assertNotEquals(0, built(look(pieces("trial_chambers/hallway/straight_staircase"), Set.of(), chamber)).size());
    }

    @Test
    void aTrialChamberIsOneWithThingsInIt() {
        // Pots, spawners and a cave that runs through a corner of it.
        assertFalse(look(CHAMBER, Set.of(), chamber(true)).shapes().isEmpty());
    }

    /** The game's own room, turned once, somewhere in the rock. */
    private static Shape chamber(boolean worn) {
        try (InputStream in = Blueprints.class.getResourceAsStream("/data/minecraft/structure/" + FOLDER + "chamber/chamber_8.nbt")) {
            var tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var palette = tag.contains("palette") ? tag.getListOrEmpty("palette") : tag.getListOrEmpty("palettes").getListOrEmpty(0);
            int deep = tag.getListOrEmpty("size").getIntOr(2, 0);
            Map<List<Integer>, Boolean> cells = new HashMap<>();
            for (int i = 0; i < tag.getListOrEmpty("blocks").size(); i++) {
                var b = tag.getListOrEmpty("blocks").getCompoundOrEmpty(i);
                var pos = b.getListOrEmpty("pos");
                String block = palette.getCompoundOrEmpty(b.getIntOr("state", 0)).getStringOr("Name", "");
                if (block.endsWith("structure_void") || block.endsWith("jigsaw")) continue;
                cells.put(List.of(38 + deep - 1 - pos.getIntOr(2, 0), pos.getIntOr(1, 0) - 45, 36 + pos.getIntOr(0, 0)), block.endsWith("air"));
            }
            return (x, y, z) -> {
                Boolean is = cells.get(List.of(x, y, z));
                if (worn && is != null && is && (x * 31 + z * 17 + y * 7) % 60 == 0) return false;
                return is != null ? is : x > 30 && x < 70 && z > 30 && z < 70 && y > -50 && y < -15 ? Boolean.FALSE : null;
            };
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}

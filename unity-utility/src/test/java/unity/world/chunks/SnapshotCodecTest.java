package unity.world.chunks;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnapshotCodecTest {
    private static BlockVolume volume() {
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 60, 15, "minecraft:stone");
        for (int i = 0; i < 200; i++) b.set(i % 16, i % 90 - 60, i / 16 % 16, "minecraft:block_" + i);
        return b.build();
    }

    @Test
    void survivesARoundTrip() throws Exception {
        BlockVolume v = volume();
        SnapshotCodec.Snapshot back = SnapshotCodec.decode(SnapshotCodec.encode(new SnapshotCodec.Snapshot(77, v)));
        assertEquals(77, back.time());
        assertEquals(-64, back.volume().minY);
        for (int y = 0; y < 384; y += 3) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) assertEquals(v.block(x, y, z), back.volume().block(x, y, z));
    }

    @Test
    void isSmall() throws Exception {
        assertTrue(SnapshotCodec.encode(new SnapshotCodec.Snapshot(0, volume())).length < 8000);
    }

    @Test
    void refusesDamagedData() throws Exception {
        byte[] data = SnapshotCodec.encode(new SnapshotCodec.Snapshot(1, volume()));
        assertThrows(Exception.class, () -> SnapshotCodec.decode(java.util.Arrays.copyOf(data, data.length / 2)));
        assertThrows(Exception.class, () -> SnapshotCodec.decode(new byte[] {1, 2, 3}));
    }

    @Test
    void storeKeepsTheNewest(@TempDir Path folder) throws Exception {
        SnapshotStore store = new SnapshotStore(folder);
        for (int i = 0; i < 5; i++) {
            store.write(i, -i, new SnapshotCodec.Snapshot(i, volume()));
            Files.setLastModifiedTime(folder.resolve(i + "." + -i + ".uns"), java.nio.file.attribute.FileTime.fromMillis(1_000_000L + i * 1000));
        }
        Files.writeString(folder.resolve("note.txt"), "not ours");
        SnapshotStore again = new SnapshotStore(folder);
        java.util.Set<String> listed = new java.util.HashSet<>();
        again.open(3, (x, z, time) -> listed.add(x + " " + z + " " + time));
        assertEquals(3, again.known().size());
        assertTrue(listed.contains("0 0 1000000") && listed.contains("4 -4 1004000") && listed.size() == 5, "told about " + listed);
        assertTrue(again.has(4, -4));
        assertFalse(again.has(0, 0));
        assertEquals(4, again.read(4, -4).time());
        assertTrue(Files.exists(folder.resolve("note.txt")));
    }
}

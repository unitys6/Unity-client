package unity.world;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldNamesTest {
    @Test
    void tellsWorldsBehindOneAddressApart(@TempDir Path folder) {
        String first = WorldNames.file(folder, "minecraft:overworld", 11), second = WorldNames.file(folder, "minecraft:overworld", 22);
        // The first keeps the name everything had before, so nothing that was remembered is lost.
        assertEquals("minecraft.overworld", first);
        assertNotEquals(first, second);
        assertEquals(first, WorldNames.file(folder, "minecraft:overworld", 11));
        assertEquals(second, WorldNames.file(folder, "minecraft:overworld", 22));
        assertEquals("minecraft.the_nether", WorldNames.file(folder, "minecraft:the_nether", 22));
    }

    @Test
    void ignoresANumberThatIsAnotherOneEveryTime() {
        List<String> known = new ArrayList<>();
        for (int i = 0; i < 100; i++) WorldNames.at(known, "w" + i);
        assertEquals(0, WorldNames.at(known, "w5"));
        assertEquals(0, WorldNames.at(known, "never seen"));
        assertTrue(known.size() <= WorldNames.MANY + 1);
    }
}

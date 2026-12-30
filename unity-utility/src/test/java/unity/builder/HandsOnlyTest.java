package unity.builder;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The builder has keys, a mouse and a camera. Everything that would go around them is kept out of its code. */
class HandsOnlyTest {
    private static final List<String> NEVER = List.of("net.minecraft.network", "Packet", "getConnection", ".connection", ".send(", "useItemOn(", "useItem(", ".gameMode", "setPos(", "setDeltaMovement", "moveTo(", "setBlock", "handleInventoryMouseClick", "setSelectedSlot", "startDestroyBlock", "continueDestroyBlock");

    @Test
    void nothingButKeys() throws IOException {
        List<String> found = new ArrayList<>();
        List<Path> files = new ArrayList<>(List.of(Path.of("src/main/java/unity/modules/player/BaseBuilder.java")));
        try (Stream<Path> all = Files.list(Path.of("src/main/java/unity/builder"))) {
            all.forEach(files::add);
        }
        for (Path f : files) {
            String code = Files.readString(f).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
            for (String no : NEVER) if (code.contains(no)) found.add(f.getFileName() + ": " + no);
        }
        assertEquals(List.of(), found);
    }
}

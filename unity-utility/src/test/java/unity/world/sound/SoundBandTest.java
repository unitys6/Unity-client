package unity.world.sound;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class SoundBandTest {
    @Test void actionTakesPriorityOverMaterial() {
        String[] sounds = {"block.stone.step","block.chest.break","block.iron_door.place","block.ender_chest.open",
            "block.wooden_trapdoor.close","block.piston.extend","block.water.ambient","block.lava.pop",
            "entity.cow.ambient","block.lever.click","entity.generic.explode","entity.minecart.riding","ambient.cave"};
        for (int i = 0; i < sounds.length; i++) {
            String id = sounds[i];
            assertEquals(SoundBand.values()[i], SoundBand.of(id, SoundKind.of(id, "block")), id);
        }
    }
}

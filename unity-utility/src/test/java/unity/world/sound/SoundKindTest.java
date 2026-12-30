package unity.world.sound;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SoundKindTest {
    @Test
    void knowsWhoMakesWhat() {
        assertEquals(SoundKind.USE, SoundKind.of("block.chest.open", "block"));
        assertEquals(SoundKind.USE, SoundKind.of("block.ender_chest.close", "block"));
        assertEquals(SoundKind.USE, SoundKind.of("block.copper_trapdoor.open", "block"));
        assertEquals(SoundKind.USE, SoundKind.of("block.anvil.use", "block"));
        assertEquals(SoundKind.BUILD, SoundKind.of("block.anvil.place", "block"));
        assertEquals(SoundKind.BUILD, SoundKind.of("block.deepslate.break", "block"));
        assertEquals(SoundKind.BUILD, SoundKind.of("entity.generic.explode", "block"));
        assertEquals(SoundKind.MACHINE, SoundKind.of("block.piston.extend", "block"));
        assertEquals(SoundKind.MACHINE, SoundKind.of("block.beacon.ambient", "block"));
        assertEquals(SoundKind.PLAYER, SoundKind.of("block.stone.step", "player"));
        assertEquals(SoundKind.MOB, SoundKind.of("block.stone.step", "hostile"));
        assertEquals(SoundKind.PLAYER, SoundKind.of("item.armor.equip_netherite", "player"));
        assertEquals(SoundKind.PLAYER, SoundKind.of("item.bucket.empty_lava", "block"));
        assertEquals(SoundKind.PLAYER, SoundKind.of("entity.ender_pearl.throw", "neutral"));
        assertEquals(SoundKind.PLAYER, SoundKind.of("entity.generic.eat", "player"));
        assertEquals(SoundKind.PLAYER, SoundKind.of("entity.firework_rocket.launch", "ambient"));
        assertEquals(SoundKind.MOB, SoundKind.of("entity.zombie.ambient", "hostile"));
        assertEquals(SoundKind.MOB, SoundKind.of("item.crossbow.shoot", "hostile"));
        assertEquals(SoundKind.WORLD, SoundKind.of("entity.lightning_bolt.thunder", "weather"));
        assertEquals(SoundKind.WORLD, SoundKind.of("block.sculk_sensor.clicking", "block"));
        assertEquals(SoundKind.USE, SoundKind.of("music_disc.cat", "record"));
    }

    @Test
    void saysItInWords() {
        assertEquals("Deepslate broken", SoundNames.of("block.deepslate.break", "Block broken", null));
        assertEquals("Diamond Ore broken", SoundNames.of("block.stone.break", "Block broken", "Diamond Ore"));
        assertEquals("Steps on nether bricks", SoundNames.of("block.nether_bricks.step", "Footsteps", null));
        assertEquals("Chest opens", SoundNames.of("block.chest.open", "Chest opens", null));
        assertEquals("Chest open", SoundNames.of("block.chest.open", null, null));
        assertEquals("Shiny new thing", SoundNames.of("event.shiny_new.thing", "subtitles.shiny", null));
    }

    @Test
    void numbersHaveSounds() {
        assertEquals("block.anvil.use", EventSounds.of(1030));
        assertEquals(SoundKind.MOB, SoundKind.of(EventSounds.of(1023), "hostile"));
        assertEquals(SoundKind.USE, SoundKind.of(EventSounds.of(1044), "block"));
        assertNull(EventSounds.of(2000));
    }
}

package unity.world.underground;

/**
 * What's known about one 16-block-high section of a chunk. The client can't see into a section it wasn't
 * sent, so "not sent" is never treated as "empty".
 */
public enum Availability {
    /** Real blocks arrived. */
    BLOCKS("Blocks received", "The server sent this section's blocks", 0xFF2589FF),
    /** Arrived as air, somewhere air is to be expected. */
    AIR("Open air", "Sent as air, above the ground or as part of a large cave", 0xFF45566F),
    /**
     * Arrived without real content where there has to be ground: nothing but air down to the bottom of the
     * world, or one kind of rock throughout.
     */
    BLANK("Sent blank", "Solid ground belongs here, but the server sent only air or a single kind of rock. It may be hiding this part", 0xFFF5B83D),
    /** Open space and what touches it are real; everything buried was swapped for other blocks. */
    SWAPPED("Buried blocks swapped", "Caves, tunnels, rooms and what touches them are real. The server swapped everything buried in between for other blocks, mostly ores", 0xFF8E7BFF),
    /** Open space is real; every block around and in it was sent as the same rock. */
    COVERED("Only shapes sent", "Caves, tunnels and rooms have their real shape. The server sent the same rock for every block, so what's in them isn't known", 0xFFC58BFF),
    /** The chunk isn't loaded now, but was seen before. */
    REMEMBERED("Remembered", "Not loaded now. Shown as it was when last seen", 0xFF8796AD),
    /** The chunk is loaded, and waits for its analysis. */
    PENDING("Being analysed", "Received a moment ago. It's looked at in a second", 0xFF1B4E8C),
    /** The chunk was never sent. */
    MISSING("Not received", "The server hasn't sent this chunk, so nothing is known about it", 0xFF2A3448);

    public final String label, meaning;
    public final int color;

    Availability(String label, String meaning, int color) {
        this.label = label;
        this.meaning = meaning;
        this.color = color;
    }

    /** Whether its open space can be relied on at this moment. */
    public boolean certain() {
        return this == BLOCKS || this == AIR || this == SWAPPED || this == COVERED;
    }
}

package unity.players;

/** Where a player's position comes from. The interface always shows which, so a guess is never taken for a sighting. */
public enum Source {
    DIRECT("Direct", "The server is sending this player to you right now", 0xFF3DD68C),
    LOCATED("Locator bar", "The server gives this place away for the game's own locator bar", 0xFF45B6FF),
    INFERRED("Inferred", "An estimate from how they were moving when last seen", 0xFFF5B83D),
    DIAGNOSTIC("Diagnostic", "From the data feed of a server you run", 0xFFB49CFF),
    HISTORICAL("Historical", "Where they were when last seen", 0xFF8796AD);

    public final String label;
    public final String meaning;
    public final int color;

    Source(String label, String meaning, int color) {
        this.label = label;
        this.meaning = meaning;
        this.color = color;
    }
}

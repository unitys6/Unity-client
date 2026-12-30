package unity.test;

/** What a rude other mod does to the interface, switched on by tests. */
public final class Meddling {
    /** Paints the whole screen red after everything else, as mods with an overlay of their own do. */
    public static volatile boolean cover;
    /** Keeps Minecraft's HUD, and with it every HUD layer, from being drawn. */
    public static volatile boolean cancel;

    private Meddling() {}
}

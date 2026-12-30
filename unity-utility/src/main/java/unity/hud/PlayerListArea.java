package unity.hud;

import unity.UnityClient;

/** Where Minecraft's list of players is on the screen while Tab is held, so that the HUD can make room for it. */
public final class PlayerListArea {
    private static float left, top, right, bottom;
    private static long begun, shown;

    private PlayerListArea() {}

    /** The list is about to be drawn. */
    public static void begin() {
        begun = System.nanoTime();
        left = top = Float.MAX_VALUE;
        right = bottom = 0;
    }

    /** One of the boxes behind it, in Minecraft's GUI units. */
    public static void box(int x1, int y1, int x2, int y2) {
        left = Math.min(left, x1);
        top = Math.min(top, y1);
        right = Math.max(right, x2);
        bottom = Math.max(bottom, y2);
        shown = begun;
    }

    /** Whether it covers a box given in HUD units. */
    static boolean covers(float x, float y, float w, float h) {
        if (System.nanoTime() - shown > 250_000_000L) return false;
        float k = UnityClient.mc().getWindow().getGuiScale() / HudRenderer.unit();
        return x < right * k + 2 && x + w > left * k - 2 && y < bottom * k + 2 && y + h > top * k - 2;
    }
}

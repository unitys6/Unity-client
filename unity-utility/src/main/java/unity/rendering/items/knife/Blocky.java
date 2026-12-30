package unity.rendering.items.knife;

import java.util.List;

/**
 * Knives as Minecraft would draw them: sixteen by sixteen squares, each one a small solid block. They lie from corner to
 * corner as Minecraft's own swords do, and are turned here so that the blade points along +x like that of every other knife.
 */
final class Blocky {
    /** What a square measures, so that they're as large in the hand as Minecraft's items. */
    static final float SQUARE = 0.042f;
    private static final float TURN = (float) Math.sqrt(0.5);

    /** Blade: k its dark rim, h light, b the middle, e the edge. M and m metal, G and g the grip, light and dark. */
    private static final String[] KNIFE = {
        ".............kkk",
        "............khek",
        "...........khbek",
        "..........khbbek",
        ".........khbbek.",
        "........khbbek..",
        ".......khbbek...",
        ".mm...khbbek....",
        ".mMm.khbbek.....",
        "..mMmhbbek......",
        "...mMMbek.......",
        "...gGmMk........",
        "..gGGgmMm.......",
        ".gGGg..mMm......",
        "mGGg....mm......",
        "mmm............."};

    private static final String[] CLAW = {
        "................",
        ".......kkkkk....",
        "......khhhhhkk..",
        ".....mMbbbbbhhk.",
        "....mMMbeeebbbhk",
        "....gmMekkkeebbk",
        "...gGGmk...kkebk",
        "..gGGGg......kek",
        "..gGGg.......kek",
        ".gGGGg........k.",
        ".gGGg...........",
        "mMMMm...........",
        "M..Mm...........",
        "M..M............",
        "mMMm............",
        "................"};

    private static final String[] HELD = {
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "......m.........",
        ".....mM.........",
        "....gGg.........",
        "...gGg..........",
        "..gkg...........",
        ".gGg............",
        "gGg.............",
        "mg..............",
        "................"};

    private static final String[] FOLDS = {
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        ".......Mm.......",
        "......gGm.......",
        ".....gGg........",
        "....gkg.........",
        "...gGg..........",
        "..gGg...........",
        "..mg............"};

    private static final String[] FLIPS = {
        "..............kk",
        ".............khk",
        "............khbk",
        "...........khbek",
        "..........khbek.",
        ".........khbek..",
        "........khbek...",
        ".......mMbek....",
        ".......MmMk.....",
        "........Mm......",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................"};

    private Blocky() {}

    static List<Mesh> claw() {
        return List.of(solid(CLAW, 1.5f, 2.5f, -0.345f, -0.087f));
    }

    static List<Mesh> knife() {
        return List.of(solid(KNIFE, 5.5f, 5.5f, 0.046f, 0));
    }

    /** Three parts that turn around the pins, which are at the origin of the two halves of the handle. */
    static List<Mesh> butterfly() {
        return List.of(solid(HELD, 7, 7, 0, -0.0235f), solid(FLIPS, 7.5f, 6.5f, 0, 0), solid(FOLDS, 7.5f, 6.5f, 0, 0.0235f));
    }

    /**
     * @param col the place on the map, counted from the lower left corner, that comes to
     * @param x   this place in the knife's own space */
    private static Mesh solid(String[] map, float col, float row, float x, float y) {
        Mesh mesh = new Mesh();
        for (int r = 0; r < 16; r++) for (int c = 0; c < 16; c++) {
            char what = map[r].charAt(c);
            if (what == '.') continue;
            float right = c - col, up = 15 - r - row, along = (right + up) * TURN, across = (up - right) * TURN;
            boolean blade = "khbe".indexOf(what) >= 0, metal = what == 'M' || what == 'm';
            // Where on the skin: along the blade and across it, or anywhere on the grip and the metal.
            float u = blade ? Math.clamp((along - 0.5f) / 14, 0.02f, 0.98f) : 0.5f + 0.045f * along, v = !blade ? 0.5f + 0.12f * across : what == 'e' ? 0.94f : Math.clamp(0.42f - 0.13f * across, 0.05f, 0.80f);
            KnifeShape.Section.Part part = blade ? KnifeShape.Section.Part.BLADE : metal ? KnifeShape.Section.Part.METAL : KnifeShape.Section.Part.GRIP;
            float light = switch (what) {
                case 'k' -> blade(map, r, c) ? 0.36f : 0.5f;
                case 'b' -> 0.84f;
                case 'm' -> 0.55f;
                case 'g' -> 0.62f;
                default -> 1;
            };
            float thick = SQUARE * (blade ? 0.40f : metal ? 0.72f : 0.58f);
            boolean[] open = {empty(map, r - 1, c, what), empty(map, r, c + 1, what), empty(map, r + 1, c, what), empty(map, r, c - 1, what)};
            mesh.block(x + along * SQUARE, y + across * SQUARE, SQUARE / 2, thick, open, part.skin(), u, v, light);
        }
        return mesh;
    }

    /** Whether a dark square belongs to the blade, or is a hole in the handle. */
    private static boolean blade(String[] map, int r, int c) {
        for (int[] by : new int[][] {{0, 1}, {1, 0}, {0, -1}, {-1, 0}}) {
            int y = r + by[0], x = c + by[1];
            if (y >= 0 && y < 16 && x >= 0 && x < 16 && "hbe".indexOf(map[y].charAt(x)) >= 0) return true;
        }
        return false;
    }

    /** Whether the side towards that square is seen: nothing is there, or something thinner. */
    private static boolean empty(String[] map, int r, int c, char own) {
        if (r < 0 || r > 15 || c < 0 || c > 15) return true;
        char there = map[r].charAt(c);
        return there == '.' || kind(there) != kind(own);
    }

    private static int kind(char what) {
        return "khbe".indexOf(what) >= 0 ? 0 : what == 'M' || what == 'm' ? 1 : 2;
    }
}

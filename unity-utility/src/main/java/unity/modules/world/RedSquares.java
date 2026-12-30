package unity.modules.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import unity.UnityClient;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.rendering.WorldCanvas;
import unity.world.analysis.ChunkReport;
import unity.world.predictions.SusChunks;

/** Sus chunks as plain flat squares in one colour: a whole chunk each, nothing around it, and flat on its land or all at one height. */
final class RedSquares {
    /** Squares that touch lie in one plane as long as their land differs by no more than this. */
    private static final int EVEN = 4;
    /** Over how many blocks they fade out before the end of what's drawn of the land. */
    private static final double FADES = 24;

    private static final class Square {
        final int x, z;
        SusChunks.Mark mark;
        boolean wanted;
        float shown;
        int land;
        double level = Double.NaN;

        Square(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    /**
     * Squares that touch, with the one of them that says the most.
     *
     * @param y   where they lie
     * @param top just above the highest land over them
     */
    record Group(SusChunks.Mark best, int chunks, double x, double y, double z, double top) {}

    private final Map<Long, Square> squares = new HashMap<>();
    private List<Group> groups = List.of();
    private ClientLevel world;
    private long last;

    /**
     * @param level the height of all of them, or NaN to go by the land of each group
     * @param deep  how far under its land each one lies, or 0 for right on it
     */
    void want(Collection<SusChunks.Mark> marks, double level, double deep) {
        ClientLevel now = UnityClient.mc().level;
        if (now == null) return;
        enter(now);
        for (Square s : squares.values()) s.wanted = false;
        for (SusChunks.Mark m : marks) {
            // Without its land there's nothing to lie on, and it would hang in the sky.
            if (!now.getChunkSource().hasChunk(m.report().x, m.report().z)) continue;
            Square s = squares.computeIfAbsent(m.report().key(), k -> new Square(m.report().x, m.report().z));
            s.wanted = true;
            s.mark = m;
        }
        settle(now, level, deep);
    }

    private void enter(ClientLevel level) {
        if (level == world) return;
        clear();
        world = level;
    }

    void dismiss() {
        groups = List.of();
        for (Square s : squares.values()) s.wanted = false;
    }

    void clear() {
        squares.clear();
        groups = List.of();
    }

    boolean idle() {
        return squares.isEmpty();
    }

    List<Group> groups() {
        return groups;
    }

    /** The height a chunk's square lies at, or NaN. */
    double level(long key) {
        Square s = squares.get(key);
        return s == null ? Double.NaN : s.level;
    }

    /** Everything on show in words, for tests, like {@link SusSheets#lines}. */
    List<String> lines() {
        List<String> out = new ArrayList<>();
        for (Square s : squares.values()) if (s.shown > 0) out.add("sheet " + s.x + " " + s.z + " " + Math.round(s.shown * 100) + " " + String.format(Locale.ROOT, "%.2f", s.level));
        for (Group g : groups) out.add("group " + g.best.report().x + " " + g.best.report().z + " " + g.chunks);
        return out;
    }

    /** On the land of each, and in one plane with those it touches where the land is about even. */
    private void settle(ClientLevel level, double fixed, double deep) {
        Set<Square> left = new HashSet<>();
        for (Square s : squares.values()) if (s.wanted) left.add(s);
        List<Group> all = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Square> group = new ArrayList<>();
            ArrayDeque<Square> open = new ArrayDeque<>();
            Square first = left.iterator().next(), best = first;
            left.remove(first);
            open.add(first);
            double top = Double.NEGATIVE_INFINITY;
            while (!open.isEmpty()) {
                Square s = open.poll();
                group.add(s);
                if (s.mark.sure() > best.mark.sure()) best = s;
                top = Math.max(top, highest(level, s));
                for (int i = 0; i < 9; i++) {
                    Square next = squares.get(ChunkReport.key(s.x + i % 3 - 1, s.z + i / 3 - 1));
                    if (next != null && left.remove(next)) open.add(next);
                }
            }
            if (Double.isNaN(fixed)) {
                int[] land = new int[group.size()];
                for (int i = 0; i < land.length; i++) land[i] = ground(level, group.get(i));
                int[] sorted = land.clone();
                java.util.Arrays.sort(sorted);
                boolean even = sorted[sorted.length - 1] - sorted[0] <= EVEN;
                for (int i = 0; i < land.length; i++) group.get(i).level = Math.max(level.getMinY() + 1, (even ? sorted[sorted.length / 2] : land[i]) - deep) + 0.1;
            } else for (Square s : group) s.level = fixed;
            all.add(new Group(best.mark, group.size(), best.x * 16 + 8, best.level, best.z * 16 + 8, top));
        }
        groups = List.copyOf(all);
    }

    private static double highest(ClientLevel level, Square s) {
        int top = s.mark.report().surface.max() + 1;
        if (level.getChunkSource().hasChunk(s.x, s.z)) for (int i = 0; i < 16; i++) top = Math.max(top, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x * 16 + 2 + i % 4 * 4, s.z * 16 + 2 + i / 4 * 4));
        return top + 1.1;
    }

    /** How high its land is: as much of it is higher as is lower, so a tree or a hole doesn't count. Water is land here. */
    private static int ground(ClientLevel level, Square s) {
        if (!level.getChunkSource().hasChunk(s.x, s.z)) return Double.isNaN(s.level) ? (int) Math.round(s.mark.report().surface.mean()) + 1 : s.land;
        int[] all = new int[64];
        for (int i = 0; i < 64; i++) all[i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x * 16 + 1 + i % 8 * 2, s.z * 16 + 1 + i / 8 * 2);
        java.util.Arrays.sort(all);
        return s.land = all[32];
    }

    /** @param through how much of the colour still shows where blocks are in front, 0 to 1 */
    void draw(WorldCanvas c, int color, float through) {
        enter(UnityClient.mc().level);
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        for (Square s : squares.values()) s.shown = Math.max(0, Math.min(1, s.shown + (s.wanted ? dt : -dt) / 0.25f));
        squares.values().removeIf(s -> !s.wanted && s.shown <= 0);
        // The land fades into the fog at the end of the view, and so do they.
        double end = UnityClient.mc().options.getEffectiveRenderDistance() * 16;
        var eye = UnityClient.mc().gameRenderer.getMainCamera().position();
        var focus = unity.modules.render.FocusView.current();
        for (int pass = through > 0 ? 0 : 1; pass < 2; pass++) {
            c.throughWalls(pass == 0);
            // Both passes together never add up to more than the colour itself.
            float part = pass == 0 ? through : 1 - through;
            if (part <= 0) continue;
            for (Square s : squares.values()) {
                if (Double.isNaN(s.level)) continue;
                double off = Math.hypot(s.x * 16 + 8 - eye.x, s.z * 16 + 8 - eye.z);
                if (off > end) continue;
                float strength = focus.square(s.x*16+8-eye.x, s.level-eye.y, s.z*16+8-eye.z);
                int own = Theme.fade(color, strength * s.shown * part * (float) Math.min(1, (end - off) / FADES));
                double x = s.x * 16, z = s.z * 16;
                c.quad(x, s.level, z, own, x + 16, s.level, z, own, x + 16, s.level, z + 16, own, x, s.level, z + 16, own);
            }
        }
    }
}

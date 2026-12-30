package unity.players;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * How much health somebody has, as far as the server tells. Many servers send the same made-up number for everybody.
 * Some of those still show the real one below the names or in the tab list, so that one counts first. Where there's none
 * either, {@link Wounds} works it out from the hits.
 */
public final class Vital {
    /**
     * @param points health in points, two to a heart, and NaN when there's no telling
     * @param guess worked out from what was seen, because the server keeps it to itself
     */
    public record Reading(float points, float most, float gold, boolean guess) {
        public Reading(float points, float most, float gold) {
            this(points, most, gold, false);
        }

        /** In whole points, golden hearts included, with a "~" when it's worked out. */
        public String text() {
            return known() ? (guess ? "~" : "") + Math.max(1, Math.round(points + gold)) : "?";
        }

        public boolean known() {
            return !Float.isNaN(points);
        }

        public float share() {
            return known() ? Math.clamp(points / most, 0, 1) : 1;
        }
    }

    /** What was seen of one player's number so far. */
    static final class Track {
        private float first = Float.NaN;
        private boolean moved;
        private int hurts, before, silent;

        /** Whether the number is made up. */
        boolean look(float points, int hurtTime) {
            if (Float.isNaN(first)) first = points;
            else if (points != first) moved = true;
            // The game shows every hit as a flash that counts down.
            if (hurtTime > before) hurts++;
            before = hurtTime;
            if (Float.isNaN(points) || points <= 0) return true;
            // Nobody stays on half a heart, and nobody is hit again and again without losing any.
            return silent >= 2 || !moved && (first <= 1 || hurts >= 3 || silent > 0);
        }

        /** After a hit that must have hurt: whether the number has changed. */
        void answer(boolean changed) {
            silent = changed ? 0 : silent + 1;
        }
    }

    private static final Map<Player, Track> TRACKS = new WeakHashMap<>();

    private Vital() {}

    /** Call it for everybody who's drawn, on every frame. */
    public static Reading of(Player p) {
        float points = p.getHealth(), most = Math.max(1, p.getMaxHealth()), gold = Math.max(0, p.getAbsorptionAmount());
        boolean made = TRACKS.computeIfAbsent(p, k -> new Track()).look(points, p.hurtTime);
        if (!made) return new Reading(points, most, gold);
        float shown = listed(p);
        if (!Float.isNaN(shown)) return new Reading(shown, shown > most ? Math.max(100, shown) : most, 0);
        return new Reading(Wounds.get().points(p), most, Wounds.get().gold(p), true);
    }

    /** Whether the number moved after a hit. One that doesn't is made up. */
    static void answer(Player p, boolean changed) {
        TRACKS.computeIfAbsent(p, k -> new Track()).answer(changed);
    }

    /** Whether they're there and not falling over. A made-up number says nothing about that. */
    public static boolean alive(Player p) {
        return !p.isRemoved() && p.deathTime == 0;
    }

    /** The number the server writes below their name or beside it in the tab list, or NaN. */
    private static float listed(Player p) {
        Scoreboard board = p.level().getScoreboard();
        for (DisplaySlot slot : new DisplaySlot[] {DisplaySlot.BELOW_NAME, DisplaySlot.LIST}) {
            Objective o = board.getDisplayObjective(slot);
            if (o == null || o.getRenderType() != ObjectiveCriteria.RenderType.HEARTS && !health(o.getDisplayName().getString())) continue;
            ReadOnlyScoreInfo score = board.getPlayerScoreInfo(p, o);
            if (score != null && score.value() > 0) return score.value();
        }
        return Float.NaN;
    }

    static boolean health(String title) {
        String t = title.toLowerCase(java.util.Locale.ROOT).strip();
        return t.contains("\u2764") || t.contains("\u2665") || t.contains("health") || t.contains("heart") || t.matches("(.*[^a-z])?hp([^a-z].*)?");
    }
}

package unity.world.underground;

import java.util.List;

/**
 * What can be said about players in one part of the world.
 *
 * @param confidence 0 to 1: how sure the {@link Level} is right at this moment
 * @param summary    one plain sentence
 * @param reasons    everything it rests on, strongest first
 */
public record Verdict(Level level, float confidence, String summary, List<Reason> reasons) {
    /** Kept strictly apart: only the first two say that somebody is there now. */
    public enum Level {
        CONFIRMED("Confirmed player", "The server is sending this player to you right now", 0xFF3DD68C),
        AUTHORIZED("Server feed", "A server you run reported this player here within the last half minute", 0xFFB49CFF),
        POSSIBLE("Possible activity", "Something here may come from a player. Nobody has been seen doing it", 0xFFF5B83D),
        HISTORICAL("Seen here before", "A player was here earlier. That doesn't mean they still are", 0xFF45B6FF),
        INSUFFICIENT("Not enough information", "Nothing points to a player. That doesn't show the place is empty", 0xFF6B7A92);

        public final String label, meaning;
        public final int color;

        Level(String label, String meaning, int color) {
            this.label = label;
            this.meaning = meaning;
            this.color = color;
        }
    }

    /**
     * @param time     when it was noticed, or 0 for something that simply is so
     * @param strength how much it adds, 0 to 1; 0 for a remark
     */
    public record Reason(String title, String detail, long time, float strength, int color) {}
}

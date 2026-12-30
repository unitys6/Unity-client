package unity.world.underground;

import java.util.ArrayList;
import java.util.List;
import unity.world.analysis.Masking;

/**
 * What this server lets you see below the ground, going by the chunks and players it has sent so far. Says why
 * nothing turns up when nothing can.
 *
 * @param ground   about the blocks
 * @param reach    about how far chunks come
 * @param players  about how far players are shown
 * @param limited  whether a good part of the ground is held back or swapped
 */
public record ServerView(Line ground, Line reach, Line players, boolean limited) {
    public record Line(String title, String detail, int color) {}

    /** A chunk that was looked at: how many chunks away it is, and what was held back in it. */
    public record Chunk(int distance, Masking.Summary masked) {}

    /** Shown when the whole area is different from the last visit. */
    public static final Line REMADE = new Line("Not the world you saw last time", "Most of this area is different from your last visit. That's a world that was reset, another world behind the same address, or a server that hides its ground differently now, so it doesn't count as anybody's doing.", Availability.PENDING.color);

    /** Fewer chunks than this don't say anything about the server. */
    public static final int ENOUGH = 20;

    /**
     * @param looked every loaded chunk that was looked at
     * @param loaded how many are loaded
     * @param reach  chunks from you to the furthest loaded one
     * @param seen   the furthest a player was from you while the server showed them, in blocks, or 0
     */
    public static ServerView of(List<Chunk> looked, int loaded, int reach, double seen) {
        Line out = new Line("Chunks reach " + reach + " around you", loaded + " received, " + looked.size() + " looked at. Nothing further away has been sent, so nothing is known about it.", Availability.BLOCKS.color);
        Line players = seen > 0 ? new Line("Players shown up to " + Math.round(seen) + " m away", "That's the furthest so far. Servers don't send the position of anyone beyond their tracking range.", Availability.BLOCKS.color)
            : new Line("No other player shown yet", "Servers only send players within their tracking range, and some leave out the ones behind walls. Without that there's no position to read.", Availability.PENDING.color);
        if (looked.size() < ENOUGH) return new ServerView(new Line("Too early to say", "Too few chunks have been looked at yet.", Availability.PENDING.color), out, players, false);

        List<Chunk> held = looked.stream().filter(c -> c.masked.filler() != Masking.Filler.NONE).toList();
        if (held.size() * 2 >= looked.size()) {
            int top = middle(held.stream().map(c -> c.masked.top()).toList());
            boolean air = held.stream().filter(c -> c.masked.filler() == Masking.Filler.AIR).count() * 2 > held.size();
            // Whether it's only hidden from afar.
            int nearest = held.stream().mapToInt(Chunk::distance).min().orElse(0);
            String detail = "The server sends " + (air ? "air" : "plain rock") + " in place of the real ground, in " + held.size() + " of " + looked.size() + " chunks. ";
            detail += nearest > 0 ? "Closer than " + nearest + (nearest == 1 ? " chunk" : " chunks") + " to you it's real, and searched as soon as it arrives." : "What's really there never reaches you, so nothing can find it. Only clues like light and sounds can.";
            return new ServerView(new Line("Ground hidden up to y " + top, detail, Availability.BLANK.color), out, players, true);
        }
        List<Chunk> faked = looked.stream().filter(c -> c.masked.faked() > 0).toList();
        if (faked.size() * 2 >= looked.size()) {
            int top = middle(faked.stream().map(c -> c.masked.minY() + c.masked.faked() - 1).toList());
            return new ServerView(new Line("Buried blocks swapped up to y " + top, "Ores can't be trusted here. Caves, tunnels, rooms and everything that touches them are real, and searched as always.", Availability.SWAPPED.color), out, players, true);
        }
        List<Chunk> covered = looked.stream().filter(c -> c.masked.cover() > 0).toList();
        if (covered.size() * 2 >= looked.size()) {
            int top = middle(covered.stream().map(c -> c.masked.minY() + c.masked.cover() - 1).toList());
            return new ServerView(new Line("Only shapes sent up to y " + top, "The server sends the same rock for every block, water and chests included, but leaves the air as it is. Caves, tunnels and rooms are searched by their shape. What's in them never reaches you.", Availability.COVERED.color), out, players, true);
        }
        if (looked.stream().filter(c -> c.masked.bare()).count() * 2 >= looked.size()) {
            return new ServerView(new Line("Buried ores left out", "Ores are only sent where they touch a cave or a tunnel. Everything else is real, and searched as always.", Availability.SWAPPED.color), out, players, false);
        }
        return new ServerView(new Line("The real ground is sent", "Nothing seems to be held back in the chunks you've received.", Availability.BLOCKS.color), out, players, false);
    }

    private static int middle(List<Integer> values) {
        List<Integer> sorted = new ArrayList<>(values);
        sorted.sort(null);
        return sorted.get(sorted.size() / 2);
    }
}

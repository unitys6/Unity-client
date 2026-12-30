package unity.world.predictions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import unity.players.PlayerRecord;

/** Finds places a player was seen at again and again. */
final class Haunts {
    /**
     * @param visits separate times they were seen there
     * @param millis time between sightings there, at most ten minutes for each
     */
    record Haunt(double x, double y, double z, double radius, int visits, long millis, long last, String dimension) {}

    private static final double REACH = 48;
    /** Longer apart than this, two sightings are two visits. */
    private static final long APART = 5 * 60_000;

    private Haunts() {}

    static List<Haunt> of(Collection<PlayerRecord.Point> trail) {
        List<PlayerRecord.Point> left = new ArrayList<>(trail);
        List<Haunt> out = new ArrayList<>();
        while (left.size() >= 3 && out.size() < 3) {
            // The point with the most others around it.
            PlayerRecord.Point middle = null;
            int most = 0;
            for (PlayerRecord.Point p : left) {
                int near = 0;
                for (PlayerRecord.Point o : left) if (near(p, o)) near++;
                if (near > most) {
                    most = near;
                    middle = p;
                }
            }
            PlayerRecord.Point centre = middle;
            List<PlayerRecord.Point> here = left.stream().filter(o -> near(centre, o)).toList();
            left.removeAll(here);
            Haunt h = haunt(here);
            if (h.visits >= 3 || h.visits == 2 && h.millis > 10 * 60_000 || h.millis > 20 * 60_000) out.add(h);
        }
        return out;
    }

    private static boolean near(PlayerRecord.Point a, PlayerRecord.Point b) {
        return a.dimension().equals(b.dimension()) && Math.abs(a.x() - b.x()) < REACH && Math.abs(a.z() - b.z()) < REACH;
    }

    private static Haunt haunt(List<PlayerRecord.Point> here) {
        double x = 0, y = 0, z = 0, sum = 0;
        long millis = 0;
        int visits = 1;
        for (int i = 0; i < here.size(); i++) {
            PlayerRecord.Point p = here.get(i);
            long until = i + 1 < here.size() ? here.get(i + 1).time() - p.time() : 0;
            if (until > APART) visits++;
            long stayed = until > APART * 2 ? 0 : until;
            millis += stayed;
            double weight = 1 + stayed / 5000.0;
            x += p.x() * weight;
            y += p.y() * weight;
            z += p.z() * weight;
            sum += weight;
        }
        x /= sum;
        y /= sum;
        z /= sum;
        double spread = 0;
        for (PlayerRecord.Point p : here) spread += (p.x() - x) * (p.x() - x) + (p.z() - z) * (p.z() - z);
        return new Haunt(x, y, z, 8 + 1.27 * Math.sqrt(spread / here.size()), visits, millis, here.getLast().time(), here.getFirst().dimension());
    }
}

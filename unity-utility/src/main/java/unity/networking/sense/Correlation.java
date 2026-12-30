package unity.networking.sense;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import unity.UnityClient;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.utils.Format;
import unity.world.analysis.ChunkReport;
import unity.world.growth.Exposure;
import unity.world.predictions.Prediction;
import unity.world.underground.Clue;
import unity.world.underground.Verdict;

/**
 * Everything known about one chunk, side by side. What the server sent is kept apart from what Unity makes of
 * it, and both from what a server you run reports. Made on the client thread, for the chunk being looked at.
 */
public record Correlation(int x, int z, ChunkTraffic.Entry traffic, List<Line> sent, List<Line> feed, List<Line> guessed) {
    /**
     * @param time  when it was so, or 0 when it simply is
     * @param color marks what kind of thing it is
     */
    public record Line(String icon, String title, String detail, long time, int color) {}

    public static Correlation of(int x, int z) {
        var client = UnityClient.get();
        ChunkTraffic.Entry traffic = client.packets.traffic.get(x, z);
        List<Line> sent = new ArrayList<>(), feed = new ArrayList<>(), guessed = new ArrayList<>();
        availability(traffic, client.underground.loaded(x, z), sent);
        entities(x, z, traffic, sent);
        players(x, z, sent, feed);
        ChunkReport report = client.world.report(x, z);
        changes(traffic, report, sent);
        guesses(x, z, report, guessed);
        return new Correlation(x, z, traffic, sent, feed, guessed);
    }

    private static void availability(ChunkTraffic.Entry t, boolean here, List<Line> out) {
        int terrain = PacketKind.Group.TERRAIN.color;
        int times = t == null ? 0 : t.spans.size();
        if (here) out.add(new Line("box", "Loaded", times == 0 ? "Since before PacketSense was on" : "For " + Format.duration(System.currentTimeMillis() - t.spans.getLast().from()) + (times > 1 ? ", " + times + " times this session" : ""), 0, terrain));
        else if (times > 0) out.add(new Line("square-dashed", "Not loaded", "Was here " + (times == 1 ? "once" : times + " times") + " this session. What happens there now isn't sent", t.spans.getLast().to(), 0xFF7C8AA3));
        else out.add(new Line("square-dashed", "Never received", "The server hasn't sent this chunk since PacketSense was turned on, so nothing is known about it", 0, 0xFF7C8AA3));
    }

    private static void entities(int x, int z, ChunkTraffic.Entry t, List<Line> out) {
        var level = UnityClient.mc().level;
        if (level == null) return;
        Map<String, Integer> kinds = new HashMap<>();
        int n = 0;
        for (Entity e : level.entitiesForRendering()) {
            if (e.chunkPosition().x != x || e.chunkPosition().z != z || e instanceof Player) continue;
            kinds.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().replace('_', ' '), 1, Integer::sum);
            n++;
        }
        if (n > 0) out.add(new Line("paw-print", n == 1 ? "One entity here" : n + " entities here", list(kinds), 0, PacketKind.Group.ENTITIES.color));
        if (t != null && t.count(PacketKind.SPAWN) + t.count(PacketKind.REMOVE) > 0) out.add(new Line("circle-plus", t.count(PacketKind.SPAWN) + " appeared, " + t.count(PacketKind.REMOVE) + " removed", "This session, in this chunk", 0, PacketKind.Group.ENTITIES.color));
    }

    private static String list(Map<String, Integer> kinds) {
        List<String> parts = kinds.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())).limit(4).map(e -> e.getValue() + " " + e.getKey()).toList();
        return String.join(", ", parts) + (kinds.size() > 4 ? " and more" : "");
    }

    private static void players(int x, int z, List<Line> sent, List<Line> feed) {
        var client = UnityClient.get();
        String here = client.session.dimension();
        for (PlayerRecord r : client.players.all()) {
            Source source = client.players.source(r);
            if (source == Source.DIAGNOSTIC) {
                PlayerRecord.Point p = r.position(source, System.currentTimeMillis());
                if (inside(p, x, z, here)) feed.add(new Line("radio-tower", r.name + " is here", "Reported by your server at " + Format.coords(p.x(), p.y(), p.z()), p.time(), Source.DIAGNOSTIC.color));
            }
            if (source == Source.DIRECT && inside(r.last(), x, z, here)) {
                sent.add(new Line("user", r.name + " is here", "In view, at " + Format.coords(r.last().x(), r.last().y(), r.last().z()), 0, Source.DIRECT.color));
                continue;
            }
            PlayerRecord.Point latest = null;
            int points = 0;
            for (PlayerRecord.Point p : r.trail()) {
                if (!inside(p, x, z, here)) continue;
                latest = p;
                points++;
            }
            if (inside(r.last(), x, z, here)) latest = r.last();
            if (latest != null) sent.add(new Line("history", r.name + " was here", (points > 1 ? points + " points of their trail, last at " : "Seen at ") + Format.coords(latest.x(), latest.y(), latest.z()), latest.time(), Source.HISTORICAL.color));
        }
    }

    private static boolean inside(PlayerRecord.Point p, int x, int z, String here) {
        return p != null && p.dimension().equals(here) && (int) Math.floor(p.x()) >> 4 == x && (int) Math.floor(p.z()) >> 4 == z;
    }

    private static void changes(ChunkTraffic.Entry t, ChunkReport report, List<Line> out) {
        int terrain = PacketKind.Group.TERRAIN.color;
        if (t != null) for (int i = t.bursts.size() - 1; i >= Math.max(0, t.bursts.size() - 6); i--) {
            ChunkTraffic.Burst b = t.bursts.get(i);
            out.add(new Line("blocks", (b.changes == 1 ? "One block changed" : b.changes + " blocks changed") + switch (b.who) {
                case YOU -> ", next to what you did";
                case SEEN -> ", " + b.name + " " + Format.distance(b.distance) + " away";
                case NOBODY -> ", nobody in view near it";
            }, b.blocks() + (b.to - b.from >= 2000 ? ", over " + Format.duration(b.to - b.from) : ""), b.to, b.who == ChunkTraffic.Who.NOBODY ? 0xFFF5B83D : terrain));
        }
        if (t != null && t.natural > 0) out.add(new Line("leaf", t.natural + (t.natural == 1 ? " block" : " blocks") + " changed by nature", "Plants, water, falling sand and the like", 0, 0xFF7C8AA3));
        if (report != null && report.changes != null && report.changes.total() > 0) {
            out.add(new Line("history", report.changes.total() + (report.changes.total() == 1 ? " block" : " blocks") + " changed while you were away", report.changes.placed() + " placed, " + report.changes.removed() + " removed, " + report.changes.replaced() + " replaced since " + Format.ago(report.changes.since()), report.time, terrain));
        }
    }

    private static void guesses(int x, int z, ChunkReport report, List<Line> out) {
        var client = UnityClient.get();
        if (client.underground.active() && UnityClient.mc().level != null) {
            Verdict v = client.underground.judge(x, z, UnityClient.mc().level.getMinY(), UnityClient.mc().level.getMaxY());
            if (v.level() == Verdict.Level.POSSIBLE) out.add(new Line("radar", v.level().label + ", " + Math.round(v.confidence() * 100) + "% sure", v.summary(), 0, v.level().color));
            List<Clue> clues = client.underground.clues(x, z);
            if (!clues.isEmpty()) {
                Clue best = clues.stream().max(Comparator.comparingDouble(c -> c.strength(System.currentTimeMillis()))).orElseThrow();
                out.add(new Line(best.kind().icon, clues.size() == 1 ? best.kind().label : clues.size() + " clues, strongest: " + best.kind().label.toLowerCase(java.util.Locale.ROOT), best.detail(), best.time(), best.kind().color));
            }
        }
        String here = client.session.dimension();
        for (Prediction p : client.predictions.all()) {
            // Nearest point of the chunk to the middle of the circle.
            double dx = p.x() - Math.max(x * 16, Math.min(x * 16 + 16, p.x())), dz = p.z() - Math.max(z * 16, Math.min(z * 16 + 16, p.z()));
            if (p.dimension().equals(here) && dx * dx + dz * dz <= p.radius() * p.radius()) out.add(new Line(p.kind().icon, p.title(), p.words() + ". " + p.summary(), p.time(), p.kind().color));
        }
        if (report == null) return;
        Exposure e = report.exposure;
        if (e != null && e.atLeast() >= 900) out.add(new Line("clock", "Kept loaded for " + Exposure.words(e.atLeast()) + " or more", "Going by " + e.plants() + " plants and crystals that grew. Not when, or by whom", 0, 0xFF3DD68C));
        out.add(new Line("scan-search", report.classification.label + ", score " + report.score, report.evidence.isEmpty() ? "Sus Chunk found nothing out of the ordinary" : report.evidence.getFirst().title(), report.time, report.classification.color));
    }
}

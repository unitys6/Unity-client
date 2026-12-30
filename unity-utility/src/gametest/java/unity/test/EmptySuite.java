package unity.test;

import static unity.test.Driver.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.modules.render.BaseBlocks;
import unity.modules.world.ChunkSleuth;
import unity.modules.world.HoleEsp;
import unity.world.analysis.ChunkReport;
import unity.world.predictions.SusChunks;

/**
 * Bases with nobody home: every sign somebody can leave behind, each alone in its chunk, built before the chunk is ever
 * sent. Which ones show, and that the land around them doesn't.
 */
@SuppressWarnings("UnstableApiUsage")
final class EmptySuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");

    private EmptySuite() {}

    /** Commands with X, Z for the chunk's corner, as "X+3". */
    private static final Map<String, List<String>> GROWN = new LinkedHashMap<>(), BUILT = new LinkedHashMap<>();

    static {
        GROWN.put("full bee nest", List.of("fill X+4 140 Z+4 X+4 146 Z+4 oak_log", "setblock X+4 143 Z+5 bee_nest[honey_level=5,facing=south]"));
        List<String> kelp = new ArrayList<>(List.of("fill X+1 47 Z+1 X+14 62 Z+14 stone hollow", "fill X+2 48 Z+2 X+13 62 Z+13 water"));
        for (int i = 0; i < 16; i++) {
            String at = "X+" + (3 + i % 4 * 3) + " Y Z+" + (3 + i / 4 * 3);
            kelp.add("fill " + at.replace("Y", "48") + " " + at.replace("Y", "60") + " kelp_plant");
            kelp.add("setblock " + at.replace("Y", "61") + " kelp[age=25]");
        }
        GROWN.put("kelp that's done growing", kelp);
        GROWN.put("vine 35 long", List.of("setblock X+6 160 Z+7 jungle_log", "fill X+6 126 Z+6 X+6 160 Z+6 vine[south=true]"));
        List<String> geode = new ArrayList<>(List.of("fill X+4 -24 Z+4 X+12 -16 Z+12 smooth_basalt", "fill X+5 -23 Z+5 X+11 -17 Z+11 air", "setblock X+8 -20 Z+8 budding_amethyst"));
        for (String side : List.of("X+9 -20 Z+8 east", "X+7 -20 Z+8 west", "X+8 -20 Z+9 south", "X+8 -20 Z+7 north", "X+8 -19 Z+8 up", "X+8 -21 Z+8 down")) {
            int cut = side.lastIndexOf(' ');
            geode.add("setblock " + side.substring(0, cut) + " amethyst_cluster[facing=" + side.substring(cut + 1) + "]");
        }
        GROWN.put("full-grown amethyst", geode);

        BUILT.put("4 chests", List.of("fill X+3 -30 Z+3 X+9 -27 Z+9 air", "setblock X+4 -30 Z+4 chest", "setblock X+4 -30 Z+6 chest", "setblock X+6 -30 Z+4 chest", "setblock X+6 -30 Z+6 chest"));
        BUILT.put("a barrel and a shulker box", List.of("setblock X+4 -30 Z+4 barrel", "setblock X+6 -30 Z+6 shulker_box"));
        BUILT.put("pistons and redstone", List.of("fill X+3 -30 Z+3 X+9 -27 Z+9 air", "fill X+4 -30 Z+4 X+7 -30 Z+4 sticky_piston[facing=up]", "fill X+4 -30 Z+6 X+8 -30 Z+6 redstone_wire", "setblock X+8 -30 Z+4 observer"));
        BUILT.put("cobbled deepslate", List.of("fill X+4 -30 Z+4 X+6 -29 Z+5 cobbled_deepslate"));
        BUILT.put("torches only", List.of("fill X+3 -30 Z+3 X+9 -27 Z+9 air", "setblock X+4 -30 Z+4 torch", "setblock X+8 -30 Z+8 torch"));
        BUILT.put("shaft down to deepslate", List.of("fill X+5 -40 Z+5 X+5 100 Z+5 air"));
        BUILT.put("shaft filled with cobble", List.of("fill X+5 -40 Z+5 X+5 40 Z+5 cobblestone"));
        BUILT.put("empty dug-out room", List.of("fill X+3 -34 Z+3 X+9 -31 Z+9 air"));
        BUILT.put("empty tunnel", List.of("fill X+0 -45 Z+7 X+15 -44 Z+7 air"));
        BUILT.put("farm", List.of("fill X+3 -30 Z+3 X+11 -26 Z+11 air", "fill X+3 -31 Z+3 X+11 -31 Z+11 farmland[moisture=7]", "setblock X+7 -31 Z+7 water", "fill X+3 -30 Z+3 X+11 -30 Z+6 carrots[age=7]", "setblock X+7 -26 Z+7 glowstone"));
        BUILT.put("rails", List.of("fill X+0 -50 Z+8 X+15 -48 Z+8 air", "fill X+0 -51 Z+8 X+15 -51 Z+8 deepslate", "fill X+0 -50 Z+8 X+15 -50 Z+8 powered_rail[shape=east_west]"));
        BUILT.put("bed", List.of("fill X+3 -30 Z+3 X+7 -28 Z+7 air", "setblock X+4 -30 Z+4 red_bed[part=foot,facing=east]", "setblock X+5 -30 Z+4 red_bed[part=head,facing=east]"));
    }

    private static void build(TestSingleplayerContext world, int cx, int cz, List<String> commands) {
        for (String c : commands) {
            StringBuilder out = new StringBuilder();
            for (String word : c.split(" ")) {
                String w = word;
                if (word.matches("[XZ]\\+\\d+")) w = "" + ((word.charAt(0) == 'X' ? cx : cz) * 16 + Integer.parseInt(word.substring(2)));
                out.append(out.isEmpty() ? "" : " ").append(w);
            }
            world.getServer().runCommand(out.toString());
        }
    }

    /** Goes there and waits until all of it was looked at. */
    private static void visit(Driver d, TestSingleplayerContext world, int cx, int cz) {
        world.getServer().runCommand("tp Player0 " + (cx * 16 + 8) + " 170 " + (cz * 16 - 60) + " 0 50");
        d.until("the land there", 1200, () -> unity().world.report(cx, cz) != null);
        d.until("every chunk to be looked at", 2400, () -> unity().world.waiting() == 0);
        d.game.waitTicks(60);
    }

    private static List<SusChunks.Mark> red(Driver d) {
        return d.ask(() -> unity().world.reports().stream().map(r -> unity().modules.get(ChunkSleuth.class).mark(r)).filter(java.util.Objects::nonNull).toList());
    }

    private static String about(Driver d, int cx, int cz) {
        return d.ask(() -> {
            ChunkReport r = unity().world.report(cx, cz);
            long holes = unity().modules.get(HoleEsp.class).found().stream().filter(f -> f.x0() >> 4 == cx && f.z0() >> 4 == cz).count();
            return "score " + r.score + " " + r.evidence.stream().map(e -> e.kind() + " \"" + e.title() + "\" " + Math.round(100 * e.weight() * e.confidence())).toList() + ", " + r.spots.size() + " spots, " + holes + " holes, grew " + Math.round(r.exposure.atLeast(java.util.EnumSet.allOf(unity.world.growth.Plant.class))) + " s";
        });
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            var server = world.getServer();
            for (String c : List.of("gamerule spawn_mobs false", "gamerule random_tick_speed 0", "time set noon", "gamemode spectator Player0")) server.runCommand(c);
            List<String> missed = new ArrayList<>(), wrong = new ArrayList<>();
            d.check("empty: what grew while somebody stayed there", () -> {
                int n = 0;
                for (var e : GROWN.entrySet()) {
                    // Far enough apart that nobody could have stayed at two of them.
                    int cx = 130 + 100 * n++, cz = 130;
                    server.runCommand("forceload add " + cx * 16 + " " + cz * 16);
                    d.game.waitTicks(60);
                    build(world, cx, cz, e.getValue());
                    visit(d, world, cx, cz);
                    judge(d, e.getKey(), cx, cz, red(d), missed);
                    for (SusChunks.Mark m : red(d)) if (Math.max(Math.abs(m.report().x - cx), Math.abs(m.report().z - cz)) > 1) wrong.add(m.report().x + " " + m.report().z + " " + m.words());
                    d.shot("empty-" + e.getKey().replaceAll("[^a-z0-9]+", "-"));
                }
            });
            d.check("empty: what somebody built", () -> {
                int cx = 60, cz = 60;
                server.runCommand("forceload add " + cx * 16 + " " + cz * 16 + " " + (cx * 16 + 127) + " " + (cz * 16 + 95));
                d.game.waitTicks(100);
                Map<String, int[]> where = new LinkedHashMap<>();
                int n = 0;
                for (var e : BUILT.entrySet()) {
                    int[] at = {cx + n % 4 * 2, cz + n / 4 * 2};
                    where.put(e.getKey(), at);
                    build(world, at[0], at[1], e.getValue());
                    n++;
                }
                visit(d, world, cx + 3, cz + 3);
                List<SusChunks.Mark> red = red(d);
                where.forEach((name, at) -> judge(d, name, at[0], at[1], red, missed));
                for (SusChunks.Mark m : red) if (where.values().stream().noneMatch(a -> a[0] == m.report().x && a[1] == m.report().z)) wrong.add(m.report().x + " " + m.report().z + " " + m.words());
                LOG.info("RESULT base blocks: {}", d.ask(() -> unity().modules.get(BaseBlocks.class).status()));
                d.shot("empty-built");
            });
            d.check("empty: land nobody has touched stays clean", () -> {
                int looked = 0;
                List<String> marked = new ArrayList<>();
                for (int[] at : new int[][] {{-300, 200}, {-420, -260}, {260, -380}, {520, 340}}) {
                    visit(d, world, at[0], at[1]);
                    looked += d.ask(() -> (int) unity().world.reports().stream().filter(r -> Math.abs(r.x - at[0]) < 40 && Math.abs(r.z - at[1]) < 40).count());
                    for (SusChunks.Mark m : red(d)) if (Math.abs(m.report().x - at[0]) < 40 && Math.abs(m.report().z - at[1]) < 40) marked.add(m.report().x + " " + m.report().z + " " + m.why() + " " + m.sure() + " " + m.words());
                }
                LOG.info("RESULT untouched land: {} of {} chunks red: {}", marked.size(), looked, marked);
                that(marked.size() * 150 <= looked, marked.size() + " of " + looked + " chunks are red: " + marked);
            });
            LOG.info("RESULT empty bases missed: {}, red for nothing: {}", missed, wrong);
        }
    }

    private static void judge(Driver d, String name, int cx, int cz, List<SusChunks.Mark> red, List<String> missed) {
        String why = red.stream().filter(m -> m.report().x == cx && m.report().z == cz).map(m -> m.why() + " " + m.sure() + " \"" + m.words() + "\"").findFirst().orElse(null);
        if (why == null) missed.add(name);
        LOG.info("RESULT {}: {} | {}", name, why == null ? "NOT RED" : "red, " + why, about(d, cx, cz));
    }
}

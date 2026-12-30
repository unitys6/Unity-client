package unity.modules.exploration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.util.Mth;
import unity.players.PlayerIntel;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.world.underground.*;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.*;
import unity.setting.*;
import unity.utils.*;
import unity.world.WorldIntel;
import unity.world.predictions.Prediction;
import unity.world.predictions.PredictionEngine;

@ModuleInfo(id = "deep-scan", name = "DeepScan", category = Category.EXPLORATION, icon = "radar", description = "Keeps track of players you've come across: where, when and which way they were going. Always says what's seen, remembered or guessed.")
public final class DeepScan extends Module {
    private static final List<String> KINDS = java.util.Arrays.stream(Prediction.Kind.values()).map(k -> k.label).toList();
    private final NumberSetting interval = add(new NumberSetting("Update every", "Ticks between looks at who's in view.", 4, 1, 40, 1, " ticks"));
    private final NumberSetting infer = add(new NumberSetting("Estimate for", "After losing sight, estimates where they'd be at the same pace. Always marked as inferred. 0 turns it off.", 10, 0, 60, 1, " s"));
    private final NumberSetting gap = add(new NumberSetting("Trail detail", "Distance between remembered points.", 4, 1, 32, 1, " m"));
    private final BoolSetting alerts = add(new BoolSetting("New player alerts", "Says when somebody comes into view.", true));
    private final BoolSetting farewells = add(new BoolSetting("Leaving alerts", "Says when somebody goes out of view, and which way they went.", true));
    private final MultiSetting sources = add(new MultiSetting("Show in world", "Which kinds of position get a marker.", List.of("Direct", "Inferred", "Diagnostic", "Historical"), Set.of("Direct", "Inferred", "Diagnostic")));
    private final BoolSetting trails = add(new BoolSetting("Trails", "Draws where they've been.", false));
    private final MultiSetting predict = add(new MultiSetting("Predictions", "What to work out from what was seen. Always marked as a guess, with how sure it is and how far off it could be.", KINDS, Set.copyOf(KINDS)));
    private final NumberSetting lowest = add(Setting.when(this::predicts, new NumberSetting("Least certain", "Predictions less sure than this are left out.", 30, 5, 95, 5, "%")));
    private final BoolSetting guesses = add(Setting.when(this::predicts, new BoolSetting("Predictions in world", "A column of light where somebody is expected, and a dashed circle as wide as it could be off.", true)));
    private final BoolSetting guessAlerts = add(Setting.when(this::predicts, new BoolSetting("Prediction alerts", "Says when chunks around you turn out to have been kept loaded for long.", true)));
    private final NumberSetting reach = add(Setting.when(this::predicts, new NumberSetting("Simulation distance", "How far around players this server lets things grow, in chunks. 0 goes by what the server says.", 0, 0, 32, 1, "")));
    private final TextSetting feed = add(new TextSetting("Diagnostic feed", "A JSON file or web address with player positions from a server you run. Leave empty otherwise.", "", 300));
    public final BoolSetting underground = add(new BoolSetting("Underground analysis", "Studies which chunk sections arrived, what's in them, and hints of players the server lets through.", true));
    public final NumberSetting bottom = add(Setting.when(underground::get, new NumberSetting("Lowest height", "Bottom of the range that's judged.", -64, -64, 304, 16, "")));
    public final NumberSetting top = add(Setting.when(underground::get, new NumberSetting("Highest height", "Top of the range that's judged.", 15, -49, 319, 16, "")));
    private final BoolSetting marks = add(Setting.when(underground::get, new BoolSetting("Clues in world", "Boxes where something was noticed underground, fading with age.", true)));
    private final NumberSetting markTime = add(Setting.when(underground::get, new NumberSetting("Keep clues in view for", "They stay on the Underground page after that.", 10, 1, 120, 1, " min")));
    private final BoolSetting natural = add(Setting.when(() -> underground.get() && marks.get(), new BoolSetting("Also mark nature's own", "Hidden chests, vaults and lights that belong to trial chambers, ancient cities and the like. Off leaves only what may be somebody's.", false)));
    private final BoolSetting clueLabels = add(Setting.when(() -> underground.get() && marks.get(), new BoolSetting("Name clues", "Writes what was noticed above each box, and how long ago. The boxes keep their colours either way.", false)));
    private final BoolSetting clueAlerts = add(Setting.when(underground::get, new BoolSetting("Clue alerts", "Says when the server lets through something players do, with nobody in view.", true)));
    /** What's marked in the world, gathered once a second. */
    private List<Clue> marked = List.of(), named = List.of();
    private int clock;
    private long alerted;
    private double alertedBy;
    private final Set<String> explained = new java.util.HashSet<>();

    public DeepScan() {
        add(new ActionSetting("Players", "Everyone you've come across, with notes and colours.", "Open", () -> UnityScreen.open("players")));
        add(Setting.when(underground::get, new ActionSetting("Underground", "Chunk sections, clues and what they add up to.", "Open", () -> UnityScreen.open("underground"))));
        add(Setting.when(this::predicts, new ActionSetting("Prediction list", "Every prediction, what it rests on, and how earlier ones turned out.", "Open", () -> UnityScreen.open("predictions"))));
        add(new ActionSetting("PacketSense", "Everything the server sends, chunk by chunk.", "Open", () -> UnityScreen.open("traffic")));
        on(Events.Tick.class, e -> {
            if (clock % 40 == 0 && underground.get()) explain();
            if (++clock % 20 == 0) {
                marked = underground.get() && marks.get() ? noticed() : List.of();
                named = clueLabels.get() ? standingOut(marked) : List.of();
            }
        });
        on(Events.WorldRender.class, e -> {
            clues(e.canvas());
            if (guesses.get()) guesses(e.canvas());
            long now = System.currentTimeMillis();
            String here = UnityClient.get().session.dimension();
            for (PlayerRecord r : UnityClient.get().players.all()) {
                Source source = UnityClient.get().players.source(r);
                PlayerRecord.Point p = r.position(source, now);
                if (p == null || !p.dimension().equals(here)) continue;
                int color = r.color != 0 ? r.color : source.color;
                e.canvas().throughWalls(true);
                if (trails.get()) trail(e.canvas(), r, here, color);
                if (!shown(source)) continue;
                if (source == Source.INFERRED) e.canvas().groundRing(p.x(), p.y() + 0.1, p.z(), r.uncertainty(now), 1.5f, Theme.fade(source.color, 0.8f));
                else e.canvas().groundRing(p.x(), p.y() + 0.1, p.z(), 0.8, 2, color);
            }
        });
        on(Events.HudRender.class, e -> {
            long now = System.currentTimeMillis();
            String here = UnityClient.get().session.dimension();
            for (PlayerRecord r : UnityClient.get().players.all()) {
                Source source = UnityClient.get().players.source(r);
                // Somebody in view has a body and a name tag already.
                if (source == Source.DIRECT || !shown(source)) continue;
                PlayerRecord.Point p = r.position(source, now);
                if (p != null && p.dimension().equals(here)) e.labels().add(r, p.x(), p.y() + 2.2, p.z(), r.name, source.label.toLowerCase(java.util.Locale.ROOT) + (source == Source.DIAGNOSTIC ? "" : ", " + Format.ago(p.time())),
                    r.color != 0 ? r.color : source.color, source == Source.INFERRED ? WorldLabels.Mark.RING : WorldLabels.Mark.DOT, 1, 0);
            }
            if (clueLabels.get()) for (Clue c : named) {
                boolean stays = c.kind().halfLife == 0;
                e.labels().add(c, c.x() + 0.5, c.y() + 1.4, c.z() + 0.5, c.kind().label, "y " + c.y() + (stays ? "" : ", " + Format.ago(c.time())), c.kind().color, WorldLabels.Mark.DIAMOND, 0.85f);
            }
            if (guesses.get()) for (Prediction p : UnityClient.get().predictions.all()) {
                if (drawn(p)) e.labels().add(p.id(), p.x(), ground(p) + 3, p.z(), p.title(), (p.note() == null ? "" : p.note() + " \u00b7 ") + p.words(), p.kind().color, WorldLabels.Mark.RING, 1, 1);
            }
        });
    }

    /** Says once per server and dimension when it keeps the ground to itself, so that finding nothing isn't a riddle. */
    private void explain() {
        ServerView view = UnityClient.get().underground.view();
        if (view == null || !view.limited()) return;
        String title = view.ground().title(), key = UnityClient.get().session.place() + "/" + UnityClient.get().session.dimension() + "/" + title.replaceAll(" up to.*", "");
        if (!explained.add(key)) return;
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, title, "See Underground for what that means", view.ground().color(), 0);
        CommandManager.say(title + ". " + view.ground().detail());
    }

    /** Called once every module exists: the tracker asks this module how to run. */
    public void connect(PlayerIntel players, UndergroundIntel intel, WorldIntel world, PredictionEngine engine) {
        world.user(() -> isEnabled() && (underground.get() || predict.has(Prediction.Kind.STAYS.label) || predict.has(Prediction.Kind.BASE.label)));
        engine.tuning(new PredictionEngine.Tuning() {
            @Override
            public boolean wants(Prediction.Kind kind) {
                return isEnabled() && predict.has(kind.label) && (kind != Prediction.Kind.BELOW || underground.get());
            }

            @Override
            public double lowest() {
                return lowest.get() / 100;
            }

            @Override
            public int reach() {
                return reach.i();
            }

            @Override
            public void found(Prediction p) {
                int x = (int) Math.floor(p.x()), z = (int) Math.floor(p.z());
                UnityClient.get().events.post(new Events.Found(Events.Found.Kind.STAYED, "Somebody stayed near here", p.note(), x, 64, z));
                if (!guessAlerts.get()) return;
                UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Somebody stayed near here", "Around " + x + ", " + z + ", " + p.note(), p.kind().color, 0);
                CommandManager.say("Somebody stayed around ", x + " " + z, " for " + p.note() + " (" + p.words() + ")");
            }
        });
        intel.tuning(new UndergroundIntel.Tuning() {
            @Override
            public boolean on() {
                return isEnabled() && underground.get();
            }

            @Override
            public void noticed(Clue clue) {
                if (!on()) return;
                // One message for a burst: digging alone is a clue every second.
                double strength = clue.strength(clue.time());
                // Unless it's clearly stronger than what the last one was about.
                if (clue.kind() == Clue.Kind.ITEM || !clueAlerts.get() || strength < 0.4 || clue.time() - alerted < 20_000 && strength < alertedBy + 0.2) return;
                alertedBy = strength;
                alerted = clue.time();
                UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Possible activity underground", clue.kind().label + " at " + clue.x() + ", " + clue.y() + ", " + clue.z());
            }
        });
        players.tuning(new PlayerIntel.Tuning() {
            @Override
            public boolean on() {
                return isEnabled();
            }

            @Override
            public int intervalTicks() {
                return interval.i();
            }

            @Override
            public double inferSeconds() {
                return infer.get();
            }

            @Override
            public double trailGap() {
                return gap.get();
            }

            @Override
            public boolean alerts(PlayerRecord player) {
                return alerts.get() && !UnityClient.get().modules.get(PlayerDetection.class).isEnabled() || player.alert;
            }

            @Override
            public boolean farewells(PlayerRecord player) {
                return farewells.get() || player.alert;
            }

            @Override
            public String feed() {
                return feed.get().strip();
            }
        });
    }

    /** Whether clues get a box here, so others needn't. */
    public boolean marksClues() {
        return isEnabled() && underground.get() && marks.get();
    }

    private boolean predicts() {
        return !predict.get().isEmpty();
    }

    /** Whether a prediction gets a mark of its own: not when something else in the world shows it already. */
    private static boolean drawn(Prediction p) {
        if (UnityClient.get().predictions.marked(p) || p.kind() == Prediction.Kind.BASE && UnityClient.get().modules.get(unity.modules.world.WorldFinds.class).isEnabled()) return false;
        return Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ()) < 1500;
    }

    /** Its height, or that of the ground there, or yours where nothing is loaded. */
    private static double ground(Prediction p) {
        if (p.heightKnown()) return p.y();
        int x = (int) Math.floor(p.x()), z = (int) Math.floor(p.z());
        return mc.level.getChunkSource().hasChunk(x >> 4, z >> 4) ? mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : mc.player.getY();
    }

    private static void guesses(WorldCanvas c) {
        c.throughWalls(true);
        for (Prediction p : UnityClient.get().predictions.all()) {
            if (!drawn(p)) continue;
            double y = ground(p);
            float strength = 0.35f + 0.65f * (float) p.confidence();
            c.beam(p.x(), y, p.z(), 140, 3, p.kind().color, strength);
            if (p.radius() < 300) c.groundDashes(p.x(), y + 0.15, p.z(), p.radius(), 1.75f, Theme.fade(p.kind().color, strength));
            if (p.kind() == Prediction.Kind.STAYS) c.sheet(Math.floor(p.x() / 16) * 16, y + 0.4, Math.floor(p.z() / 16) * 16, 16, Theme.fade(p.kind().color, 0.28f), Theme.fade(p.kind().color, 0.9f));
        }
    }

    /** Clues near enough to mark: what was noticed lately, and light or block data that has no business where it is. */
    private List<Clue> noticed() {
        var client = UnityClient.get();
        long now = System.currentTimeMillis();
        String here = client.session.dimension();
        List<Clue> out = new ArrayList<>();
        // What changed since the last visit is only known by chunk. A box in the middle of it would point at nothing.
        for (Clue c : client.underground.clues()) if (c.kind() != Clue.Kind.AWAY && c.dimension().equals(here) && now - c.time() < markTime.get() * 60_000) out.add(c);
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = cx - 8; x <= cx + 8; x++) for (int z = cz - 8; z <= cz + 8; z++) {
            var report = client.underground.report(x, z);
            if (report != null) for (Clue c : report.clues()) if ((c.kind() == Clue.Kind.LIGHT || c.kind() == Clue.Kind.HIDDEN) && (natural.get() || c.confidence() > UndergroundAnalyzer.NATURAL)) out.add(c);
        }
        if (client.modules.get(unity.modules.world.SpawnerHighlight.class).marksHidden()) out.removeIf(c -> c.kind() == Clue.Kind.HIDDEN && c.detail().contains("spawner"));
        out.removeIf(c -> mc.player.distanceToSqr(c.x(), c.y(), c.z()) > 200 * 200);
        out.sort(Comparator.comparingDouble(c -> mc.player.distanceToSqr(c.x(), c.y(), c.z())));
        return out.size() > 80 ? List.copyOf(out.subList(0, 80)) : out;
    }

    /** One name for a cluster of clues: the strongest of those within a few blocks. */
    private static List<Clue> standingOut(List<Clue> all) {
        long now = System.currentTimeMillis();
        List<Clue> out = new ArrayList<>(), strongest = new ArrayList<>(all);
        strongest.sort(Comparator.comparingDouble((Clue c) -> -c.strength(now)).thenComparingInt(Clue::x).thenComparingInt(Clue::y).thenComparingInt(Clue::z));
        for (Clue c : strongest) {
            if (out.stream().noneMatch(o -> Math.abs(o.x() - c.x()) <= 6 && Math.abs(o.y() - c.y()) <= 6 && Math.abs(o.z() - c.z()) <= 6)) out.add(c);
        }
        return out;
    }

    private void clues(WorldCanvas c) {
        long now = System.currentTimeMillis();
        c.throughWalls(true);
        for (Clue clue : marked) {
            float age = clue.kind().halfLife == 0 ? 0 : Math.min(1, (now - clue.time()) / (markTime.f() * 60_000));
            var box = new net.minecraft.world.phys.AABB(clue.x(), clue.y(), clue.z(), clue.x() + 1, clue.y() + 1, clue.z() + 1).inflate(0.02);
            c.fill(box, clue.kind().faded(0.25f * (1 - age)), clue.kind().faded(0.1f * (1 - age)));
            c.corners(box, 0.35f, 1.75f, clue.kind().faded(1 - 0.8f * age));
        }
    }

    /** The chosen heights, kept inside the world. The whole world when they don't meet it at all. */
    public int[] range(int minY, int maxY) {
        int low = Math.max(minY, Math.min(bottom.i(), top.i())), high = Math.min(maxY, Math.max(bottom.i(), top.i()));
        return low > high ? new int[] {minY, maxY} : new int[] {low, high};
    }

    private boolean shown(Source source) {
        return sources.has(source.label);
    }

    private void trail(WorldCanvas c, PlayerRecord r, String here, int color) {
        PlayerRecord.Point last = null;
        int i = 0, n = r.trail().size();
        for (PlayerRecord.Point p : r.trail()) {
            boolean joined = last != null && p.dimension().equals(here) && last.dimension().equals(here) && Math.hypot(p.x() - last.x(), p.z() - last.z()) < gap.get() * 6 + 16;
            if (joined) c.line(last.x(), last.y() + 0.1, last.z(), p.x(), p.y() + 0.1, p.z(), 1.5f, Theme.fade(color, 0.2f + 0.8f * i / n));
            last = p;
            i++;
        }
    }

    /** "240 m NE" from the player to a point in the same dimension, or the name of the other dimension. */
    public static String where(PlayerRecord.Point p) {
        if (p == null || mc.player == null) return "Never seen";
        if (!p.dimension().equals(UnityClient.get().session.dimension())) return "In " + unity.core.Session.dimensionName(p.dimension());
        double dx = p.x() - mc.player.getX(), dz = p.z() - mc.player.getZ();
        String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(dz, dx)) - 90);
        return Format.distance(Math.sqrt(dx * dx + dz * dz)) + " " + names[Math.floorMod(Math.round(yaw / 45), 8)];
    }

    @Override
    public String status() {
        long n = UnityClient.get().players.all().stream().filter(PlayerRecord::direct).count();
        return n == 0 ? null : n + " in view";
    }
}

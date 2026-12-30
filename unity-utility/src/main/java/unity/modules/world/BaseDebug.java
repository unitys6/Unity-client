package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.util.Util;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.modules.render.BaseBlocks;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.utils.BaseReport;
import unity.world.NotBases;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Site;
import unity.world.bases.BaseGroups;
import unity.world.underground.Clue;

/**
 * Why a place was marked: every single sign with what it's worth, where it is, and what speaks against it. A key writes
 * all of it to a file, another says for good that it isn't a base.
 */
@ModuleInfo(id = "base-debug", name = "Base Debug", category = Category.WORLD, icon = "bug", since = "2.2", description = "Look at a marked place and see why it was marked: each sign with its points, what stands nearby, what's hidden. One key saves it all to a file, another says it isn't a base and it stays quiet for good.")
public final class BaseDebug extends TextHud {
    private static final int GOOD = 0xFF3DD68C, SOME = 0xFFF5B83D, STRONG = 0xFFF2555A, SIGNS = 7, LONG = 34;
    /** Marks this close together are one place. */
    private static final int SAME = 40;

    private final BoolSetting hiddenActivity = add(new BoolSetting("Hidden activity", "Show recent mining near a sound or block use in hidden ground when no place is marked.", true));
    private HiddenActivity.Match activity;
    private final BoolSetting compact = add(new BoolSetting("Compact", "Show direction, distance and the two strongest clues. Keep at most two labels.", false));
    private final BoolSetting nearest = add(new BoolSetting("Nearest", "Follow the closest marked place instead of aiming at one.", false));
    private final KeySetting save = add(new KeySetting("Save report", "Writes everything about the place to a file you can send on. The place's coordinates and what's written on its signs are in it, the server's address and players' names aren't.", GLFW.GLFW_KEY_F9, this::save));
    private final KeySetting never = add(new KeySetting("Not a base", "Nothing marks this place any more, on this server and for good.", GLFW.GLFW_KEY_F10, this::never));
    private final KeySetting undo = add(new KeySetting("Take it back", "Marks the last place you said that of again.", Keybind.NONE, this::back));
    private final ActionSetting open = add(new ActionSetting("Reports", "The folder the files are in.", "Open folder", () -> Util.getPlatform().openPath(BaseReport.folder())));
    private final NumberSetting least = add(new NumberSetting("From score", "Places that score at least this much. Lower also shows what was found but not marked.", 35, 5, 95, 5, ""));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away a place may be.", 256, 32, 512, 16, " m"));
    private final BoolSetting boxes = add(new BoolSetting("Boxes", "Marks each sign in the world, with its name and its points.", true));

    /** @param from which part of the client marked it */
    public record Place(String title, int score, int x, int y, int z, String from) {}

    private record Sign(String title, int points, int[] box) {}

    private List<Place> places = List.of();
    private Place place;
    private List<Sign> signs = List.of();
    private List<Row> also = List.of();
    private int clock;
    private int missing;
    private String direction = "";

    public BaseDebug() {
        super(0.985f, 0.4f, true);
        on(Events.WorldChange.class, e -> clear());
        on(Events.Tick.class, e -> {
            if (clock++ % 10 == 0) places = gather();
            if (clock % 4 == 0) look();
            if (clock % 10 == 1) {
                var client = UnityClient.get();
                var intel = client.underground;
                activity = !hiddenActivity.get() || place != null ? null : HiddenActivity.find(intel.clues(),
                    client.session.dimension(), System.currentTimeMillis(), mc.player.getX(), mc.player.getZ(), distance.get(),
                    c -> intel.availability(c.x() >> 4, c.z() >> 4, c.y()) == unity.world.underground.Availability.BLANK);
            }
        });
        on(Events.WorldRender.class, e -> {
            if (!boxes.get() || place == null) return;
            var c = e.canvas();
            c.throughWalls(true);
            for (Sign s : signs) {
                if (s.box == null) continue;
                AABB box = new AABB(s.box[0], s.box[1], s.box[2], s.box[3] + 1, s.box[4] + 1, s.box[5] + 1).inflate(0.05);
                int own = color(s.points);
                c.fill(box, Theme.fade(own, 0.14f), Theme.fade(own, 0.06f));
                c.edges(box, 1.75f, own);
            }
        });
        on(Events.HudRender.class, e -> {
            if (!boxes.get() || place == null) return;
            int n = 0;
            for (Sign s : signs) if (s.box != null && (!compact.get() || n < 2)) e.labels().add("base debug " + n++, (s.box[0] + s.box[3] + 1) / 2.0, s.box[4] + 1.6, (s.box[2] + s.box[5] + 1) / 2.0, s.title, "+" + s.points, color(s.points), WorldLabels.Mark.DOT, 0.9f, 3);
        });
    }

    /** Called once every module exists. */
    public void connect(WorldIntel world) {
        world.user(this::isEnabled);
        UnityClient.get().underground.user(() -> isEnabled() && hiddenActivity.get());
    }

    // ------------------------------------------------------------ which place

    private List<Place> gather() {
        var client = UnityClient.get();
        Vec3 me = mc.player.position();
        double reach = distance.get();
        List<Place> out = new ArrayList<>();
        for (Site s : client.world.region().sites()) if (s.score() >= least.i() && Math.hypot(s.x() - me.x, s.z() - me.z) < reach) out.add(new Place(s.title(), s.score(), s.x(), s.y(), s.z(), "World Finds"));
        BaseBlocks blocks = client.modules.get(BaseBlocks.class);
        for (BaseGroups.Group g : blocks.bases()) {
            int[] b = g.box();
            int x = (b[0] + b[3]) / 2, y = (b[1] + b[4]) / 2, z = (b[2] + b[5]) / 2;
            if (Math.hypot(x - me.x, z - me.z) < reach && known(out, x, z) == null) out.add(new Place(g.items().size() + " base blocks", 100, x, y, z, "Base Blocks"));
        }
        client.world.reports().stream().filter(r -> r.score >= least.i() && Math.hypot(r.x * 16 + 8 - me.x, r.z * 16 + 8 - me.z) < reach).sorted(Comparator.comparingInt(r -> -r.score)).limit(60).forEach(r -> {
            int x = r.x * 16 + 8, z = r.z * 16 + 8;
            if (known(out, x, z) != null) return;
            int y = r.spots.isEmpty() ? (int) Math.round(r.surface.mean()) : r.spots.getFirst().y();
            out.add(new Place(ChunkSleuth.name(r), r.score, x, y, z, "Sus Chunk"));
        });
        return out;
    }

    private static Place known(List<Place> all, int x, int z) {
        for (Place p : all) if (Math.abs(p.x - x) < SAME && Math.abs(p.z - z) < SAME) return p;
        return null;
    }

    /** The place nearest to the crosshair. */
    private void look() {
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.position(), forward = Vec3.directionFromRotation(camera.xRot(), camera.yRot());
        Place best = null;
        double least = Double.MAX_VALUE;
        for (Place p : places) {
            Vec3 to = new Vec3(p.x + 0.5, p.y + 0.5, p.z + 0.5).subtract(eye);
            double far = to.length(), off = far < 24 ? 0 : 1 - to.scale(1 / far).dot(forward);
            // Of two in the same direction the nearer one.
            double much = nearest.get() ? far : off + far / 4000;
            if (much >= least) continue;
            least = much;
            best = p;
        }
        place = best;
        if (best != null) {
            double dx = best.x + 0.5 - eye.x, dz = best.z + 0.5 - eye.z;
            direction = BaseBearing.bearing(dx, dz);
        }
        explain();
    }

    // ------------------------------------------------------------ why

    private void explain() {
        if (place == null) {
            signs = List.of();
            also = List.of();
            return;
        }
        var client = UnityClient.get();
        List<Sign> found = new ArrayList<>();
        Map<String, Integer> structures = new TreeMap<>(), data = new TreeMap<>();
        int cx = place.x >> 4, cz = place.z >> 4, unseen = 0, hidden = 0, lamps = 0, live = 0;
        for (int x = cx - 2; x <= cx + 2; x++) for (int z = cz - 2; z <= cz + 2; z++) {
            ChunkReport r = client.world.report(x, z);
            if (r == null) {
                unseen++;
                continue;
            }
            for (Evidence e : r.evidence) if (e.weight() > 0) {
                int points = Math.round(e.weight() * e.confidence() * 100);
                if (points > 0) found.add(new Sign(e.title(), points, e.box()));
            }
            r.around.forEach(s -> structures.merge(s.label, 1, Integer::sum));
            r.signs.forEach(s -> structures.merge(s.label, 1, Integer::sum));
            r.spots.forEach(s -> data.merge(s.block().endsWith("shulker_box") ? "shulker box" : s.block().replace('_', ' '), 1, Integer::sum));
            lamps += r.lights.size();
            live += r.activity;
        }
        int clues = 0;
        for (Clue c : client.underground.clues()) if (Math.abs(c.x() - place.x) <= SAME && Math.abs(c.z() - place.z) <= SAME) {
            if (c.kind() == Clue.Kind.HIDDEN) hidden++;
            else if (c.kind().live) clues++;
        }
        found.sort(Comparator.comparingInt(s -> -s.points));
        signs = List.copyOf(found.subList(0, Math.min(SIGNS, found.size())));
        List<Row> rows = new ArrayList<>();
        if (!data.isEmpty()) rows.add(new Row("Blocks", data.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(3).map(e -> e.getValue() + " " + e.getKey()).collect(Collectors.joining(", ")), 0));
        if (hidden > 0) rows.add(new Row("Listed without its block", String.valueOf(hidden), SOME));
        if (lamps > 0) rows.add(new Row("Lamps", String.valueOf(lamps), 0));
        if (live > 0) rows.add(new Row("Changes while you watched", String.valueOf(live), 0));
        if (clues > 0) rows.add(new Row("Sounds, digging and the like", String.valueOf(clues), SOME));
        if (!structures.isEmpty()) rows.add(new Row("Against it", structures.keySet().stream().limit(2).collect(Collectors.joining(", ")), GOOD));
        if (unseen > 0) rows.add(new Row("Chunks not here yet", unseen + " of 25", 0));
        missing = unseen;
        also = rows;
    }

    private static int color(int points) {
        return points >= 35 ? STRONG : points >= 15 ? SOME : 0xFF8FB4FF;
    }

    private static String cut(String text) {
        return text.length() <= LONG ? text : text.substring(0, LONG - 1) + "\u2026";
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        if (place == null) {
            if (preview) {
                out.add(new Row("Possible base", "49 of 100", STRONG));
                out.add(new Row("Straight wall in the terrain", "+34", SOME));
                out.add(new Row("Against it", "a trial chamber", GOOD));
            } else if (hiddenActivity.get() && activity != null) {
                Clue c = activity.latest();
                out.add(new Row("Possible activity", BaseBearing.bearing(c.x() - mc.player.getX(), c.z() - mc.player.getZ()), SOME));
                out.add(new Row(activity.earlier().kind().label + " + " + c.kind().label, "Y " + c.y(), 0));
            } else out.add(new Row("", "Nothing marked near you", 0));
            return;
        }
        if (compact.get()) {
            out.add(new Row(place.from, direction, Theme.accent2()));
            out.add(new Row("Score", place.score + " / 100", color(place.score)));
            for (int i = 0; i < Math.min(2, signs.size()); i++) {
                Sign sign = signs.get(i);
                out.add(new Row(cut(sign.title), "+" + sign.points, color(sign.points)));
            }
            if (signs.isEmpty()) out.add(new Row("Mark", cut(place.title)));
            for (Row row : also) if (row.label().equals("Against it")) out.add(row);
            if (missing > 0) out.add(new Row("Unknown chunks", missing + " / 25", SOME));
            return;
        }
        out.add(new Row(cut(place.title), place.score + " of 100", color(place.score)));
        out.add(new Row(place.from, place.x + " " + place.y + " " + place.z, 0));
        for (Sign s : signs) out.add(new Row(cut(s.title), "+" + s.points, color(s.points)));
        out.addAll(also);
        if (save.get() == Keybind.NONE && never.get() == Keybind.NONE) out.add(new Row("Set keys to save it or to say", "it isn't a base", 0));
        else {
            if (save.get() != Keybind.NONE) out.add(new Row("Save report", save.label(), 0));
            if (never.get() != Keybind.NONE) out.add(new Row("Not a base", never.label(), 0));
        }
    }

    // ------------------------------------------------------------ keys

    private boolean nothing() {
        if (isEnabled() && place != null) return false;
        if (mc.player != null) UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Base Debug", isEnabled() ? "No marked place near you." : "Switch it on first.");
        return true;
    }

    private void save() {
        if (nothing()) return;
        BaseReport.save(place, file -> {
            if (file == null) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Base Debug", "The report couldn't be written.");
            else {
                UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Report saved", file.getFileName().toString());
                CommandManager.say("Report saved as ", file.toString(), "");
            }
        });
    }

    private void never() {
        if (nothing()) return;
        var client = UnityClient.get();
        client.notBases.add(client.session.dimension(), place.x >> 4, place.z >> 4);
        again(place.x >> 4, place.z >> 4);
        client.notifications.post(NotificationManager.Type.SUCCESS, "Not a base", "Nothing marks " + place.x + " " + place.z + " any more.");
        places = List.of();
        place = null;
        explain();
    }

    /** Takes the last "not a base" back. */
    public void back() {
        if (mc.level == null) return;
        NotBases.Place last = UnityClient.get().notBases.undo();
        if (last == null) return;
        again(last.cx(), last.cz());
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Base Debug", "Marks count again at " + last.cx() * 16 + " " + last.cz() * 16 + ".");
    }

    private static void again(int cx, int cz) {
        for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) UnityClient.get().world.again(x, z);
    }

    /** The place it explains now, or null. */
    public Place place() {
        return place;
    }

    /** Its signs as "title +points", the strongest first. */
    public List<String> why() {
        return signs.stream().map(s -> s.title + " +" + s.points).toList();
    }

    private void clear() {
        activity = null;
        places = List.of();
        place = null;
        signs = List.of();
        also = List.of();
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @Override
    public String status() {
        return places.isEmpty() ? null : places.size() + (places.size() == 1 ? " place" : " places");
    }
}

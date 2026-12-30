package unity.modules.exploration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.core.Session;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.*;
import unity.modules.Module;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.travel.Travel;
import unity.utils.Format;
import unity.world.seed.Lands;
import unity.world.seed.Locator;
import unity.world.seed.Locator.Kind;
import unity.world.seed.Locator.Place;

/**
 * Builds the structures around you from the world's seed, biome and all, and says where the nearest of each kind stand:
 * the portal room of a stronghold, the ship of an End city, which kind of bastion it is.
 */
@ModuleInfo(id = "structure-locator", name = "Structure Locator", category = Category.EXPLORATION, icon = "map-pinned", since = "1.8", enabled = true, description = "Shows where the nearest End ship, stronghold, bastion, trial chamber and others are, worked out from the world's seed. Needs the seed, from Seed Finder or typed there. For worlds with the normal settings of this version.")
public final class StructureLocator extends Module {
    /** How far you go before it looks again, and how near you have to come for one to count as visited. */
    private static final int AGAIN = 160, THERE = 24;
    private static final List<String> KINDS = Arrays.stream(Kind.values()).map(k -> k.label).toList();

    private final MultiSetting find = add(new MultiSetting("Find", "Which ones. Only those of the dimension you're in are shown.", KINDS, Set.of(Kind.END_SHIP.label, Kind.STRONGHOLD.label, Kind.BASTION.label, Kind.TRIAL_CHAMBERS.label, Kind.MANSION.label, Kind.ANCIENT_CITY.label)));
    private final NumberSetting each = add(new NumberSetting("Of each", "How many of a kind, the nearest ones.", 1, 1, 8, 1, ""));
    private final NumberSetting reach = add(new NumberSetting("Reach", "How far away they may be.", 10_000, 500, 50_000, 500, " m"));
    private final BoolSetting skip = add(new BoolSetting("Skip visited", "Leaves out those you've been to and shows the next.", true));
    private final BoolSetting names = add(new BoolSetting("Marks", "A mark with the name and the distance for each.", true));
    private final BoolSetting outline = add(new BoolSetting("Outline", "A box around the whole of it once you're near.", true));
    private final BoolSetting tracer = add(new BoolSetting("Tracer", "A line to the nearest.", false));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of marks and boxes.", 0xFFFFC857));

    private final Set<String> visited = new HashSet<>();
    private Path file;
    private List<Place> places = List.of();
    private Locator locator;
    private Long seed;
    private volatile String dimension = "";
    private String asked = "", state = "";
    private boolean whole, busy;
    private double fromX, fromZ;
    private int clock;
    private volatile int round;

    public StructureLocator() {
        add(new ActionSetting("Go there", "Travels to the nearest one: flying with an elytra and rockets, otherwise on foot.", "Go", this::go));
        add(new ActionSetting("Waypoint", "Puts a waypoint on the nearest one.", "Add", this::waypoint));
        add(new ActionSetting("List", "Writes all of them in your own chat.", "Write", this::list));
        on(Events.WorldChange.class, e -> forget());
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (names.get()) for (Place p : places) e.labels().add(p, p.x() + 0.5, height(p), p.z() + 0.5, p.title(), p.sure() ? "y " + p.y() : "possibly, the biome decides", color.argb(), WorldLabels.Mark.DIAMOND, 0.95f, 1);
        });
    }

    /** Where it is, or level with you as long as it's too far off to say more than a direction. */
    private static double height(Place p) {
        return p.sure() && Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ()) < 200 ? p.y() + 1.5 : mc.player.getEyeY();
    }

    // ------------------------------------------------------------ finding

    private void tick() {
        if (clock++ % 20 != 0 || busy || mc.level == null) return;
        SeedFinder finder = UnityClient.get().modules.get(SeedFinder.class);
        String id = UnityClient.get().session.dimension(), in = id.substring(id.indexOf(':') + 1);
        Long now = finder.isEnabled() ? finder.seed() : null;
        state = !finder.isEnabled() ? "Seed Finder is off" : now == null ? "no seed yet" : "";
        if (!Set.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end").contains(id)) {
            now = null;
            state = "not here";
        }
        if (!Objects.equals(now, seed) || !in.equals(dimension) || whole != finder.whole()) {
            seed = now;
            dimension = in;
            whole = finder.whole();
            locator = null;
            places = List.of();
            asked = "";
        }
        if (file == null) open();
        arrive();
        if (seed == null) return;
        // Not the visited ones: what you're at stays marked until you go on.
        String wanted = find.save() + "/" + each.i() + "/" + reach.i() + "/" + skip.get();
        if (wanted.equals(asked) && Math.hypot(mc.player.getX() - fromX, mc.player.getZ() - fromZ) < AGAIN) return;
        asked = wanted;
        fromX = mc.player.getX();
        fromZ = mc.player.getZ();
        look();
    }

    private void look() {
        busy = true;
        int mine = ++round, x = (int) fromX, z = (int) fromZ, most = each.i(), spare = skip.get() ? visited.size() : 0;
        long own = seed;
        String in = dimension;
        boolean all = whole;
        double far = reach.get();
        List<Kind> kinds = Arrays.stream(Kind.values()).filter(k -> find.has(k.label) && k.in(in)).toList();
        Set<String> done = skip.get() ? Set.copyOf(visited) : Set.of();
        Locator with = locator;
        UnityClient.get().workers.land(() -> {
            Locator l = with;
            List<Place> out = new ArrayList<>();
            try {
                if (l == null) l = new Locator(Lands.world(own, in), all);
                for (Kind k : kinds) out.addAll(l.near(k, x, z, most + Math.min(spare, 40), far, () -> mine != round).stream().filter(p -> !done.contains(key(p))).limit(most).toList());
                // The same city twice says nothing new.
                out.removeIf(p -> p.kind() == Kind.END_CITY && out.stream().anyMatch(o -> o.kind() == Kind.END_SHIP && Arrays.equals(o.box(), p.box())));
            } catch (RuntimeException error) {
                UnityClient.LOG.warn("Couldn't work out where structures are", error);
            }
            out.sort(Comparator.comparingDouble(p -> Math.hypot(p.x() - x, p.z() - z)));
            Locator used = l;
            mc.execute(() -> {
                busy = false;
                if (mine != round) return;
                locator = used;
                places = List.copyOf(out);
            });
        });
    }

    private static String key(Place p) {
        return p.kind().set() + "/" + p.box()[0] + "/" + p.box()[2];
    }

    private void arrive() {
        Vec3 me = mc.player.position();
        for (Place p : places) {
            if (!p.sure() || visited.contains(key(p)) || Math.abs(p.x() - me.x) > THERE || Math.abs(p.z() - me.z) > THERE || Math.abs(p.y() - me.y) > THERE) continue;
            visited.add(key(p));
            save();
        }
    }

    // ------------------------------------------------------------ which ones you've been to

    private void open() {
        file = UnityClient.get().session.folder("structures").resolve(Session.fileName(UnityClient.get().session.dimension()) + ".json");
        visited.clear();
        JsonObject json = JsonStore.read(file).json();
        if (json != null) for (JsonElement e : JsonStore.array(json, "visited")) if (e.isJsonPrimitive()) visited.add(e.getAsString());
    }

    private void save() {
        JsonObject json = new JsonObject();
        JsonArray all = new JsonArray();
        visited.forEach(all::add);
        json.add("visited", all);
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException e) {
                UnityClient.LOG.warn("Couldn't save which structures you've been to", e);
            }
        });
    }

    // ------------------------------------------------------------ what to do with them

    private Place nearest() {
        if (!places.isEmpty() && mc.player != null) return places.stream().min(Comparator.comparingDouble(p -> Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ()))).orElseThrow();
        CommandManager.say("Structure Locator: " + (state.isEmpty() ? busy ? "still looking" : "none within " + Format.distance(reach.get()) : state) + ".");
        return null;
    }

    private void go() {
        Place p = isEnabled() ? nearest() : null;
        if (p == null) return;
        if (Travel.get().go(this, new BlockPos(p.x(), p.sure() ? p.y() : mc.player.getBlockY(), p.z()), 12, Travel.Way.AUTO)) CommandManager.say("On the way to the " + p.kind().one.toLowerCase(Locale.ROOT) + " at ", coords(p), ".");
        else CommandManager.say("Can't go there: " + Travel.get().reason() + ".");
    }

    private void waypoint() {
        Place p = isEnabled() ? nearest() : null;
        if (p == null) return;
        UnityClient.get().waypoints.add(p.kind().one, "Structures", new BlockPos(p.x(), p.y(), p.z()), UnityClient.get().session.dimension(), color.argb());
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Waypoint added", p.title() + " at " + coords(p));
    }

    private void list() {
        if (!isEnabled() || nearest() == null) return;
        for (Place p : places) CommandManager.say(p.title() + " at ", coords(p), ", " + Format.distance(Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ())) + (p.sure() ? "." : ", if the biome allows it."));
    }

    private static String coords(Place p) {
        return p.x() + " " + (p.sure() ? p.y() : "~") + " " + p.z();
    }

    // ------------------------------------------------------------ drawing

    private void draw(WorldCanvas c) {
        c.throughWalls(true);
        if (outline.get()) for (Place p : places) {
            int[] b = p.box();
            if (!p.sure() || Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ()) > 160) continue;
            c.edges(new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1), 1.5f, Theme.fade(color.argb(), 0.7f));
            c.corners(new AABB(p.x() - 1, p.y() - 1, p.z() - 1, p.x() + 2, p.y() + 2, p.z() + 2), 0.3f, 2, color.argb());
        }
        if (!tracer.get() || places.isEmpty()) return;
        Place p = places.stream().min(Comparator.comparingDouble(o -> Math.hypot(o.x() - mc.player.getX(), o.z() - mc.player.getZ()))).orElseThrow();
        c.tracer(p.x() + 0.5, height(p), p.z() + 0.5, 1.25f, color.argb(), 0.8f);
    }

    /** What's shown now, the nearest first. */
    public List<Place> places() {
        return isEnabled() ? places : List.of();
    }

    /**
     * The nearest of one kind to a place, visited or not, whatever is shown. Worked out on another thread.
     *
     * @param then gets them on the client thread, unless the world is another by then
     */
    public void near(Kind kind, int x, int z, int most, double far, java.util.function.Consumer<List<Place>> then) {
        if (!knows()) return;
        long own = seed;
        String in = dimension;
        boolean all = whole;
        Locator with = locator;
        UnityClient.get().workers.land(() -> {
            List<Place> out = new ArrayList<>();
            try {
                out.addAll((with == null ? new Locator(Lands.world(own, in), all) : with).near(kind, x, z, most, far, () -> !in.equals(dimension)));
            } catch (RuntimeException error) {
                UnityClient.LOG.warn("Couldn't work out where structures are", error);
            }
            mc.execute(() -> {
                if (in.equals(dimension) && Objects.equals(seed, own)) then.accept(List.copyOf(out));
            });
        });
    }

    /** Whether it has a seed to go by here. */
    public boolean knows() {
        return isEnabled() && seed != null;
    }

    private void forget() {
        round++;
        busy = false;
        places = List.of();
        locator = null;
        seed = null;
        file = null;
        dimension = asked = state = "";
        visited.clear();
        clock = 0;
    }

    @Override
    protected void onEnable() {
        forget();
        SeedFinder finder = UnityClient.get().modules.get(SeedFinder.class);
        if (mc.level == null || finder.isEnabled()) return;
        finder.setEnabled(true);
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Seed Finder is on now", "Type the world's seed there, or let it work it out");
    }

    @Override
    protected void onDisable() {
        if (Travel.get().owner() == this) Travel.get().stop(this);
        forget();
    }

    @Override
    public String status() {
        if (!state.isEmpty()) return state;
        return places.isEmpty() ? busy ? "looking" : null : places.getFirst().kind().one + " " + Format.distance(Math.hypot(places.getFirst().x() - mc.player.getX(), places.getFirst().z() - mc.player.getZ()));
    }
}

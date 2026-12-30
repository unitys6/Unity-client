package unity.modules.exploration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.mixin.BiomeManagerAccessor;
import unity.modules.*;
import unity.modules.Module;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.world.seed.*;

/**
 * Works out the seed from the temples, huts and igloos you come across, and with it where other structures should be.
 * Every seed it names has passed a check; what it can't settle it says so.
 */
@ModuleInfo(id = "seed-finder", name = "Seed Finder", category = Category.EXPLORATION, icon = "globe", since = "1.6", enabled = true, description = "Works out the world's seed from the pyramids, jungle temples, swamp huts and igloos you pass, then shows where the seed puts other structures.")
public final class SeedFinder extends Module {
    private static final int ENOUGH = 7, COLOR = 0xFF8FE388;
    private static final List<String> KINDS = Arrays.stream(Placement.values()).map(p -> p.label).toList();
    private static final Set<Block> RARE = blocks(Landmark.RARE);

    private enum Standing { NONE, UNCHECKED, FITS, CONFIRMED, WRONG }

    private final TextSetting typed = add(new TextSetting("Seed", "If you know it already, or type /seed once as an operator and it's filled in. It's checked against what the server sent. Leave empty to have it worked out.", "", 64));
    private final MultiSetting show = add(new MultiSetting("Seed chunks", "What to mark once the seed is known. Calculated from the seed: apart from slime chunks, the biome decides if it's really there.", KINDS, Set.of(Placement.VILLAGE.label, Placement.ANCIENT_CITY.label, Placement.NETHER.label, Placement.END_CITY.label)));
    private final NumberSetting most = add(new NumberSetting("Most marks", "The nearest ones only.", 6, 0, 24, 1, ""));
    private final Map<SeedSolver.Start, Boolean> starts = new LinkedHashMap<>();
    private final Deque<Long> queue = new ArrayDeque<>();
    private List<Placement.Spot> spots = List.of();
    private volatile Thread worker;
    private volatile String progress = "";
    private Path file;
    private long hash;
    private Long found;
    private boolean whole;
    /** How many starts the last try had, so it isn't repeated without a new one. */
    private int tried, clock;

    public SeedFinder() {
        add(new ActionSetting("Work it out", "Tries with what was found so far. Five buildings are the least and can take minutes, seven or more take seconds. A server that hides the true hash needs 30 to 80.", "Start", () -> solve(true)));
        add(new ActionSetting("Stop", "Ends a calculation that's running.", "Stop", this::cancel));
        add(new ActionSetting("List", "Writes the seed, what it rests on and the nearest seed chunks in your own chat.", "Write", this::list));
        on(Events.WorldChange.class, e -> enter());
        on(Events.SeedTold.class, e -> {
            if (typed.get().strip().equals(String.valueOf(e.seed()))) return;
            typed.set(String.valueOf(e.seed()));
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Seed noted", "Seed Finder, Seed Compare and Netherite Finder go by it now");
        });
        on(Events.ChunkLoad.class, e -> queue.add(e.chunk().getPos().toLong()));
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> {
            e.canvas().throughWalls(true);
            for (Placement.Spot s : spots) {
                if (!mc.level.getChunkSource().hasChunk(s.x(), s.z())) continue;
                double y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x() * 16 + 8, s.z() * 16 + 8) + 0.2;
                e.canvas().sheet(s.x() * 16, y, s.z() * 16, 16, Theme.fade(COLOR, 0.1f), Theme.fade(COLOR, 0.8f));
            }
        });
        on(Events.HudRender.class, e -> {
            String by = standing() == Standing.UNCHECKED ? "from a seed that isn't checked" : "calculated from the seed";
            for (Placement.Spot s : spots) e.labels().add(s, s.x() * 16 + 8, mc.player.getY() + 2, s.z() * 16 + 8, s.kind().one, by, COLOR, WorldLabels.Mark.RING, 0.9f, 2);
        });
    }

    private static Set<Block> blocks(Set<String> names) {
        return names.stream().map(n -> BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(n))).collect(Collectors.toUnmodifiableSet());
    }

    // ------------------------------------------------------------ collecting

    @Override
    protected void onEnable() {
        if (mc.level == null || mc.player == null) return;
        enter();
        int reach = mc.options.getEffectiveRenderDistance() + 1, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) if (mc.level.getChunkSource().hasChunk(cx + x, cz + z)) queue.add(ChunkPos.asLong(cx + x, cz + z));
    }

    @Override
    protected void onDisable() {
        cancel();
        queue.clear();
        spots = List.of();
    }

    /** A world is told from others by what its server sends, whichever dimension you're in. */
    private void enter() {
        spots = List.of();
        queue.clear();
        if (mc.level == null) {
            cancel();
            file = null;
            return;
        }
        hash = ((BiomeManagerAccessor) mc.level.getBiomeManager()).unity$world();
        Path now = UnityClient.get().config.folder.resolve("seeds").resolve(UnityClient.get().session.place() + "-" + Long.toHexString(hash) + ".json");
        if (now.equals(file)) return;
        cancel();
        file = now;
        starts.clear();
        found = null;
        whole = false;
        tried = 0;
        JsonObject json = JsonStore.read(file).json();
        if (json == null) return;
        for (JsonElement e : JsonStore.array(json, "starts")) {
            if (!(e instanceof JsonObject o)) continue;
            try {
                starts.put(new SeedSolver.Start(Landmark.valueOf(JsonStore.string(o, "kind", "")), (int) JsonStore.number(o, "x", 0), (int) JsonStore.number(o, "z", 0)), true);
            } catch (IllegalArgumentException unknown) {
                // Skip just this one.
            }
        }
        // Text, because a seed has more digits than a number in JSON keeps.
        try {
            found = Long.valueOf(JsonStore.string(json, "seed", ""));
            whole = JsonStore.bool(json, "whole", false);
        } catch (NumberFormatException none) {
            found = null;
        }
    }

    private void save() {
        if (file == null) return;
        JsonObject json = new JsonObject();
        JsonArray all = new JsonArray();
        for (SeedSolver.Start s : starts.keySet()) {
            JsonObject o = new JsonObject();
            o.addProperty("kind", s.kind().name());
            o.addProperty("x", s.x());
            o.addProperty("z", s.z());
            all.add(o);
        }
        json.add("starts", all);
        if (found != null) {
            json.addProperty("seed", found.toString());
            json.addProperty("whole", whole);
        }
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException error) {
                UnityClient.LOG.warn("Couldn't save {}", to, error);
            }
        });
    }

    private void tick() {
        if (file == null) enter();
        boolean overworld = UnityClient.get().session.dimension().equals("minecraft:overworld");
        for (int i = 0; i < 6 && !queue.isEmpty(); i++) {
            long at = queue.poll();
            if (overworld && mc.level.getChunkSource().hasChunk(ChunkPos.getX(at), ChunkPos.getZ(at))) look(mc.level.getChunk(ChunkPos.getX(at), ChunkPos.getZ(at)));
        }
        if (++clock % 20 != 0) return;
        Long seed = seed();
        List<Placement.Spot> out = new ArrayList<>();
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        boolean located = UnityClient.get().modules.get(StructureLocator.class).knows();
        // The locator marks them where they really are, or not at all.
        if (seed != null) for (Placement p : Placement.values()) if ((!located || p == Placement.SLIME) && show.has(p.label) && ("minecraft:" + p.dimension).equals(UnityClient.get().session.dimension())) out.addAll(p.near(seed, cx, cz, most.i()));
        out.sort(Comparator.comparingDouble(s -> Math.hypot(s.x() - cx, s.z() - cz)));
        spots = out.size() > most.i() ? List.copyOf(out.subList(0, most.i())) : out;
    }

    private void look(LevelChunk chunk) {
        List<Landmark.Cell> cells = new ArrayList<>();
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            if (sections[s].hasOnlyAir() || !sections[s].maybeHas(b -> RARE.contains(b.getBlock()))) continue;
            // A building can reach into the section above or below.
            for (int k = Math.max(0, s - 1); k <= Math.min(sections.length - 1, s + 1); k++) read(chunk, k, cells);
        }
        Landmark kind = cells.isEmpty() ? null : Landmark.of(cells);
        if (kind == null) return;
        SeedSolver.Start start = new SeedSolver.Start(kind, chunk.getPos().x, chunk.getPos().z);
        if (starts.keySet().stream().anyMatch(start::clashes)) return;
        starts.put(start, true);
        save();
        if (found != null || !typed.get().isBlank()) return;
        int n = starts.size();
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, kind.label + " noted", n < ENOUGH ? n + " of " + ENOUGH + " needed to work out the seed" : "Working out the seed");
        if (n >= ENOUGH) solve(false);
    }

    private static void read(LevelChunk chunk, int s, List<Landmark.Cell> cells) {
        LevelChunkSection section = chunk.getSection(s);
        if (section.hasOnlyAir()) return;
        int bottom = chunk.getSectionYFromSectionIndex(s) * 16;
        for (int i = 0; i < 4096; i++) {
            BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
            if (state.isAir()) continue;
            String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            if (Landmark.KEYS.contains(name)) cells.add(new Landmark.Cell(i & 15, bottom + (i >> 8), i >> 4 & 15, name));
        }
    }

    // ------------------------------------------------------------ the seed

    private void solve(boolean asked) {
        if (!isEnabled() || worker != null || file == null || found != null && whole) return;
        if (starts.size() < SeedSolver.LEAST) {
            if (asked) UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Not enough yet", starts.size() + " of at least " + SeedSolver.LEAST + " starts were found");
            return;
        }
        if (!asked && tried == starts.size()) return;
        tried = starts.size();
        List<SeedSolver.Start> all = List.copyOf(starts.keySet());
        long wanted = hash;
        Path world = file;
        progress = "starting";
        // A thread of its own: the ones for chunk analysis would be blocked by this.
        Thread thread = new Thread(() -> {
            Thread self = Thread.currentThread();
            SeedSolver.Result r = SeedSolver.solve(all, wanted, () -> worker != self, p -> progress = p);
            mc.execute(() -> {
                if (worker != self) return;
                worker = null;
                if (world.equals(file)) solved(r);
            });
        }, "Unity Seed");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        worker = thread;
        thread.start();
    }

    private void cancel() {
        worker = null;
    }

    private void solved(SeedSolver.Result r) {
        var notes = UnityClient.get().notifications;
        switch (r.outcome()) {
            case FOUND -> {
                found = r.seed();
                whole = true;
                save();
                notes.post(NotificationManager.Type.SUCCESS, "Seed found", String.valueOf(found));
                CommandManager.say("This world's seed is ", String.valueOf(found), ". It matches the hash the server sent.");
            }
            case PLACEMENT -> {
                found = r.seed();
                whole = false;
                save();
                notes.post(NotificationManager.Type.SUCCESS, "Structures worked out", "The server hides the full seed");
                CommandManager.say(r.used() + " buildings fit one way of placing structures only. The full seed can't be known: the hash this server sends isn't that of its seed.");
            }
            case MANY -> notes.post(NotificationManager.Type.WARNING, "Seed not settled", r.fitting() + " seeds fit and none has the server's hash. More buildings leave fewer");
            case NONE -> notes.post(NotificationManager.Type.WARNING, "The seed can't be found", "This server places its structures by numbers of its own");
            case TOO_FEW -> notes.post(NotificationManager.Type.INFO, "Not enough yet", "Too many seeds fit " + r.used() + " buildings");
            case CANCELLED -> {}
        }
    }

    /** As in Minecraft: anything that isn't a number becomes one. */
    private static long parse(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return text.hashCode();
        }
    }

    private Standing standing() {
        if (typed.get().isBlank()) return found == null ? Standing.NONE : whole ? Standing.CONFIRMED : Standing.FITS;
        long seed = parse(typed.get().strip());
        if (new SeedHash().of(seed) == hash) return Standing.CONFIRMED;
        long fits = starts.keySet().stream().filter(s -> s.fits(seed)).count();
        // Two that don't fit are more than one hut somebody built by hand.
        return starts.isEmpty() ? Standing.UNCHECKED : fits >= 3 && starts.size() - fits <= 1 ? Standing.FITS : fits < starts.size() ? Standing.WRONG : Standing.UNCHECKED;
    }

    /** The seed to go by, or null when there's none or it's plainly another world's. */
    public Long seed() {
        Standing s = standing();
        return s == Standing.NONE || s == Standing.WRONG ? null : typed.get().isBlank() ? found : Long.valueOf(parse(typed.get().strip()));
    }

    /**
     * Whether {@link #seed()} is right to its first digit. Structures, the Nether and the End don't depend on those the
     * server may hide; the land of the Overworld, ores and plants do.
     */
    public boolean whole() {
        return !typed.get().isBlank() || whole;
    }

    /** The buildings the seed is worked out from. */
    public Collection<SeedSolver.Start> starts() {
        return Collections.unmodifiableSet(starts.keySet());
    }

    /** What's marked now, the nearest first. */
    public List<Placement.Spot> spots() {
        return spots;
    }

    private void list() {
        if (!isEnabled() || mc.player == null) return;
        Standing s = standing();
        CommandManager.say(switch (s) {
            case NONE -> "No seed yet. ";
            case WRONG -> "The typed seed isn't this world's. ";
            case UNCHECKED -> "The typed seed can't be checked: the server's hash doesn't match it, which can also mean the hash isn't real. ";
            case FITS -> "The placement of structures is known, but not the full seed: the server's hash doesn't match. ";
            case CONFIRMED -> "The seed is ";
        }, s == Standing.CONFIRMED ? String.valueOf(seed()) : starts.size() + " starts", s == Standing.CONFIRMED ? ", confirmed by the server's hash." : " found so far.");
        for (Placement.Spot p : spots) CommandManager.say(p.kind().one + " should be at ", (p.x() * 16 + 8) + " ~ " + (p.z() * 16 + 8), p.kind() == Placement.SLIME ? "" : ", if the biome allows it");
    }

    @Override
    public String status() {
        return worker != null ? progress : switch (standing()) {
            case NONE -> starts.size() + "/" + ENOUGH;
            case WRONG -> "wrong seed";
            case UNCHECKED -> "unchecked";
            case FITS -> "structures known";
            case CONFIRMED -> "seed known";
        };
    }
}

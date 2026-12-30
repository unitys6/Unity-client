package unity.modules.world;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.vehicle.boat.AbstractChestBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.*;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.*;
import unity.modules.Module;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.utils.BaseReport;
import unity.utils.ChunkSweep;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Structures;
import unity.world.underground.ChunkExtras;

@ModuleInfo(id = "block-entity-debug", name = "Block Entity Debug", category = Category.WORLD, icon = "boxes", since = "1.6", description = "Shows every chest, spawner, hopper and the like the server listed, also where it left out the block itself, each with its name.")
public final class BlockEntityDebug extends Module {
    public enum Which { HIDDEN_ONLY, ALL }

    private static final int MOST = 600, LONG = 48;
    private static final String FRAMES = "Item frames", STANDS = "Armour stands", CARTS = "Chest carts and boats";
    /** Chambers stay below this, and their parts this near to each other. Things of a kind this near share a name. */
    private static final int CEILING = 40, WIDE = 48, CLOSE = 5;
    /** No structure but a mansion packs so many containers together. */
    private static final int PACKED = 5;
    private final ModeSetting<Which> which = add(new ModeSetting<>("Which", "All: everything the server listed. Hidden only: those it listed without sending their block.", Which.ALL));
    private final NumberSetting below = add(new NumberSetting("Only below", "Nothing at or above this height is shown.", 320, -60, 320, 5, ""));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away they're shown.", 128, 16, 512, 16, " m"));
    private final TextSetting only = add(new TextSetting("Only these", "Parts of names separated by commas, such as chest, spawner. Empty shows all.", "", 200));
    private final BoolSetting names = add(new BoolSetting("Names", "Writes what it is above each, once for several of a kind together.", true));
    private final NumberSetting most = add(Setting.when(names::get, new NumberSetting("Most names", "The nearest ones only.", 32, 4, 100, 4, "")));
    private final MultiSetting also = add(new MultiSetting("Also", "Things that aren't block entities but tell as much.", List.of(FRAMES, STANDS, CARTS), Set.of(FRAMES, STANDS, CARTS)));
    private final BoolSetting details = add(new BoolSetting("Details", "What a sign says, what's in an item frame, which mob a spawner has, whose head it is.", true));
    private final BoolSetting belongs = add(new BoolSetting("Whose", "Says when it's part of a village, a mineshaft or the like, and shows it fainter.", true));
    private final BoolSetting chambers = add(new BoolSetting("Sum up trial chambers", "One name for the whole chamber, and none of its own chests, barrels and spawners. A stash somebody put there still shows.", true));
    private final ChunkSweep<Entry> sweep = new ChunkSweep<>(BlockEntityDebug::look);
    private List<Entry> shown = List.of();
    private List<Name> named = List.of();
    private int clock;

    /**
     * @param chamber whether a trial chamber accounts for it
     * @param note    what's in or on it, or ""
     * @param of      the structure that accounts for it, such as "village", or ""
     */
    public record Entry(BlockPos pos, String type, boolean hidden, boolean chamber, String note, String of) {
        public Entry(BlockPos pos, String type, boolean hidden, boolean chamber) {
            this(pos, type, hidden, chamber, "", "");
        }

        /** Put there by somebody, whatever stands around it. */
        Entry placed() {
            return new Entry(pos, type, hidden, false, note, "");
        }

        Entry chamber(boolean is) {
            return new Entry(pos, type, hidden, is, note, of);
        }
    }

    /** A name in the world, for one thing or several of a kind. */
    public record Name(Vec3 at, String text, int color, boolean chamber) {}

    public BlockEntityDebug() {
        on(Events.WorldChange.class, e -> {
            sweep.clear();
            shown = List.of();
            named = List.of();
        });
        on(Events.Tick.class, e -> {
            sweep.tick(distance.i());
            if (++clock % 10 != 0) return;
            Vec3 at = mc.player.position();
            List<String> parts = Arrays.stream(only.get().toLowerCase(Locale.ROOT).split(",")).map(p -> p.strip().replace(' ', '_')).filter(p -> !p.isEmpty()).toList();
            List<Entry> all = new ArrayList<>(chambers.get() ? stashes(sweep.all()) : sweep.all());
            all.addAll(entities());
            shown = all.stream().filter(b -> !(chambers.get() && b.chamber) && (b.hidden || which.get() == Which.ALL) && b.pos.getY() < below.i() && b.pos.distToCenterSqr(at) < distance.get() * distance.get()
                && (parts.isEmpty() || parts.stream().anyMatch(b.type::contains))).sorted(Comparator.comparingDouble(b -> b.pos.distToCenterSqr(at))).limit(MOST).toList();
            named = new ArrayList<>();
            if (chambers.get()) for (Name n : chambers(all)) if (n.at.distanceToSqr(at) < distance.get() * distance.get()) named.add(n);
            // Spawner Highlight writes the same beside them.
            boolean spawners = UnityClient.get().modules.get(SpawnerHighlight.class).isEnabled();
            if (names.get()) named.addAll(names(shown.stream().filter(b -> !spawners || !b.type.equals("mob_spawner")).map(b -> new Entry(b.pos, b.type, b.hidden, b.chamber, details.get() ? b.note : "", belongs.get() ? b.of : "")).toList(), most.i()));
        });
        on(Events.HudRender.class, e -> {
            for (Name n : named) e.labels().add(n.text + BlockPos.containing(n.at).asLong(), n.at.x, n.at.y, n.at.z, n.text, null, n.color, n.chamber ? WorldLabels.Mark.RING : WorldLabels.Mark.DOT, n.chamber ? 1 : 0.85f, n.chamber ? 1 : 2);
        });
        on(Events.WorldRender.class, e -> {
            var c = e.canvas();
            c.throughWalls(true);
            for (Entry b : shown) {
                AABB box = new AABB(b.pos).inflate(0.03);
                int color = belongs.get() && !b.of.isEmpty() ? Theme.fade(color(b.type), 0.45f) : color(b.type);
                c.fill(box, Theme.fade(color, 0.18f), Theme.fade(color, 0.08f));
                if (b.hidden) c.corners(box, 0.35f, 1.75f, color);
                else c.edges(box, 1.5f, color);
            }
        });
    }

    /** Frames, stands and carts the server shows. */
    private List<Entry> entities() {
        List<Entry> out = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ItemFrame f && also.has(FRAMES)) out.add(new Entry(f.blockPosition(), "item_frame", false, false, f.getItem().isEmpty() ? "" : f.getItem().getHoverName().getString(), ""));
            else if (e instanceof ArmorStand a && also.has(STANDS) && !a.isMarker()) out.add(new Entry(a.blockPosition(), "armor_stand", false, false, worn(a), ""));
            else if (also.has(CARTS) && (e instanceof AbstractMinecartContainer || e instanceof AbstractChestBoat)) out.add(new Entry(e.blockPosition(), BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), false, false));
        }
        return out;
    }

    private static String worn(ArmorStand stand) {
        for (EquipmentSlot slot : List.of(EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.MAINHAND)) if (!stand.getItemBySlot(slot).isEmpty()) return stand.getItemBySlot(slot).getHoverName().getString();
        return stand.hasCustomName() ? stand.getCustomName().getString() : "";
    }

    /** What more there is to say about one, going by what the server sent with it. */
    private static String note(BlockEntity b) {
        return switch (b) {
            case SignBlockEntity sign -> {
                String text = BaseReport.words(sign);
                yield text.isEmpty() ? "" : "\u201c" + (text.length() > LONG ? text.substring(0, LONG - 1) + "\u2026" : text) + "\u201d";
            }
            case SpawnerBlockEntity s when mc.level != null -> {
                Entity mob = s.getSpawner().getOrCreateDisplayEntity(mc.level, s.getBlockPos());
                yield mob == null ? "" : mob.getType().getDescription().getString();
            }
            case SkullBlockEntity skull when skull.getOwnerProfile() != null -> skull.getOwnerProfile().name().orElse("");
            case BannerBlockEntity banner when banner.getCustomName() != null -> banner.getCustomName().getString();
            case CampfireBlockEntity fire -> fire.getItems().stream().filter(i -> !i.isEmpty()).findFirst().map(i -> i.getHoverName().getString()).orElse("");
            case LecternBlockEntity lectern when lectern.getBlockState().getValue(LecternBlock.HAS_BOOK) -> "with a book";
            default -> "";
        };
    }

    /** What accounts for it: "village" for a chest in one, or "". */
    private static String of(ChunkReport report, Entry b, int count) {
        for (Structures s : report.structures) if (!(s.surface && b.pos.getY() < CEILING) && s.accounts(b.type, count)) return s.label.replaceFirst("^(an?|the) ", "");
        return "";
    }

    public static List<Entry> look(LevelChunk chunk) {
        List<Entry> out = new ArrayList<>();
        for (BlockEntity b : chunk.getBlockEntities().values()) out.add(new Entry(b.getBlockPos(), BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()).getPath(), false, false, note(b), ""));
        for (ChunkExtras.Orphan o : UnityClient.get().underground.orphans(chunk)) out.add(new Entry(new BlockPos(o.x(), o.y(), o.z()), o.type(), true, false));
        ChunkReport report = UnityClient.get().world.report(chunk.getPos().x, chunk.getPos().z);
        if (report == null) return out;
        Map<String, Integer> count = new HashMap<>();
        for (Entry b : out) count.merge(b.type, 1, Integer::sum);
        // What stands packed together, or can't be the structure's, is somebody's.
        Set<BlockPos> theirs = new HashSet<>();
        for (ChunkReport.Spot s : report.spots) theirs.add(new BlockPos(s.x(), s.y(), s.z()));
        out.replaceAll(b -> new Entry(b.pos, b.type, b.hidden, b.chamber, b.note, theirs.contains(b.pos) ? "" : of(report, b, count.get(b.type))));
        if (!report.around.contains(Structures.TRIAL_CHAMBER) && !report.signs.contains(Structures.TRIAL_CHAMBER)) return out;
        out.replaceAll(b -> b.chamber(own(b.type) || b.pos.getY() < CEILING && !theirs.contains(b.pos) && Structures.TRIAL_CHAMBER.accounts(b.type, count.get(b.type))));
        return out;
    }

    /** Whether things are kept in it. */
    public static boolean storage(String type) {
        return BlockTraits.container(type) || type.equals("ender_chest");
    }

    private static boolean own(String type) {
        return type.equals("trial_spawner") || type.equals("vault");
    }

    /** Containers packed together inside a chamber aren't its own, also where they reach into the next chunk. */
    static List<Entry> stashes(List<Entry> all) {
        List<Entry> left = new ArrayList<>(all.stream().filter(b -> b.chamber && BlockTraits.container(b.type)).toList());
        Set<Entry> theirs = new HashSet<>();
        while (!left.isEmpty()) {
            List<Entry> group = new ArrayList<>(List.of(left.removeLast()));
            for (int i = 0; i < group.size(); i++) {
                BlockPos at = group.get(i).pos;
                for (Iterator<Entry> it = left.iterator(); it.hasNext(); ) {
                    Entry b = it.next();
                    if (Math.abs(b.pos.getX() - at.getX()) > 2 || Math.abs(b.pos.getY() - at.getY()) > 2 || Math.abs(b.pos.getZ() - at.getZ()) > 2) continue;
                    group.add(b);
                    it.remove();
                }
            }
            if (group.size() >= PACKED) theirs.addAll(group);
        }
        return theirs.isEmpty() ? all : all.stream().map(b -> theirs.contains(b) ? b.placed() : b).toList();
    }

    /** One name in the middle of each chamber, going by its vaults and spawners. */
    static List<Name> chambers(List<Entry> all) {
        List<Name> out = new ArrayList<>();
        List<Entry> left = new ArrayList<>(all.stream().filter(b -> own(b.type)).toList());
        while (!left.isEmpty()) {
            List<Entry> group = new ArrayList<>(List.of(left.removeLast()));
            for (int i = 0; i < group.size(); i++) {
                BlockPos at = group.get(i).pos;
                for (Iterator<Entry> it = left.iterator(); it.hasNext(); ) {
                    Entry b = it.next();
                    if (b.pos.distSqr(at) > WIDE * WIDE) continue;
                    group.add(b);
                    it.remove();
                }
            }
            out.add(new Name(middle(group), "Trial chamber here", 0xFFE08A4B, true));
        }
        return out;
    }

    /** One name for things of a kind that stand together, the nearest first. */
    static List<Name> names(List<Entry> nearestFirst, int most) {
        List<Name> out = new ArrayList<>();
        List<Entry> left = new LinkedList<>(nearestFirst);
        while (!left.isEmpty() && out.size() < most) {
            Entry first = left.removeFirst();
            List<Entry> group = new ArrayList<>(List.of(first));
            for (int i = 0; i < group.size() && group.size() < 200; i++) {
                BlockPos at = group.get(i).pos;
                for (Iterator<Entry> it = left.iterator(); it.hasNext(); ) {
                    Entry b = it.next();
                    if (!b.type.equals(first.type) || !b.note.equals(first.note) || !b.of.equals(first.of) || b.pos.distSqr(at) > CLOSE * CLOSE) continue;
                    group.add(b);
                    it.remove();
                }
            }
            String name = first.type.replace('_', ' ');
            name = Character.toUpperCase(name.charAt(0)) + name.substring(1) + (group.size() == 1 ? "" : " x" + group.size()) + (first.note.isEmpty() ? "" : ": " + first.note) + (first.of.isEmpty() ? "" : " \u00b7 " + first.of);
            out.add(new Name(middle(group), name, color(first.type), false));
        }
        return out;
    }

    /** Above the middle of them. */
    private static Vec3 middle(List<Entry> group) {
        double x = 0, y = Double.NEGATIVE_INFINITY, z = 0;
        for (Entry b : group) {
            x += b.pos.getX() + 0.5;
            y = Math.max(y, b.pos.getY() + 1.4);
            z += b.pos.getZ() + 0.5;
        }
        return new Vec3(x / group.size(), y, z / group.size());
    }

    public static int color(String type) {
        return type.contains("sign") ? 0xFFF1F5FC : type.equals("item_frame") || type.equals("armor_stand") ? 0xFF6EE7C8 : type.contains("spawner") || type.equals("vault") ? 0xFFFF6B4A : type.contains("shulker") || type.equals("ender_chest") ? 0xFFB49CFF : type.contains("chest") || type.equals("barrel") ? 0xFFF5B83D
            : type.contains("furnace") || type.equals("smoker") || type.equals("hopper") || type.equals("dispenser") || type.equals("dropper") || type.equals("crafter") ? 0xFF8FB4FF : 0xFFB9C4D9;
    }

    /** What's shown now, the nearest first. */
    public List<Entry> shown() {
        return shown;
    }

    public List<Name> named() {
        return named;
    }

    /** Whether trial chambers are summed up now, so nobody else need name what's in them. */
    public boolean sumsUp() {
        return isEnabled() && chambers.get();
    }

    @Override
    protected void onDisable() {
        sweep.clear();
        shown = List.of();
        named = List.of();
    }

    @Override
    public String status() {
        return shown.isEmpty() ? null : String.valueOf(shown.size());
    }
}

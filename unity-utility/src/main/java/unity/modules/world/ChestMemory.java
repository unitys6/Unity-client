package unity.modules.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.NotificationManager;
import unity.core.Session;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.*;
import unity.modules.Module;
import unity.rendering.Canvas;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.Format;
import unity.world.storage.Stash;
import unity.world.storage.Stash.Held;
import unity.world.storage.StashLog;

/**
 * Remembers what was in every chest, barrel and shulker box when you last closed it, so you can look for an item later
 * and see where it is. It only knows what you've seen: what somebody took since then still counts.
 */
@ModuleInfo(id = "chest-memory", name = "Chest Memory", category = Category.WORLD, icon = "package", shelved = true, since = "1.8", description = "Remembers what's in the chests, barrels and shulker boxes you've opened. Look for an item on the World Intel page, and every chest that holds it lights up.")
public final class ChestMemory extends Module {
    public enum Peek { ALWAYS, SNEAKING, OFF }

    /** So long after a click a window can still be that block's, and how many finds get a mark. */
    private static final long LAG = 4000;
    private static final int MOST = 60;
    private static final float CELL = 15;

    private final TextSetting find = add(new TextSetting("Find", "An item, an enchantment or a potion. Every chest with it lights up, shulker boxes inside chests count too.", "", 40));
    private final ModeSetting<Peek> peek = add(new ModeSetting<>("Look inside", "Shows what's in a remembered chest while you look at it.", Peek.ALWAYS));
    private final BoolSetting names = add(new BoolSetting("Labels", "How many of what you're looking for are in each chest.", true));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away chests light up.", 256, 16, 2000, 16, " m"));
    private final BoolSetting tracer = add(new BoolSetting("Tracers", "Lines to the chests that hold it.", true));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the chests that hold it.", 0xFF3DD68C));

    /** A chest that holds what's looked for. */
    private record Match(Stash stash, int count) {}

    private StashLog log = new StashLog();
    /** Whatever you've put in your ender chest is the same everywhere, so it has a file of its own. */
    private Stash ender;
    private Path file;
    private String dimension = "";
    private boolean dirty, dirtyEnder;
    private int clock, version, seen = -1;
    private String looked = "";
    private List<Match> matches = List.of();
    private final Map<Held, ItemStack> stacks = new IdentityHashMap<>();

    /** The block you've used last. Set by whichever thread sends. */
    private volatile BlockPos used;
    private volatile long usedAt;
    /** The window that's open, and the block it belongs to. */
    private AbstractContainerMenu menu;
    private BlockPos block;
    private BlockState state;
    private String title = "";

    public ChestMemory() {
        add(new ActionSetting("Everything seen", "All chests and what's in them.", "Open", () -> UnityScreen.open("chests")));
        on(Events.PacketOut.class, e -> {
            if (!(e.packet() instanceof ServerboundUseItemOnPacket use)) return;
            used = use.getHitResult().getBlockPos().immutable();
            usedAt = System.currentTimeMillis();
        });
        on(Events.WorldChange.class, e -> {
            menu = null;
            enter();
        });
        on(Events.Tick.class, e -> tick());
        on(Events.BlockChange.class, e -> {
            if (holds(e.before()) && !holds(e.after()) && log.remove(e.pos().getX(), e.pos().getY(), e.pos().getZ())) changed();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (names.get()) for (Match m : matches) if (!m.stash.ender()) {
                e.labels().add(m.stash, middle(m.stash).x, m.stash.y() + 1.4, middle(m.stash).z, m.count + " " + find.get().strip(), null, color.argb(), WorldLabels.Mark.DOT, 0.9f, 1);
            }
            peek(e.canvas(), e.width(), e.height());
        });
    }

    // ------------------------------------------------------------ looking into them

    private static boolean holds(BlockState s) {
        Block b = s.getBlock();
        return b instanceof ChestBlock || b instanceof EnderChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock || b instanceof HopperBlock || b instanceof DispenserBlock || b instanceof AbstractFurnaceBlock || b instanceof BrewingStandBlock || b instanceof CrafterBlock;
    }

    private void tick() {
        if (file == null || !dimension.equals(UnityClient.get().session.dimension())) enter();
        AbstractContainerMenu now = mc.screen instanceof AbstractContainerScreen<?> && mc.player.containerMenu != mc.player.inventoryMenu ? mc.player.containerMenu : null;
        if (now != menu) {
            if (menu != null) closed();
            menu = now;
            if (now != null) opened();
        }
        if (++clock % 10 == 0) match();
        if (clock % 40 == 0) save();
    }

    private void opened() {
        BlockPos at = used;
        block = null;
        if (at == null || System.currentTimeMillis() - usedAt > LAG) return;
        // One click, one window: a server's own menus come without.
        used = null;
        state = mc.level.getBlockState(at);
        if (!holds(state)) return;
        block = at;
        title = ((AbstractContainerScreen<?>) mc.screen).getTitle().getString();
    }

    /** What the window held at the end is what's in there. */
    private void closed() {
        // Its contents never came.
        if (block == null || menu.getStateId() == 0) return;
        List<Held> items = new ArrayList<>();
        int size = 0;
        for (Slot slot : menu.slots) {
            if (slot.container == mc.player.getInventory()) continue;
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) items.add(held(size, stack));
            size++;
        }
        String kind = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        BlockPos other = block;
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) other = block.relative(ChestBlock.getConnectedDirection(state));
        // A server's shop behind a chest has another size than the chest.
        int fits = state.getBlock() instanceof ChestBlock ? other == block ? 27 : 54 : state.getBlock() instanceof EnderChestBlock || state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ShulkerBoxBlock ? 27 : size;
        if (size == 0 || size != fits) return;
        boolean plain = title.equals(state.getBlock().getName().getString()) || title.equals(Component.translatable("container.chestDouble").getString()) || title.equals(Component.translatable("container.chest").getString()) || title.equals(Component.translatable("container.enderchest").getString());
        Stash s = new Stash(kind.endsWith("shulker_box") || !kind.equals("ender_chest") ? kind : Stash.ENDER, plain ? "" : title, block.getX(), block.getY(), block.getZ(), other.getX(), other.getZ(), size, System.currentTimeMillis(), List.copyOf(items));
        if (s.ender()) {
            ender = s;
            dirtyEnder = true;
            version++;
        } else {
            log.put(s);
            changed();
        }
    }

    private static Held held(int slot, ItemStack stack) {
        JsonElement data = ItemStack.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack).result().orElse(null);
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), name = stack.getHoverName().getString();
        StringBuilder words = new StringBuilder(id.substring(id.indexOf(':') + 1).replace('_', ' ')).append(' ').append(stack.getItemName().getString());
        for (Component line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)) words.append(' ').append(line.getString());
        List<Held> inside = new ArrayList<>();
        var box = stack.get(DataComponents.CONTAINER);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        Iterable<ItemStack> in = box != null ? box.stream().toList() : bundle != null ? bundle.items() : List.of();
        int i = 0;
        boolean filled = false;
        for (ItemStack s : in) {
            if (!s.isEmpty()) {
                inside.add(held(i, s));
                filled = true;
            }
            i++;
        }
        // The tooltip of a box lists the first few things in it: those are counted by themselves.
        if (filled) words = new StringBuilder(id.substring(id.indexOf(':') + 1).replace('_', ' ')).append(' ').append(name);
        String text = words.toString().toLowerCase(Locale.ROOT);
        return new Held(slot, id, stack.getCount(), name, data, text.length() > 700 ? text.substring(0, 700) : text, List.copyOf(inside));
    }

    // ------------------------------------------------------------ keeping them

    private void enter() {
        save();
        log = new StashLog();
        ender = null;
        stacks.clear();
        matches = List.of();
        version++;
        file = null;
        if (mc.level == null) return;
        dimension = UnityClient.get().session.dimension();
        Path folder = UnityClient.get().session.folder("chests");
        file = folder.resolve(Session.fileName(dimension) + ".json");
        log = StashLog.load(read(file));
        ender = StashLog.load(read(folder.resolve("ender.json"))).all().stream().findFirst().orElse(null);
    }

    private static JsonObject read(Path from) {
        JsonStore.Result r = JsonStore.read(from);
        if (r.state() == JsonStore.State.CORRUPT) UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "Remembered chests were damaged", "The file is kept as .corrupt, and a new one was started");
        return r.json();
    }

    private void changed() {
        dirty = true;
        version++;
    }

    private void save() {
        if (file == null) return;
        if (dirty) write(file, log.save());
        if (dirtyEnder && ender != null) {
            StashLog one = new StashLog();
            one.put(ender);
            write(file.resolveSibling("ender.json"), one.save());
        }
        dirty = dirtyEnder = false;
    }

    private static void write(Path to, JsonObject json) {
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException error) {
                UnityClient.LOG.error("Couldn't save the remembered chests", error);
            }
        });
    }

    // ------------------------------------------------------------ showing them

    private static Vec3 middle(Stash s) {
        return new Vec3((s.x() + s.x2()) / 2.0 + 0.5, s.y() + 0.5, (s.z() + s.z2()) / 2.0 + 0.5);
    }

    private void match() {
        String wanted = find.get().strip();
        if (wanted.length() < 2) {
            matches = List.of();
            looked = wanted;
            return;
        }
        if (wanted.equals(looked) && seen == version && clock % 40 != 0) return;
        looked = wanted;
        seen = version;
        Vec3 me = mc.player.position();
        List<Match> out = new ArrayList<>();
        for (Stash s : log.all()) {
            if (middle(s).distanceTo(me) > distance.get()) continue;
            int n = s.count(wanted);
            if (n > 0) out.add(new Match(s, n));
        }
        out.sort(Comparator.comparingDouble(m -> middle(m.stash).distanceToSqr(me)));
        matches = out.size() > MOST ? List.copyOf(out.subList(0, MOST)) : out;
    }

    private void draw(WorldCanvas c) {
        if (matches.isEmpty()) return;
        c.throughWalls(true);
        for (Match m : matches) {
            Stash s = m.stash;
            AABB box = new AABB(Math.min(s.x(), s.x2()), s.y(), Math.min(s.z(), s.z2()), Math.max(s.x(), s.x2()) + 1, s.y() + 1, Math.max(s.z(), s.z2()) + 1).inflate(0.02);
            c.fill(box, Theme.fade(color.argb(), 0.3f), Theme.fade(color.argb(), 0.12f));
            c.edges(box, 2, color.argb());
            if (tracer.get()) c.tracer(middle(s).x, middle(s).y, middle(s).z, 1.25f, color.argb(), 0.75f);
        }
    }

    /** What's in the chest you're looking at, beside the crosshair. */
    private void peek(Canvas c, float width, float height) {
        if (peek.get() == Peek.OFF || peek.get() == Peek.SNEAKING && !mc.player.isShiftKeyDown() || mc.screen != null || mc.level == null) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos at = hit.getBlockPos();
        Stash s = mc.level.getBlockState(at).getBlock() instanceof EnderChestBlock ? ender : log.at(at.getX(), at.getY(), at.getZ());
        if (s == null) return;
        int columns = s.size() == 5 ? 5 : s.size() == 9 ? 3 : Math.min(9, s.size()), rows = (s.size() + columns - 1) / columns;
        if (s.items().isEmpty()) rows = 0;
        float w = Math.max(96, columns * CELL + 10), h = 21 + rows * CELL + (rows == 0 ? 0 : 3), x = width / 2 + 16, y = Math.min(height - h - 4, Math.max(4, height / 2 + 12));
        x = Math.min(x, width - w - 4);
        c.glass(x, y, w, h, 7, Theme.fade(Theme.mix(Theme.background2(), Theme.panel(), 0.8f), 0.84f), Theme.fade(Theme.background(), 0.88f));
        c.strokeV(x, y, w, h, 7, 0.5f, Theme.veil(0.17f), Theme.veil(0.07f));
        String ago = Format.ago(s.time());
        c.textMid(Face.SEMIBOLD, 8, c.fit(Face.SEMIBOLD, 8, title(s), w - 20 - c.width(Face.REGULAR, 7, ago)), x + 7, y + 10, Theme.text());
        c.textRight(Face.REGULAR, 7, rows == 0 ? "empty, " + ago : ago, x + w - 7, y + 10, Theme.text2());
        if (rows > 0) for (int i = 0; i < s.size(); i++) c.rect(x + 5 + i % columns * CELL, y + 18 + i / columns * CELL, CELL - 1, CELL - 1, 2.5f, Theme.veil(0.045f));
        grid(c, s.items(), columns, x + 5, y + 18, CELL);
    }

    /** The items in their places. */
    public void grid(Canvas c, List<Held> items, int columns, float x, float y, float cell) {
        for (Held h : items) c.item(stack(h), x + h.slot() % columns * cell + 1, y + h.slot() / columns * cell + 1, cell - 2, true);
    }

    /** What to call one. */
    public static String title(Stash s) {
        return !s.name().isEmpty() ? s.name() : (s.x() != s.x2() || s.z() != s.z2() ? "Large " : "") + (s.x() != s.x2() || s.z() != s.z2() ? Format.block(s.kind()).toLowerCase(Locale.ROOT) : Format.block(s.kind()));
    }

    /** The item itself again, as far as it can still be read. */
    public ItemStack stack(Held h) {
        if (stacks.size() > 20_000) stacks.clear();
        return stacks.computeIfAbsent(h, k -> {
            ItemStack out = null;
            if (h.data() != null && mc.level != null) out = ItemStack.CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), h.data()).result().orElse(null);
            Identifier id = Identifier.tryParse(h.id());
            return out != null ? out : id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(id), Math.max(1, h.count()));
        });
    }

    // ------------------------------------------------------------ for the page

    /** Everything remembered here, the ender chest first. */
    public List<Stash> stashes() {
        List<Stash> out = new ArrayList<>();
        if (ender != null) out.add(ender);
        out.addAll(log.all());
        return out;
    }

    public int version() {
        return version;
    }

    public TextSetting search() {
        return find;
    }

    public void forget(Stash s) {
        if (s.ender()) {
            ender = null;
            write(file.resolveSibling("ender.json"), new StashLog().save());
            version++;
        } else if (log.remove(s)) changed();
    }

    /** How many chests hold what's looked for, among those marked. */
    public int found() {
        return matches.size();
    }

    @Override
    protected void onDisable() {
        save();
        menu = null;
    }

    @Override
    public String status() {
        int n = log.all().size() + (ender == null ? 0 : 1);
        return !matches.isEmpty() ? matches.size() + " with " + find.get().strip() : n == 0 ? null : n + " known";
    }
}

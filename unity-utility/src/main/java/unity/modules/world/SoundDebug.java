package unity.modules.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.world.sound.SoundBand;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;
import unity.utils.Format;
import unity.world.sound.EventSounds;
import unity.world.sound.SoundKind;
import unity.world.sound.SoundNames;
import unity.world.sound.SoundTrace;
import unity.world.sound.SoundTrace.By;
import unity.world.sound.SoundTrace.Heard;
import unity.world.sound.SoundTrace.Place;
import unity.world.sound.SoundTrace.Point;
import unity.world.sound.SoundTrace.Way;

/**
 * Every sound the server sends comes with the exact place it was made at, whatever is in between. This shows them there,
 * works out who made each, and joins what belongs together. It only knows what the server sent: most sounds go to
 * players within 16 blocks, broken blocks and the like to those within 64.
 */
@ModuleInfo(id = "sound-debug", name = "Sound Debug", category = Category.WORLD, icon = "audio-lines", since = "2.1", description = "Shows every sound the server sends right where it was made, through walls too: what it was, who made it or that nobody in view did, steps and digging as a path, and machines by their beat.")
public final class SoundDebug extends HudModule {
    private static final int QUEUED = 2000, MOST_BOXES = 150;
    private static final float ROW = 18, WIDE = 132;
    private final NumberSetting duration = add(new NumberSetting("Wave duration", "How long the rings expand before fading.", 1.5, 0.5, 5, 0.25, " s"));
    private final BoolSetting icons = add(new BoolSetting("Sound icons", "A small symbol in each history row instead of a dot.", false));
    private final BoolSetting walls = add(new BoolSetting("Waves through walls", "Draw the world rings, boxes and paths behind blocks.", true));
    private final BoolSetting waves = add(new BoolSetting("Sound waves", "Rings that spread from each sound.", true));
    private final NumberSetting scale = add(new NumberSetting("Wave size", "How wide the rings grow.", 100, 25, 200, 5, "%"));
    private final NumberSetting limit = add(new NumberSetting("Marker limit", "Maximum sound markers drawn in the world.", MOST_BOXES, 1, MOST_BOXES, 1, ""));
    private final BoolSetting horizontal = add(new BoolSetting("Horizontal range", "Ignore height when measuring the marker range.", false));
    private final NumberSetting minimum = add(new NumberSetting("Minimum distance", "Leave out world markers closer than this.", 0, 0, 128, 1, " m"));
    private final BoolSetting ground = add(new BoolSetting("Ground ripples", "Lay footstep rings flat on the ground.", false));
    private final BoolSetting quiet = add(new BoolSetting("Movement and use", "Only footsteps, building and interactions in the list and markers.", false));
    /** What doesn't have a colour of its own: nobody in view did it. */
    private static final int HIDDEN = 0xFFFF2E3E;
    private static final List<String> KINDS = Arrays.stream(SoundKind.values()).map(k -> k.label).toList();

    private final MultiSetting show = add(new MultiSetting("Show", "Whose sounds, or of what.", KINDS, Set.of(SoundKind.PLAYER.label, SoundKind.BUILD.label, SoundKind.USE.label, SoundKind.MACHINE.label, SoundKind.MOB.label)));
    private static final List<String> BANDS = Arrays.stream(SoundBand.values()).map(b -> b.label).toList();
    private final MultiSetting bands = add(new MultiSetting("Sound types", "Narrow the sources chosen in Show.", BANDS, Set.copyOf(BANDS)));
    private final BoolSetting custom = add(new BoolSetting("Type colours", "Colour markers by sound instead of source.", false));
    private final ColorSetting[] colors = Arrays.stream(SoundBand.values()).map(b ->
        add(Setting.when(custom::get, new ColorSetting(b.label + " colour", "Marker and list colour for " + b.label.toLowerCase(Locale.ROOT) + ".", b.color)))).toArray(ColorSetting[]::new);
    private final NumberSetting volume = add(new NumberSetting("Minimum volume", "Packet volume before distance falloff. Level events have no volume.", 0, 0, 2, 0.05, ""));
    private final NumberSetting floor = add(new NumberSetting("Minimum Y", "Lowest sound height in the list and markers.", -64, -64, 320, 1, ""));
    private final NumberSetting ceiling = add(new NumberSetting("Maximum Y", "Highest sound height in the list and markers.", 320, -64, 320, 1, ""));
    private final NumberSetting duplicate = add(new NumberSetting("Merge repeats", "Ignore the same sound from the same block within this time. Zero keeps every beat.", 0, 0, 500, 25, " ms"));
    private record Echo(String id, long block, By by) {}
    private final java.util.LinkedHashMap<Echo, Long> echoes = new java.util.LinkedHashMap<>();
    private final BoolSetting unseen = add(new BoolSetting("Hidden only", "Only those that nobody you can see has made.", false));
    private final BoolSetting own = add(new BoolSetting("Your own", "Sounds that you made yourself.", false));
    private final NumberSetting keep = add(new NumberSetting("Keep for", "How long each stays.", 20, 3, 300, 1, " s"));
    private final NumberSetting distance = add(new NumberSetting("Distance", "The server sends most sounds only up to 16 blocks away, and broken blocks up to 64.", 128, 8, 256, 8, " m"));
    private final BoolSetting names = add(new BoolSetting("Names", "Says what it was, in the world.", true));
    private final NumberSetting most = add(Setting.when(names::get, new NumberSetting("Most names", "Hidden ones first, then the nearest.", 14, 2, 60, 2, "")));
    private final BoolSetting mobs = add(Setting.when(names::get, new BoolSetting("Names for mobs", "Otherwise they only get a ring.", false)));
    private final BoolSetting paths = add(new BoolSetting("Paths", "Joins steps and broken blocks, and says which way they lead.", true));
    private final BoolSetting list = add(new BoolSetting("List", "The latest on the screen, each with an arrow to where it was. Move it in the HUD Editor.", true));
    private final NumberSetting rows = add(Setting.when(list::get, new NumberSetting("Rows", "How many the list has.", 4, 2, 14, 1, "")));
    private final TextSetting without = add(new TextSetting("Leave out", "Parts of names separated by commas, such as bat, piston.", "", 200));

    /** As it came in, before it's known who is around. */
    private record Raw(String id, String source, Block block, double x, double y, double z, int entity, boolean placed, boolean far, float volume) {}

    private static final int NO_ENTITY = Integer.MIN_VALUE;
    private final Queue<Raw> waiting = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pending = new AtomicInteger();
    private final SoundTrace trace = new SoundTrace();
    private List<Place> shown = List.of(), latest = List.of();
    private record Used(Vec3 place, long at) {}

    /** What you clicked, opened or broke last. */
    private volatile Used used;

    public SoundDebug() {
        super(0, 0.5715f);
        on(Events.WorldChange.class, e -> clear());
        on(Events.PacketIn.class, e -> packet(e.packet()));
        on(Events.PacketOut.class, e -> sent(e.packet()));
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (names.get()) label(e.labels());
        });
    }

    // ------------------------------------------------------------ hearing

    /** Runs on the network thread. */
    private void packet(Packet<?> packet) {
        switch (packet) {
            case ClientboundBundlePacket bundle -> bundle.subPackets().forEach(this::packet);
            case ClientboundSoundPacket p when p.getVolume() > 0 -> wait(new Raw(p.getSound().value().location().getPath(), p.getSource().getName(), null, p.getX(), p.getY(), p.getZ(), NO_ENTITY, true, false, p.getVolume()));
            case ClientboundSoundEntityPacket p when p.getVolume() > 0 -> wait(new Raw(p.getSound().value().location().getPath(), p.getSource().getName(), null, 0, 0, 0, p.getId(), false, false, p.getVolume()));
            case ClientboundExplodePacket p -> wait(new Raw(p.explosionSound().value().location().getPath(), "block", null, p.center().x, p.center().y, p.center().z, NO_ENTITY, true, false, Float.NaN));
            case ClientboundLevelEventPacket p -> {
                String id;
                Block block = null;
                if (p.getType() == LevelEvent.PARTICLES_DESTROY_BLOCK) {
                    BlockState state = Block.stateById(p.getData());
                    if (state.isAir()) return;
                    block = state.getBlock();
                    id = state.getSoundType().getBreakSound().location().getPath();
                } else id = EventSounds.of(p.getType());
                BlockPos at = p.getPos();
                if (id != null) wait(new Raw(id, id.startsWith("entity.") ? "hostile" : "block", block, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, NO_ENTITY, true, p.isGlobalEvent(), Float.NaN));
            }
            default -> {}
        }
    }

    private void wait(Raw raw) {
        // Something could flood this while the game is held up.
        if (raw.id.isEmpty() || raw.id.endsWith("empty") && !raw.id.contains(".") || pending.get() >= QUEUED) return;
        pending.incrementAndGet();
        waiting.add(raw);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        remember(now);
        for (Raw raw; (raw = waiting.poll()) != null; ) {
            pending.decrementAndGet();
            if (raw.volume < volume.get()) continue;
            Heard h = heard(raw, now);
            if (h != null && !duplicate(h)) {
                trace.add(h);
                if (placed(h)) unity.UnityClient.get().events.post(h);
            }
        }
        trace.forget(now - (long) (keep.get() * 1000));
        Vec3 at = mc.player.position();
        double reach = distance.get() * distance.get(), inner = minimum.get() * minimum.get();
        shown = trace.places().stream().filter(p -> {
            Heard h = p.last;
            if (!placed(h) || !wanted(h)) return false;
            double dist = at.distanceToSqr(h.x(), horizontal.get() ? at.y : h.y(), h.z());
            return dist >= inner && dist <= reach;
        })
            .sorted(Comparator.comparing((Place p) -> p.last.by() != By.SOMEBODY || p.machine()).thenComparingDouble(p -> at.distanceToSqr(p.last.x(), p.last.y(), p.last.z()))).limit(limit.i()).toList();
        latest = trace.recent(200).stream().filter(p -> wanted(p.last)).limit(rows.i()).toList();
    }

    /** What you use or break yourself you hear as well. Runs wherever the packet is sent. */
    private void sent(Packet<?> packet) {
        BlockPos at = switch (packet) {
            case ServerboundUseItemOnPacket p -> p.getHitResult().getBlockPos();
            case ServerboundPlayerActionPacket p when p.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK || p.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK -> p.getPos();
            default -> null;
        };
        if (at != null) used = new Used(Vec3.atCenterOf(at), System.currentTimeMillis());
    }

    /** As long as it's open, or being broken, it's still yours: a chest closes long after it was clicked. */
    private void remember(long now) {
        Used last = used;
        if (last != null && now - last.at < 1500 && (mc.screen instanceof AbstractContainerScreen<?> || mc.gameMode != null && mc.gameMode.isDestroying())) used = new Used(last.place, now);
    }

    private Heard heard(Raw raw, long now) {
        double x = raw.x, y = raw.y, z = raw.z;
        Entity entity = raw.entity == NO_ENTITY ? null : mc.level.getEntity(raw.entity);
        if (entity != null) {
            x = entity.getX();
            y = entity.getY() + entity.getBbHeight() / 2;
            z = entity.getZ();
        } else if (!raw.placed) x = y = z = Double.NaN;
        // To another dimension the server sends it without a direction, right where you are.
        boolean far = raw.far && mc.player.distanceToSqr(x, y, z) > 30 * 30;
        if (raw.far && mc.player.distanceToSqr(x, y, z) < 4) x = y = z = Double.NaN;
        SoundKind kind = SoundKind.of(raw.id, raw.source);
        var event = mc.getSoundManager().getSoundEvent(Identifier.withDefaultNamespace(raw.id));
        String name = SoundNames.of(raw.id, event == null || event.getSubtitle() == null ? null : event.getSubtitle().getString(), raw.block == null ? null : raw.block.getName().getString());
        if (skipped(raw.id, name)) return null;
        By by;
        String who = null;
        if (entity == mc.player || entity == null && !Double.isNaN(x) && mine(kind, x, y, z, now)) by = By.YOU;
        else if (kind == SoundKind.MACHINE || kind == SoundKind.WORLD) by = By.NOBODY;
        else {
            Entity near = entity != null ? entity : Double.isNaN(x) ? null : beside(raw.id, kind, x, y, z);
            by = near instanceof Player ? By.PLAYER : near != null ? By.MOB : kind == SoundKind.MOB || far ? By.NOBODY : By.SOMEBODY;
            if (near != null) who = near instanceof Player p ? p.getGameProfile().name() : near.getType().getDescription().getString();
        }
        return new Heard(now, raw.id, kind, name, by, who, x, y, z, far);
    }

    private boolean skipped(String id, String name) {
        if (without.get().isBlank()) return false;
        String all = (id + " " + name).toLowerCase(Locale.ROOT);
        for (String part : without.get().toLowerCase(Locale.ROOT).split(",")) if (!part.isBlank() && all.contains(part.strip())) return true;
        return false;
    }

    private boolean mine(SoundKind kind, double x, double y, double z, long now) {
        double side = kind == SoundKind.PLAYER || kind == SoundKind.BUILD || kind == SoundKind.USE ? 1.4 : 0.6;
        AABB body = mc.player.getBoundingBox().inflate(side);
        Used last = used;
        return kind != SoundKind.MOB && body.contains(x, y, z) || last != null && now - last.at < 1500 && last.place.distanceToSqr(x, y, z) < 2 * 2;
    }

    /** Who stands where it came from. */
    private static Entity beside(String id, SoundKind kind, double x, double y, double z) {
        // One plays where its feet are, the other wherever an arm reaches.
        double reach = kind == SoundKind.MOB ? 3 : id.endsWith(".step") ? 2.5 : 6.5, best = reach * reach;
        Entity out = null;
        if (kind != SoundKind.MOB) for (Player p : mc.level.players()) {
            double away = p.distanceToSqr(x, y, z);
            if (p == mc.player || away >= best) continue;
            best = away;
            out = p;
        }
        if (out != null) return out;
        // Mobs walk through doors, over plates and across fields. Nothing else of that kind is theirs.
        boolean theirs = kind == SoundKind.MOB || id.matches("block\\.[a-z_]*(door|gate|pressure_plate|tripwire|crop|crops|wart|farmland|turtle_egg|grass)\\..*");
        if (!theirs) return null;
        best = 9;
        for (Entity e : mc.level.getEntities(mc.player, new AABB(x - 3, y - 3, z - 3, x + 3, y + 3, z + 3), e -> e instanceof LivingEntity && !(e instanceof Player))) {
            double away = e.distanceToSqr(x, y, z);
            if (away >= best) continue;
            best = away;
            out = e;
        }
        return out;
    }

    private static boolean placed(Heard h) {
        return !Double.isNaN(h.x());
    }

    private boolean duplicate(Heard h) {
        if (duplicate.i() == 0 || !placed(h) || h.far()) return false;
        Echo key = new Echo(h.id(), BlockPos.containing(h.x(), h.y(), h.z()).asLong(), h.by());
        Long previous = echoes.get(key);
        if (previous != null && h.time() - previous < duplicate.i()) return true;
        echoes.remove(key);
        echoes.put(key, h.time());
        if (echoes.size() > 512) echoes.pollFirstEntry();
        return false;
    }

    private boolean wanted(Heard h) {
        if (placed(h) && !h.far() && (h.y() < floor.get() || h.y() > ceiling.get())) return false;
        if (!bands.has(SoundBand.of(h.id(), h.kind()).label)) return false;
        if (quiet.get() && !h.id().endsWith(".step") && h.kind() != SoundKind.BUILD && h.kind() != SoundKind.USE) return false;
        return show.has(h.kind().label) && (h.by() != By.YOU || own.get()) && (!unseen.get() || h.by() == By.SOMEBODY);
    }

    // ------------------------------------------------------------ in the world

    private int color(Place p) {
        if (custom.get()) return colors[SoundBand.of(p.last.id(), p.last.kind()).ordinal()].argb();
        return p.last.by() == By.SOMEBODY && !p.machine() ? HIDDEN : p.last.kind().color;
    }

    private float left(long time, long now) {
        float f = 1 - (now - time) / (keep.f() * 1000);
        return Math.max(0, Math.min(1, f * 1.6f));
    }

    private void draw(WorldCanvas c) {
        long now = System.currentTimeMillis();
        c.throughWalls(walls.get());
        if (paths.get()) for (Way w : trace.ways()) if (w.points.size() > 1 && (w.by != By.YOU || own.get()) && (!unseen.get() || w.by == By.SOMEBODY)) way(c, w, now);
        Vector3f up = c.up(), side = c.left();
        Vector3f north = new Vector3f(0, 0, -1), east = new Vector3f(1, 0, 0);
        for (Place p : shown) {
            Heard h = p.last;
            int color = color(p);
            float strength = left(h.time(), now) * (h.by() == By.SOMEBODY || h.kind() != SoundKind.MOB ? 1 : 0.6f);
            boolean step = h.id().endsWith(".step");
            if (!step && !h.far() && h.kind() != SoundKind.MOB) {
                double r = h.kind() == SoundKind.PLAYER ? 0.16 : 0.5;
                AABB box = h.kind() == SoundKind.PLAYER ? new AABB(h.x() - r, h.y() - r, h.z() - r, h.x() + r, h.y() + r, h.z() + r) : new AABB(BlockPos.containing(h.x(), h.y(), h.z())).inflate(0.02);
                c.fill(box, Theme.fade(color, 0.22f * strength), Theme.fade(color, 0.08f * strength));
                c.corners(box, 0.35f, 1.75f, Theme.fade(color, strength));
            }
            // Rings spread out from it, like the sound does.
            float age = (now - h.time()) / (duration.f() * 1000);
            boolean flat = step && ground.get();
            if (!waves.get() || age >= 1) continue;
            for (int i = 0; i < 3; i++) {
                float t = age * 1.35f - i * 0.17f;
                if (t > 0 && t < 1) ring(c, h.x(), h.y() + (flat ? 0.04 : 0), h.z(), flat ? north : up, flat ? east : side, 0.15 + scale.get() / 100 * (h.far() ? 5 : 1.7) * (1 - (1 - t) * (1 - t)), 2.2f - t, Theme.fade(color, (1 - t) * strength));
            }
        }
    }

    private static void ring(WorldCanvas c, double x, double y, double z, Vector3f up, Vector3f side, double radius, float width, int color) {
        final int n = 28;
        double px = 0, py = 0, pz = 0;
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n, u = Math.cos(a) * radius, s = Math.sin(a) * radius;
            double qx = x + up.x * u + side.x * s, qy = y + up.y * u + side.y * s, qz = z + up.z * u + side.z * s;
            if (i > 0) c.line(px, py, pz, qx, qy, qz, width, color);
            px = qx;
            py = qy;
            pz = qz;
        }
    }

    private void way(WorldCanvas c, Way w, long now) {
        int color = w.by == By.SOMEBODY ? HIDDEN : w.digging ? SoundKind.BUILD.color : SoundKind.PLAYER.color;
        Point before = null;
        for (Point p : w.points) {
            float strength = left(p.time(), now);
            double y = p.y() + (w.digging ? 0 : 0.06);
            if (before != null) c.line(before.x(), before.y() + (w.digging ? 0 : 0.06), before.z(), p.x(), y, p.z(), 2.5f, Theme.fade(color, 0.75f * left(before.time(), now)), Theme.fade(color, 0.75f * strength));
            if (!w.digging) c.sheet(p.x() - 0.14, y, p.z() - 0.14, 0.28, Theme.fade(color, 0.5f * strength), Theme.fade(color, strength));
            before = p;
        }
    }

    private void label(WorldLabels labels) {
        int left = most.i();
        long now = System.currentTimeMillis();
        List<Way> leading = new ArrayList<>();
        if (paths.get()) for (Way w : trace.ways()) {
            if (w.points.size() < 4 || now - w.end().time() > 8000 || w.by == By.YOU && !own.get() || unseen.get() && w.by != By.SOMEBODY) continue;
            leading.add(w);
            Point p = w.end();
            labels.add(w, p.x(), p.y() + 1.6, p.z(), w.title(), w.by == By.SOMEBODY ? "nobody in view" : null, w.by == By.SOMEBODY ? HIDDEN : SoundKind.PLAYER.color, WorldLabels.Mark.RING, 1, 1);
        }
        for (Place p : shown) {
            Heard h = p.last;
            if (left <= 0) break;
            if (h.kind() == SoundKind.MOB && !mobs.get()) continue;
            // The path says it already.
            boolean onWay = (h.id().endsWith(".step") || h.id().endsWith(".break")) && leading.stream().anyMatch(w -> w.points.stream().anyMatch(q -> Math.abs(q.x() - h.x()) + Math.abs(q.y() - h.y()) + Math.abs(q.z() - h.z()) < 0.6));
            if (onWay) continue;
            left--;
            labels.add(p, h.x(), h.y() + (h.kind() == SoundKind.PLAYER ? 0.5 : 0.9), h.z(), title(p), detail(p), color(p), WorldLabels.Mark.DOT, 0.85f, h.by() == By.SOMEBODY ? 1 : 2, !h.far());
        }
    }

    private static String title(Place p) {
        return p.count == 1 ? p.last.name() : p.last.name() + " x" + p.count;
    }

    private static String detail(Place p) {
        Heard h = p.last;
        if (p.machine()) return "a machine, every " + Format.number(p.every() / 1000.0, 1) + " s";
        if (h.far()) return "far off, this way";
        return switch (h.by()) {
            case SOMEBODY -> "nobody in view";
            case PLAYER, MOB -> h.who();
            case YOU -> "you";
            case NOBODY -> !placed(h) ? "somewhere" : h.kind() == SoundKind.MOB ? "not in view" : null;
        };
    }

    // ------------------------------------------------------------ the list

    @Override
    protected boolean hasContent() {
        return list.get() && !latest.isEmpty();
    }

    @Override
    protected boolean fadesOut() {
        return true;
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    private record Row(String icon, String name, String detail, int color, long time, double away, double angle) {}

    private List<Row> lines(boolean preview) {
        long now = System.currentTimeMillis();
        if (preview && latest.isEmpty()) return List.of(new Row("package", "Chest opens", "nobody in view \u00b7 y -38", HIDDEN, now - 400, 14, 0.6), new Row("pickaxe", "Deepslate broken x12", "nobody in view \u00b7 y -41", HIDDEN, now - 1500, 22, 0.9), new Row("move-3d", "Piston moves x30", "a machine, every 1.0 s", SoundKind.MACHINE.color, now - 3000, 9, -2));
        List<Row> out = new ArrayList<>();
        var camera = mc.gameRenderer.getMainCamera();
        for (Place p : latest) {
            Heard h = p.last;
            String detail = detail(p);
            if (placed(h) && !h.far()) detail = (detail == null ? "" : detail + " \u00b7 ") + "y " + (int) Math.floor(h.y());
            double dx = h.x() - camera.position().x, dz = h.z() - camera.position().z;
            // Clockwise from straight ahead.
            double angle = !placed(h) || Math.hypot(dx, dz) < 1 ? Double.NaN : Math.atan2(-dx, dz) - Math.toRadians(camera.yRot());
            out.add(new Row(SoundBand.of(h.id(), h.kind()).icon(), title(p), detail == null ? "" : detail, color(p), h.time(), !placed(h) || h.far() ? -1 : mc.player.position().distanceTo(new Vec3(h.x(), h.y(), h.z())), angle));
        }
        return out;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        int n = lines(preview).size();
        // While it fades out it keeps its last size.
        if (n == 0 && height > 0) return;
        width = WIDE + pad() * 2;
        height = HEADING + n * ROW + pad() - 1;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        List<Row> all = lines(preview);
        long now = System.currentTimeMillis();
        heading(c, "audio-lines", "Sounds", all.isEmpty() ? "" : String.valueOf(preview ? all.size() : trace.places().stream().filter(p -> wanted(p.last)).count()));
        float y = HEADING + ROW / 2 - 1;
        for (Row r : all) {
            float x = pad() + 4, fresh = Math.max(0, 1 - (now - r.time) / 700f), faint = 0.45f + 0.55f * Math.max(0, 1 - (now - r.time) / (keep.f() * 1000));
            if (fresh > 0) c.glow(x, y, 9, Theme.fade(r.color, 0.5f * fresh));
            if (icons.get()) c.icon(r.icon, x, y, 8, Theme.fade(r.color, faint));
            else c.circle(x, y, 2 + fresh * 0.8f, Theme.fade(r.color, faint));
            float right = width - pad() - 1;
            if (!Double.isNaN(r.angle)) arrow(c, right - 4, y, (float) r.angle, Theme.fade(r.color, faint));
            String away = r.away < 0 ? "" : Format.distance(r.away);
            c.textRight(face(), 7.5f, away, right - 11, y, Theme.fade(text(), faint));
            float room = right - 15 - c.width(face(), 7.5f, away) - (x + 7);
            c.textMid(Face.SEMIBOLD, 7.5f, c.fit(Face.SEMIBOLD, 7.5f, r.name, room), x + 7, y - 3.7f, Theme.fade(text(), faint));
            c.textMid(Face.REGULAR, 6.5f, c.fit(Face.REGULAR, 6.5f, r.detail, room), x + 7, y + 4.2f, Theme.fade(label(), faint));
            y += ROW;
        }
    }

    /** Points up for straight ahead. */
    private static void arrow(Canvas c, float x, float y, float angle, int color) {
        float s = (float) Math.sin(angle), k = (float) Math.cos(angle);
        float[] tip = {x + s * 4, y - k * 4}, left = {x - k * 2.8f - s * 3, y - s * 2.8f + k * 3}, right = {x + k * 2.8f - s * 3, y + s * 2.8f + k * 3}, notch = {x - s * 1.4f, y + k * 1.4f};
        c.wedge(tip[0], tip[1], left[0], left[1], notch[0], notch[1], 0.5f, color);
        c.wedge(tip[0], tip[1], notch[0], notch[1], right[0], right[1], 0.5f, color);
    }

    // ------------------------------------------------------------ asked by others

    /** What's heard and wanted now, hidden ones first. */
    public List<Place> shown() {
        return shown;
    }

    public List<Way> ways() {
        return trace.ways();
    }

    private void clear() {
        echoes.clear();
        waiting.clear();
        pending.set(0);
        trace.clear();
        shown = latest = List.of();
        used = null;
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @Override
    public String status() {
        long hidden = shown.stream().filter(p -> p.last.by() == By.SOMEBODY && !p.machine()).count();
        return hidden > 0 ? hidden + " hidden" : shown.isEmpty() ? null : String.valueOf(shown.size());
    }
}

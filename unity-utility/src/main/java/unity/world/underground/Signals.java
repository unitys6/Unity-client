package unity.world.underground;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.utils.Format;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.ChunkComparison;
import unity.world.analysis.Nature;
import unity.world.chunks.ChunkCapture;

/**
 * Listens to what the server sends anyway and Minecraft shows only in passing: mining progress, blocks used,
 * sounds, changed blocks, dropped items, and chest lists. It only reads: nothing is sent, changed or held
 * back. Whatever happens beside a player in view (you included) is theirs, and isn't a clue.
 */
final class Signals {
    /** What happens this near to somebody in view is theirs. In the open they also throw and shoot, and are gone sooner. */
    private static final double BESIDE = 7, IN_SIGHT = 32;
    private static final int KNOWN_CHUNKS = 6000;
    /** More changes than this in one chunk within a tick, where the ground was held back, are the server showing it. */
    private static final int BURST = 4;

    private record Raw(Clue.Kind kind, double x, double y, double z, int entity, Block block, float confidence, String detail) {}

    /** A sound can be here before the teleport that belongs to it, so what's heard is judged this many ticks later. */
    private static final int PATIENCE = 12;
    /** Where you were in the last ticks counts as well. */
    private static final int STEPS = 40;

    private record Held(Raw raw, int due) {}

    private record Listed(BlockPos pos, BlockEntityType<?> type) {}

    private final Consumer<Clue> out, open;
    private final Queue<Raw> waiting = new ConcurrentLinkedQueue<>();
    /** How many wait. The queue would count itself from end to end, and a big machine asks thousands of times a tick. */
    private final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.ArrayDeque<Held> held = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<Vec3> steps = new java.util.ArrayDeque<>();
    private int clock;
    private final Set<Integer> objects = new HashSet<>();
    private final Map<Long, Shown> shown = new java.util.HashMap<>();
    /**
     * The block entities a chunk came with, cut down to the ones that don't fit at the first look. The list is read as
     * soon as it's here, and the chunk's blocks change a moment later. Until then the new list would be held against the
     * old blocks, so it waits.
     */
    private static final class Lists {
        List<Listed> now = List.of(), next;
    }

    private final Map<Long, Lists> listed = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Lists> eldest) {
            return size() > KNOWN_CHUNKS;
        }
    };

    /** @param open gets what happens above the ground where nobody is in view */
    Signals(Consumer<Clue> out, Consumer<Clue> open) {
        this.out = out;
        this.open = open;
    }

    void reset() {
        waiting.clear();
        pending.set(0);
        held.clear();
        steps.clear();
        objects.clear();
        shown.clear();
    }

    /** Runs on the network thread. */
    void packet(Packet<?> packet) {
        switch (packet) {
            case ClientboundBundlePacket bundle -> bundle.subPackets().forEach(this::packet);
            case ClientboundLevelChunkWithLightPacket chunk -> {
                List<Listed> found = new ArrayList<>();
                chunk.getChunkData().getBlockEntitiesTagsConsumer(chunk.getX(), chunk.getZ()).accept((pos, type, tag) -> found.add(new Listed(pos.immutable(), type)));
                synchronized (listed) {
                    listed.computeIfAbsent(ChunkPos.asLong(chunk.getX(), chunk.getZ()), k -> new Lists()).next = found;
                }
            }
            case ClientboundBlockDestructionPacket p when p.getProgress() >= 0 && p.getProgress() < 10 ->
                add(Clue.Kind.BREAKING, p.getPos(), p.getId(), null, 1, "The server is showing cracks in a block, made by someone (entity " + p.getId() + ") who isn't in view.");
            case ClientboundBlockEventPacket p -> used(p);
            case ClientboundLevelEventPacket p when p.getType() == LevelEvent.PARTICLES_DESTROY_BLOCK -> {
                BlockState state = Block.stateById(p.getData());
                BlockTraits.Traits traits = BlockTraits.of(ChunkCapture.id(state.getBlock()));
                // Farms break melons and bamboo all day.
                if (traits.space() == BlockTraits.Space.SOLID && ChunkComparison.matters(ChunkCapture.id(state.getBlock()), "minecraft:air")) add(Clue.Kind.BROKEN, p.getPos(), 0, null, 0.9f, "Somebody or something broke " + name(state.getBlock()) + ".");
            }
            case ClientboundSoundPacket p -> sound(p);
            default -> {}
        }
    }

    private void used(ClientboundBlockEventPacket p) {
        String id = BuiltInRegistries.BLOCK.getKey(p.getBlock()).getPath();
        // For lids the second number is how many players have it open.
        boolean lid = id.contains("chest") || id.contains("shulker_box");
        if (lid && p.getB1() > 0) add(Clue.Kind.USED, p.getPos(), 0, null, 1, Format.block(id) + " is open" + (p.getB1() > 1 ? ", by " + p.getB1() + " players" : "") + ". Only players open these.");
        else if (id.contains("piston")) add(Clue.Kind.USED, p.getPos(), 0, p.getBlock(), 0.4f, "A piston moved here, and the server didn't send one. Machines run by themselves, but somebody built it.");
        else if (id.equals("bell") || id.equals("note_block")) add(Clue.Kind.USED, p.getPos(), 0, null, 0.5f, Format.block(id) + " was rung.");
    }

    private void sound(ClientboundSoundPacket p) {
        String id = p.getSound().value().location().getPath();
        // Pillagers have crossbows.
        if (id.startsWith("item.") && (p.getSource() == SoundSource.HOSTILE || p.getSource() == SoundSource.NEUTRAL)) return;
        float sure;
        if (p.getSource() == SoundSource.PLAYERS || id.startsWith("entity.player.")) sure = 1;
        else if (id.startsWith("item.") || id.startsWith("entity.ender_pearl.") || id.startsWith("entity.firework_rocket.")) sure = 0.9f;
        else if (id.matches("block\\.(chest|ender_chest|barrel|shulker_box|anvil|smithing_table|grindstone|enchantment_table|respawn_anchor|beacon|cartography_table|stonecutter|loom)\\..*")) sure = 0.85f;
        else if (id.matches("block\\.[a-z_]*(door|gate|button|lever|pressure_plate)\\..*") || id.startsWith("entity.tnt.") || id.equals("entity.generic.explode")) sure = 0.4f;
        else return;
        wait(new Raw(Clue.Kind.SOUND, p.getX(), p.getY(), p.getZ(), 0, null, sure, "The server played \"" + id.replace('.', ' ').replace('_', ' ') + "\" with nobody in view beside it."));
    }

    private void wait(Raw raw) {
        // Something could flood this while the game is held up.
        if (pending.get() >= 4000) return;
        pending.incrementAndGet();
        waiting.add(raw);
    }

    private void add(Clue.Kind kind, BlockPos pos, int entity, Block block, float sure, String detail) {
        wait(new Raw(kind, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, entity, block, sure, detail));
    }

    /**
     * On the client thread, before the change is made.
     *
     * @param unknown whether what was here before was held back, so the "before" of the change means nothing
     */
    void changed(Events.BlockChange e, boolean unknown) {
        // Many at once is the server showing the ground, not somebody at work.
        List<Raw> into = unknown ? shown.computeIfAbsent(ChunkPos.asLong(e.pos()), k -> new Shown()).add() : null;
        String before = ChunkCapture.id(e.before().getBlock()), after = ChunkCapture.id(e.after().getBlock());
        if (Nature.change(before, after, unknown, () -> ChunkCapture.wet(UnityClient.mc().level, e.pos()))) return;
        BlockTraits.Traits was = BlockTraits.of(before), is = BlockTraits.of(after);
        // Water that ran in there is sent as rock as well, so what became of the place isn't known.
        if (is.space() != BlockTraits.Space.OPEN && UnityClient.get().world.covers(e.pos())) return;
        float sure = is.placed() >= 0.3f ? 1 : was.ore() != null || was.placed() >= 0.3f ? 0.9f : is.space() == BlockTraits.Space.SOLID ? 0.6f : 0.5f;
        String detail = is.space() == BlockTraits.Space.OPEN ? name(e.before().getBlock()) + " was removed." : was.space() == BlockTraits.Space.OPEN ? name(e.after().getBlock()) + " was placed." : name(e.before().getBlock()) + " became " + name(e.after().getBlock()) + ".";
        if (unknown && is.space() == BlockTraits.Space.OPEN) {
            // What was there wasn't sent. Gravel that fell looks just the same.
            sure = 0.2f;
            detail = "Something was removed here. The ground is hidden, so what it was isn't known.";
        }
        if (into == null) add(Clue.Kind.CHANGED, e.pos(), 0, null, sure, detail);
        else if (into.size() <= BURST) into.add(new Raw(Clue.Kind.CHANGED, e.pos().getX() + 0.5, e.pos().getY() + 0.5, e.pos().getZ() + 0.5, 0, null, sure, detail));
    }

    /** Changes of one tick, in one chunk, where the ground was held back. */
    private static final class Shown {
        int count;
        final List<Raw> raws = new ArrayList<>();

        List<Raw> add() {
            count++;
            return raws;
        }
    }

    void tick(ClientLevel level, boolean second) {
        for (Shown s : shown.values()) if (s.count <= BURST) s.raws.forEach(this::wait);
        shown.clear();
        clock++;
        steps.add(UnityClient.mc().player.position());
        if (steps.size() > STEPS) steps.poll();
        List<Raw> now = new ArrayList<>();
        for (Raw raw; (raw = waiting.poll()) != null; ) {
            pending.decrementAndGet();
            if (raw.kind != Clue.Kind.SOUND && raw.kind != Clue.Kind.USED) now.add(raw);
            else if (!beside(level, raw.x, raw.y, raw.z, reach(level, raw)) && held.size() < 4000) held.add(new Held(raw, clock + PATIENCE));
        }
        while (!held.isEmpty() && held.peek().due <= clock) {
            Raw raw = held.poll().raw;
            double near = reach(level, raw);
            if (steps.stream().noneMatch(at -> at.distanceToSqr(raw.x, raw.y, raw.z) < near * near)) now.add(raw);
        }
        for (Raw raw : now) {
            if (!hidden(level, raw.x, raw.y, raw.z)) {
                above(level, raw);
                continue;
            }
            if (golem(level, raw)) continue;
            boolean change = raw.kind == Clue.Kind.CHANGED || raw.kind == Clue.Kind.BROKEN;
            if (change && UnityClient.get().world.hides(pos(raw))) continue;
            if (change && !unity.world.analysis.Depth.counts((int) Math.floor(raw.y), level.getMinY())) continue;
            BlockPos pos = BlockPos.containing(raw.x, raw.y, raw.z);
            float sure = raw.confidence;
            // A machine in plain sight is no news.
            if (raw.block != null && machine(level.getBlockState(pos).getBlock())) continue;
            if (raw.kind == Clue.Kind.BREAKING) {
                Entity by = level.getEntity(raw.entity);
                if (by instanceof Player) continue;
                // Zombies break doors, and show up here just the same.
                if (by != null || level.getBlockState(pos).getBlock() instanceof DoorBlock) sure = 0.15f;
            }
            out.accept(clue(raw.kind, pos, sure, raw.detail));
        }
        if (!second) return;
        Set<Integer> here = new HashSet<>();
        for (Entity entity : level.entitiesForRendering()) {
            float sure;
            if (entity instanceof ThrownEnderpearl) sure = 1;
            else if (entity instanceof PrimedTnt) sure = 0.8f;
            else if (entity instanceof ItemEntity item) {
                // Water takes plants along, gravel breaks on torches, mobs die.
                if (Nature.litter(BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).toString())) continue;
                // An explosion can leave things as well, so one item alone isn't enough to go by.
                sure = 0.4f;
            }
            else continue;
            here.add(entity.getId());
            if (objects.contains(entity.getId()) || !hidden(level, entity.getX(), entity.getY(), entity.getZ())) continue;
            String what = entity instanceof ItemEntity item ? item.getItem().getHoverName().getString() + " is lying here. Nature seldom leaves that." : "A " + entity.getType().getDescription().getString().toLowerCase(java.util.Locale.ROOT) + " is here.";
            out.accept(clue(Clue.Kind.ITEM, entity.blockPosition(), sure, what));
        }
        objects.clear();
        objects.addAll(here);
    }

    /** Only what takes a player for sure: up here animals, villagers, weather and farms do a lot. */
    private void above(ClientLevel level, Raw raw) {
        boolean theirs = switch (raw.kind) {
            case USED -> raw.block == null && raw.confidence == 1;
            case SOUND -> raw.confidence == 1;
            case CHANGED -> raw.confidence >= 0.9f;
            case BREAKING -> level.getEntity(raw.entity) == null && !(level.getBlockState(pos(raw)).getBlock() instanceof DoorBlock);
            default -> false;
        };
        if (!theirs || beside(level, raw.x, raw.y, raw.z, IN_SIGHT) || golem(level, raw)) return;
        open.accept(clue(raw.kind, pos(raw), 0.8f, raw.detail));
    }

    /** Copper golems open chests all by themselves. */
    private static boolean golem(ClientLevel level, Raw raw) {
        return (raw.kind == Clue.Kind.USED || raw.kind == Clue.Kind.SOUND) && !level.getEntitiesOfClass(CopperGolem.class, AABB.ofSize(new Vec3(raw.x, raw.y, raw.z), 8, 8, 8)).isEmpty();
    }

    private static boolean beside(ClientLevel level, double x, double y, double z, double near) {
        for (Player player : level.players()) if (player.distanceToSqr(x, y, z) < near * near) return true;
        return false;
    }

    private static BlockPos pos(Raw raw) {
        return BlockPos.containing(raw.x, raw.y, raw.z);
    }

    private static boolean machine(Block block) {
        return ChunkCapture.id(block).contains("piston");
    }

    private static Clue clue(Clue.Kind kind, BlockPos pos, float sure, String detail) {
        return new Clue(kind, System.currentTimeMillis(), UnityClient.get().session.dimension(), pos.getX(), pos.getY(), pos.getZ(), sure, 1, detail);
    }

    /** How near to somebody in view this would be theirs. */
    private static double reach(ClientLevel level, Raw raw) {
        return below(level, raw.x, raw.y, raw.z) ? BESIDE : IN_SIGHT;
    }

    /** Below the ground, and not beside anybody in view. */
    private static boolean hidden(ClientLevel level, double x, double y, double z) {
        return below(level, x, y, z) && !beside(level, x, y, z, BESIDE);
    }

    /** The End is dark, but open to the sky all the same. */
    private static boolean below(ClientLevel level, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!level.dimensionType().hasCeiling()) {
            boolean loaded = level.getChunkSource().hasChunk(bx >> 4, bz >> 4);
            int ground = loaded ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) : 50;
            return y <= ground - 4;
        }
        return true;
    }

    /** The blocks of a chunk are here now. Client thread. */
    void loaded(LevelChunk chunk) {
        synchronized (listed) {
            Lists lists = listed.get(chunk.getPos().toLong());
            if (lists == null || lists.next == null) return;
            lists.now = lists.next;
            lists.next = null;
        }
    }

    /** Listed block entities whose block isn't there. Called on the client thread when a chunk is copied. */
    List<ChunkExtras.Orphan> orphans(LevelChunk chunk) {
        Lists lists;
        List<Listed> all;
        synchronized (listed) {
            lists = listed.get(chunk.getPos().toLong());
            all = lists == null ? List.of() : lists.now;
        }
        if (all.isEmpty()) return List.of();
        List<Listed> odd = all.stream().filter(l -> !l.type.isValid(chunk.getBlockState(l.pos))).toList();
        // The rest did fit. If their blocks go later that's ordinary, so they're not looked at again.
        synchronized (listed) {
            lists.now = odd;
        }
        return odd.stream().map(l -> new ChunkExtras.Orphan(l.pos.getX(), l.pos.getY(), l.pos.getZ(), String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(l.type)).replaceAll(".*:", ""))).toList();
    }

    private static String name(Block block) {
        return Format.block(BuiltInRegistries.BLOCK.getKey(block).getPath());
    }

}

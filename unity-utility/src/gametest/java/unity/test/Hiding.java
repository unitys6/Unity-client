package unity.test;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** A server that sends nothing real from {@link #TOP} down, more or less thoroughly. */
public final class Hiding {
    public static final int TOP = 9;

    public enum Mode {
        NOTHING,
        /** The blocks are left out. Light and the list of chests go out as always. */
        BLOCKS,
        /** The list of chests is cleaned as well. */
        BLOCKS_AND_CHESTS,
        /** Nothing from below is sent in any form. */
        EVERYTHING,
        /** Solid rock in place of everything from below, bedrock left as it is, and nothing else that gives it away. */
        SOLID,
        /** The same rock, but the list of chests, vaults and the like goes out as always. */
        SOLID_LISTED,
        /** Buried ores and chests are sent as plain rock. What touches open space is real. */
        ORES_LEFT_OUT,
        /** Everything buried is sent as a random pick of ores and other blocks worth hiding. What touches open space is real. */
        ORES_FAKED,
        /** The same, but each layer of a section has one pick for all of it. */
        LAYERS_FAKED,
        /** As {@link #ORES_FAKED}, with chests and air among the picks. */
        AIR_FAKED;

        boolean faked() {
            return ordinal() >= ORES_LEFT_OUT.ordinal();
        }

        boolean rock() {
            return this == SOLID || this == SOLID_LISTED;
        }
    }

    public static volatile Mode mode = Mode.NOTHING;

    /** Up to here buried blocks are swapped for others. */
    private static final int FAKED_TOP = 63;
    private static final List<Block> WORTH_HIDING = List.of(Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, Blocks.RAW_COPPER_BLOCK, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.IRON_ORE,
        Blocks.DEEPSLATE_IRON_ORE, Blocks.RAW_IRON_BLOCK, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.MOSSY_COBBLESTONE, Blocks.OBSIDIAN, Blocks.DIAMOND_ORE,
        Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.CLAY, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE);
    /** These are hidden as well, and show up among what's faked. */
    private static final Set<Block> FILLING = Set.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.OAK_PLANKS, Blocks.CHEST, Blocks.ENDER_CHEST);

    private Hiding() {}

    private static boolean solid(ServerLevel level, LevelChunk chunk, BlockPos.MutableBlockPos p) {
        if (level.isOutsideBuildHeight(p.getY())) return true;
        LevelChunk in = p.getX() >> 4 == chunk.getPos().x && p.getZ() >> 4 == chunk.getPos().z ? chunk : level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return in == null || in.getBlockState(p).isRedstoneConductor(level, p);
    }

    /** Swaps what's buried. {@code real} is what the chunk holds now, {@code out} what will be sent. */
    private static void fake(ServerLevel level, LevelChunk chunk, LevelChunkSection real, LevelChunkSection out, int bottom) {
        Random random = new Random();
        List<Block> picks = new ArrayList<>(WORTH_HIDING);
        if (mode == Mode.AIR_FAKED) picks.addAll(List.of(Blocks.AIR, Blocks.CHEST, Blocks.ENDER_CHEST));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) {
            Block one = picks.get(random.nextInt(picks.size()));
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                Block is = real.getBlockState(x, y, z).getBlock();
                boolean ore = WORTH_HIDING.contains(is) || is == Blocks.CHEST || is == Blocks.ENDER_CHEST || is == Blocks.ANCIENT_DEBRIS;
                if (!ore && (mode == Mode.ORES_LEFT_OUT || !FILLING.contains(is))) continue;
                int wx = chunk.getPos().getMinBlockX() + x, wy = bottom + y, wz = chunk.getPos().getMinBlockZ() + z;
                boolean buried = true;
                for (Direction side : Direction.values()) buried &= solid(level, chunk, p.set(wx + side.getStepX(), wy + side.getStepY(), wz + side.getStepZ()));
                if (!buried) continue;
                Block sent = is == Blocks.ANCIENT_DEBRIS ? Blocks.NETHERRACK : mode == Mode.ORES_LEFT_OUT ? level.dimension() == net.minecraft.world.level.Level.END ? Blocks.END_STONE : wy < 0 ? Blocks.DEEPSLATE : Blocks.STONE : mode == Mode.LAYERS_FAKED ? one : picks.get(random.nextInt(picks.size()));
                out.setBlockState(x, y, z, sent.defaultBlockState(), false);
            }
        }
    }

    /** On the server thread. The chunk itself is put back as it was. */
    public static ClientboundLevelChunkWithLightPacket packet(ServerLevel level, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections(), real = sections.clone(), changed = new LevelChunkSection[sections.length];
        Map<BlockPos, BlockEntity> entities = chunk.getBlockEntities(), all = new HashMap<>(entities);
        int count = sections.length, lowest = level.getMinSectionY();
        try {
            for (int i = 0; i < count; i++) {
                int bottom = (lowest + i) * 16;
                if (mode.faked() || mode.rock()) {
                    if (real[i].hasOnlyAir() || bottom > (mode.rock() ? TOP : level.dimension() != net.minecraft.world.level.Level.OVERWORLD ? 127 : FAKED_TOP)) continue;
                    // Worked out on the real blocks, put in place once every section is done.
                    changed[i] = real[i].copy();
                    if (mode.faked()) fake(level, chunk, real[i], changed[i], bottom);
                    else for (int y = 0; y < 16 && bottom + y <= TOP; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                        if (!real[i].getBlockState(x, y, z).is(Blocks.BEDROCK)) changed[i].setBlockState(x, y, z, (bottom + y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), false);
                    }
                    continue;
                }
                if (bottom + 15 <= TOP) sections[i] = new LevelChunkSection(level.palettedContainerFactory());
                else if (bottom <= TOP) {
                    sections[i] = real[i].copy();
                    for (int y = 0; y <= TOP - bottom; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) sections[i].setBlockState(x, y, z, Blocks.AIR.defaultBlockState(), false);
                }
            }
            for (int i = 0; i < count; i++) if (changed[i] != null) sections[i] = changed[i];
            if (mode != Mode.BLOCKS && mode != Mode.SOLID_LISTED && !mode.faked()) entities.keySet().removeIf(p -> p.getY() <= TOP);
            BitSet every = new BitSet();
            every.set(0, count + 2);
            BitSet lit = light(level.getLightEngine(), every);
            return new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), lit, lit);
        } finally {
            System.arraycopy(real, 0, sections, 0, count);
            entities.putAll(all);
        }
    }

    /** The sections whose light may be sent, of those that would be. Counted from the one below the world. */
    public static BitSet light(net.minecraft.world.level.lighting.LevelLightEngine engine, BitSet sections) {
        if (mode != Mode.EVERYTHING && !mode.rock()) return sections;
        BitSet out = (BitSet) sections.clone();
        for (int i = 0; i < out.length(); i++) if ((engine.getMinLightSection() + i) * 16 <= TOP) out.clear(i);
        return out;
    }

    /** How a server shows what it held back, once a player is close. */
    public enum Reveal {
        /** The whole chunk is sent again. */
        CHUNK,
        /** Every block that was held back is sent as a change. */
        BLOCKS
    }

    /** On the server thread: sends a player what's really in a chunk. */
    public static void reveal(ServerPlayer to, LevelChunk chunk, Reveal how) {
        ServerLevel level = (ServerLevel) chunk.getLevel();
        if (how == Reveal.CHUNK) {
            to.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
            return;
        }
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            int sy = level.getSectionYFromSectionIndex(i);
            if (sy * 16 > TOP) break;
            it.unimi.dsi.fastutil.shorts.ShortSet cells = new it.unimi.dsi.fastutil.shorts.ShortOpenHashSet();
            for (int c = 0; c < 4096; c++) if (sy * 16 + (c & 15) <= TOP) cells.add((short) c);
            to.connection.send(new ClientboundSectionBlocksUpdatePacket(SectionPos.of(chunk.getPos(), sy), cells, chunk.getSection(i)));
        }
    }
}

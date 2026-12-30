package unity.builder;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reads the files people share builds in: Litematica's {@code .litematic}, WorldEdit's {@code .schem} and Minecraft's own
 * {@code .nbt}. Only blocks are taken from them, never what's in a chest or written on a sign. Safe on any thread.
 */
public final class DesignReader {
    /** What a file may take up once it's unpacked: some are made to fill your memory. */
    private static final long MOST = 512L << 20, FILE = 32L << 20;

    private DesignReader() {}

    public static boolean readable(String file) {
        String name = file.toLowerCase(Locale.ROOT);
        return name.endsWith(".litematic") || name.endsWith(".schem") || name.endsWith(".nbt");
    }

    /** @throws IOException with a message for the player when it can't be read */
    public static Design read(Path file) throws IOException {
        String full = file.getFileName().toString(), name = full.substring(0, Math.max(1, full.lastIndexOf('.'))).replace('_', ' ').replace('-', ' ').strip();
        if (full.toLowerCase(Locale.ROOT).endsWith(".schematic")) throw new IOException("That's the old format from before 1.13. Save it as .schem or .litematic");
        if (Files.size(file) > FILE) throw new IOException("The file is larger than 32 MB");
        try {
            CompoundTag tag = open(Files.readAllBytes(file));
            String end = full.substring(full.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            return switch (end) {
                case "litematic" -> litematic(tag, name);
                case "schem" -> sponge(tag, name);
                case "nbt" -> structure(tag, name);
                default -> throw new IOException("Files ending in .litematic, .schem and .nbt work");
            };
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException | net.minecraft.nbt.NbtException | net.minecraft.ReportedException e) {
            throw new IOException(e instanceof IllegalArgumentException && e.getMessage() != null ? e.getMessage() : "The file is damaged", e);
        }
    }

    private static CompoundTag open(byte[] bytes) throws IOException {
        boolean packed = bytes.length > 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B;
        if (packed) return NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(MOST));
        return NbtIo.read(new DataInputStream(new BufferedInputStream(new ByteArrayInputStream(bytes))), NbtAccounter.create(MOST));
    }

    // ------------------------------------------------------------ Litematica

    /** Several boxes, each with its own list of blocks. A size below 0 means it goes the other way from its corner. */
    static Design litematic(CompoundTag tag, String name) {
        CompoundTag regions = tag.getCompoundOrEmpty("Regions"), about = tag.getCompoundOrEmpty("Metadata");
        int[] least = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, most = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (String key : regions.keySet()) {
            int[][] box = box(regions.getCompoundOrEmpty(key));
            for (int i = 0; i < 3; i++) {
                least[i] = Math.min(least[i], box[0][i]);
                most[i] = Math.max(most[i], box[0][i] + box[1][i]);
            }
        }
        if (least[0] == Integer.MAX_VALUE) throw new IllegalArgumentException("There's nothing in that file");
        Design.Maker out = new Design.Maker(size(most[0], least[0]), size(most[1], least[1]), size(most[2], least[2]));
        for (String key : regions.keySet()) {
            CompoundTag region = regions.getCompoundOrEmpty(key);
            int[][] box = box(region);
            BlockState[] palette = palette(region.getListOrEmpty("BlockStatePalette"));
            long[] packed = region.getLongArray("BlockStates").orElse(new long[0]);
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(0, palette.length - 1))), w = box[1][0], h = box[1][1], d = box[1][2];
            long mask = (1L << bits) - 1, i = 0;
            if (packed.length < ((long) w * h * d * bits + 63) / 64) throw new IllegalArgumentException("The file is damaged");
            for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++, i++) {
                // The entries run on over the edges of the longs.
                long bit = i * bits;
                int at = (int) (bit >>> 6), shift = (int) (bit & 63);
                long value = packed[at] >>> shift;
                if (shift + bits > 64) value |= packed[at + 1] << 64 - shift;
                int id = (int) (value & mask);
                if (id < palette.length) out.set(x + box[0][0] - least[0], y + box[0][1] - least[1], z + box[0][2] - least[2], palette[id]);
            }
        }
        String title = about.getStringOr("Name", "").strip();
        return out.make(title.isEmpty() || title.equalsIgnoreCase("unnamed") ? name : shorten(title), shorten(about.getStringOr("Author", "").strip()));
    }

    private static int size(int most, int least) {
        long s = (long) most - least;
        return s > Design.LARGEST ? Design.LARGEST + 1 : (int) s;
    }

    /** Its lowest corner, and how large it is. */
    private static int[][] box(CompoundTag region) {
        CompoundTag at = region.getCompoundOrEmpty("Position"), size = region.getCompoundOrEmpty("Size");
        int[] from = new int[3], long3 = new int[3];
        for (int i = 0; i < 3; i++) {
            String axis = "xyz".substring(i, i + 1);
            int s = size.getIntOr(axis, 0);
            if (s == 0 || Math.abs((long) s) > Design.LARGEST) throw new IllegalArgumentException("The file is damaged");
            long3[i] = Math.abs(s);
            from[i] = at.getIntOr(axis, 0) + Math.min(0, s + 1);
        }
        return new int[][] {from, long3};
    }

    // ------------------------------------------------------------ WorldEdit

    /** All three versions of the format: the last one keeps its blocks one level down. */
    static Design sponge(CompoundTag tag, String name) {
        CompoundTag in = tag.getCompound("Schematic").orElse(tag), blocks = in.getCompound("Blocks").orElse(in);
        int w = in.getShortOr("Width", (short) 0) & 0xFFFF, h = in.getShortOr("Height", (short) 0) & 0xFFFF, d = in.getShortOr("Length", (short) 0) & 0xFFFF;
        CompoundTag names = blocks.getCompoundOrEmpty("Palette");
        int most = 0;
        for (String key : names.keySet()) most = Math.max(most, names.getIntOr(key, 0));
        if (most > 0xFFFFF) throw new IllegalArgumentException("The file is damaged");
        BlockState[] palette = new BlockState[most + 1];
        java.util.Arrays.fill(palette, Blocks.AIR.defaultBlockState());
        for (String key : names.keySet()) palette[Math.max(0, names.getIntOr(key, 0))] = parse(key);
        byte[] data = blocks.getByteArray("Data").or(() -> blocks.getByteArray("BlockData")).orElse(new byte[0]);
        Design.Maker out = new Design.Maker(w, h, d);
        int at = 0;
        for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) {
            // Seven bits a byte, and the eighth says that more follow.
            int id = 0, shift = 0, b;
            do {
                b = data[at++];
                id |= (b & 0x7F) << shift;
                shift += 7;
            } while (b < 0 && shift < 35);
            if (id >= 0 && id < palette.length) out.set(x, y, z, palette[id]);
        }
        CompoundTag about = in.getCompoundOrEmpty("Metadata");
        String title = about.getStringOr("Name", "").strip();
        return out.make(title.isEmpty() ? name : shorten(title), shorten(about.getStringOr("Author", "").strip()));
    }

    /** "minecraft:oak_stairs[facing=east]". What this version doesn't know is left out. */
    private static BlockState parse(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
        } catch (CommandSyntaxException e) {
            // Its block may still be known, with other settings.
            int cut = text.indexOf('[');
            if (cut > 0) return parse(text.substring(0, cut));
            return Blocks.AIR.defaultBlockState();
        }
    }

    // ------------------------------------------------------------ Minecraft

    static Design structure(CompoundTag tag, String name) {
        ListTag size = tag.getListOrEmpty("size"), blocks = tag.getListOrEmpty("blocks");
        // One saved with several looks has a list for each; the first will do.
        BlockState[] palette = palette(tag.getList("palette").orElseGet(() -> tag.getListOrEmpty("palettes").getListOrEmpty(0)));
        Design.Maker out = new Design.Maker(size.getIntOr(0, 0), size.getIntOr(1, 0), size.getIntOr(2, 0));
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompoundOrEmpty(i);
            ListTag at = block.getListOrEmpty("pos");
            int id = block.getIntOr("state", 0);
            if (id >= 0 && id < palette.length) out.set(at.getIntOr(0, 0), at.getIntOr(1, 0), at.getIntOr(2, 0), palette[id]);
        }
        return out.make(name, shorten(tag.getStringOr("author", "")));
    }

    private static BlockState[] palette(ListTag list) {
        BlockState[] out = new BlockState[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, list.getCompoundOrEmpty(i));
        return out;
    }

    private static String shorten(String text) {
        String clean = text.replaceAll("[\\p{Cntrl}§]", "");
        return clean.length() > 48 ? clean.substring(0, 47) + "…" : clean;
    }
}

package unity.builder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DesignReaderTest {
    @TempDir
    Path folder;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static BlockState stairs() {
        return Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
    }

    /** 3 × 2 × 2 of stone, with one stair at 2, 1, 0 and nothing at 0, 1, 1. */
    private static void check(Design d) {
        assertEquals(3, d.wide());
        assertEquals(2, d.high());
        assertEquals(2, d.deep());
        assertEquals(stairs(), d.at(2, 1, 0));
        assertTrue(d.at(0, 1, 1).isAir());
        assertEquals(Blocks.STONE.defaultBlockState(), d.at(0, 0, 0));
        assertEquals(11, d.blocks());
    }

    private static int id(int x, int y, int z) {
        return x == 2 && y == 1 && z == 0 ? 2 : x == 0 && y == 1 && z == 1 ? 0 : 1;
    }

    private static ListTag ints(int... values) {
        ListTag list = new ListTag();
        for (int v : values) list.add(IntTag.valueOf(v));
        return list;
    }

    private static CompoundTag xyz(int x, int y, int z) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("z", z);
        return t;
    }

    private static ListTag palette() {
        ListTag list = new ListTag();
        for (BlockState s : new BlockState[] {Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), stairs()}) list.add(NbtUtils.writeBlockState(s));
        return list;
    }

    @Test
    void litematicaWithACornerOnTheOtherSide() throws IOException {
        CompoundTag region = new CompoundTag(), regions = new CompoundTag(), tag = new CompoundTag(), about = new CompoundTag();
        region.put("Position", xyz(7, -3, 9));
        region.put("Size", xyz(-3, 2, -2));
        region.put("BlockStatePalette", palette());
        long bits = 0;
        int i = 0;
        for (int y = 0; y < 2; y++) for (int z = 0; z < 2; z++) for (int x = 0; x < 3; x++, i++) bits |= (long) id(x, y, z) << i * 2;
        region.putLongArray("BlockStates", new long[] {bits});
        regions.put("a", region);
        about.putString("Name", "My house");
        about.putString("Author", "Somebody");
        tag.put("Regions", regions);
        tag.put("Metadata", about);
        Path file = folder.resolve("house.litematic");
        NbtIo.writeCompressed(tag, file);
        Design d = DesignReader.read(file);
        check(d);
        assertEquals("My house", d.name());
        assertEquals("Somebody", d.author());
    }

    @Test
    void worldEditInEveryVersion() throws IOException {
        byte[] data = new byte[12];
        int i = 0;
        for (int y = 0; y < 2; y++) for (int z = 0; z < 2; z++) for (int x = 0; x < 3; x++) data[i++] = (byte) id(x, y, z);
        CompoundTag names = new CompoundTag();
        names.putInt("minecraft:air", 0);
        names.putInt("minecraft:stone", 1);
        names.putInt("minecraft:oak_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]", 2);
        for (int version : new int[] {2, 3}) {
            CompoundTag in = new CompoundTag();
            in.putShort("Width", (short) 3);
            in.putShort("Height", (short) 2);
            in.putShort("Length", (short) 2);
            CompoundTag blocks = version == 3 ? new CompoundTag() : in;
            blocks.put("Palette", names.copy());
            blocks.putByteArray(version == 3 ? "Data" : "BlockData", data);
            CompoundTag tag = in;
            if (version == 3) {
                in.put("Blocks", blocks);
                tag = new CompoundTag();
                tag.put("Schematic", in);
            }
            Path file = folder.resolve("my_small-house" + version + ".schem");
            NbtIo.writeCompressed(tag, file);
            Design d = DesignReader.read(file);
            check(d);
            assertEquals("my small house" + version, d.name());
        }
    }

    @Test
    void minecraftsOwn() throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.put("size", ints(3, 2, 2));
        tag.put("palette", palette());
        ListTag blocks = new ListTag();
        for (int y = 0; y < 2; y++) for (int z = 0; z < 2; z++) for (int x = 0; x < 3; x++) {
            CompoundTag b = new CompoundTag();
            b.put("pos", ints(x, y, z));
            b.putInt("state", id(x, y, z));
            blocks.add(b);
        }
        tag.put("blocks", blocks);
        Path file = folder.resolve("house.nbt");
        NbtIo.writeCompressed(tag, file);
        check(DesignReader.read(file));
    }

    @Test
    void saysWhatsWrongInsteadOfBreaking() throws IOException {
        Path bad = folder.resolve("bad.litematic"), old = folder.resolve("old.schematic"), empty = folder.resolve("empty.schem");
        Files.write(bad, new byte[] {1, 2, 3, 4, 5});
        Files.write(old, new byte[] {1});
        NbtIo.writeCompressed(new CompoundTag(), empty);
        for (Path p : new Path[] {bad, old, empty}) assertThrows(IOException.class, () -> DesignReader.read(p));
        CompoundTag huge = new CompoundTag();
        huge.putShort("Width", (short) 30000);
        huge.putShort("Height", (short) 30000);
        huge.putShort("Length", (short) 30000);
        Path large = folder.resolve("large.schem");
        NbtIo.writeCompressed(huge, large);
        assertTrue(assertThrows(IOException.class, () -> DesignReader.read(large)).getMessage().contains("too large"));
        assertTrue(DesignReader.readable("Base.LITEMATIC") && !DesignReader.readable("base.png"));
    }

    /** Every design in a folder of real ones, when there is one: UNITY_DESIGNS. */
    @Test
    void realOnes() throws IOException {
        String from = System.getenv("UNITY_DESIGNS");
        if (from == null) return;
        StringBuilder out = new StringBuilder();
        try (Stream<Path> files = Files.walk(Path.of(from))) {
            for (Path p : files.filter(f -> DesignReader.readable(f.toString())).sorted().toList()) {
                long began = System.nanoTime();
                try {
                    Design d = DesignReader.read(p);
                    int placed = 0, never = 0;
                    Site site = new Site(d, net.minecraft.core.BlockPos.ZERO, 1, true);
                    java.util.Set<String> nobody = new java.util.TreeSet<>();
                    for (int i = 0; i < site.size(); i++) {
                        Piece piece = site.piece(i);
                        if (piece.placed()) placed++;
                        if (piece.kind() == Piece.Kind.NEVER) {
                            never++;
                            nobody.add(piece.want().getBlock().getDescriptionId().replace("block.minecraft.", ""));
                        }
                    }
                    out.append(String.format("%-60s %3d x %3d x %3d  %6d blocks, %6d to place, %4d never %s, %d ms%n", p.getFileName(), d.wide(), d.high(), d.deep(), d.blocks(), placed, never, nobody, (System.nanoTime() - began) / 1_000_000));
                } catch (IOException e) {
                    out.append(p.getFileName()).append(": ").append(e.getMessage()).append('\n');
                }
            }
        }
        Files.writeString(Path.of(System.getenv("UNITY_DESIGNS_OUT")), out.toString());
    }
}
